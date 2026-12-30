"""The /api/forum endpoints: message boards, the forum side of Chat.

Boards are for everyone on the server, or private: only for the people invited.
A board holds topics; a topic is a title, the
first post and the replies under it, oldest first. Every server starts with a
"General" board. Anyone can make a board; the person who made it (and any admin)
can change or delete it and look after its topics (pin, lock, delete, remove posts).

Each person's place in each topic is kept, so lists show what's new.

Notifications (Web Push, and the Android app's background check of /news):
- each person picks per board how much they hear: everything, new topics and
  replies in their topics (the default), only replies in their topics, or nothing;
- "their topics" are ones they started, wrote in or chose to follow; a topic can
  also be muted;
- an @mention of someone always reaches them, whatever they muted.
"""

import logging
from datetime import datetime, timedelta

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Query, Response
from sqlalchemy import delete, func, update
from sqlmodel import Session, col, select

from . import db, push
from .auth import require_auth
from .chat_routes import _people, mentioned
from .db import get_session
from .i18n import N_, renamed, shown, tr
from .models import (
    ChatPerson,
    ForumBoard,
    ForumBoardMember,
    ForumBoardNotify,
    ForumBoardCreate,
    ForumBoardRead,
    ForumBoardUpdate,
    FORUM_NOTIFY_DEFAULT,
    ForumLast,
    ForumMention,
    ForumNotifySet,
    ForumPost,
    ForumPostCreate,
    ForumPostRead,
    ForumPostUpdate,
    ForumQuote,
    ForumReaction,
    ForumRead,
    ForumReadMark,
    ForumTopic,
    ForumTopicCreate,
    ForumTopicRead,
    ForumTopicUpdate,
    ReactionRead,
    ReactionSet,
    User,
    as_utc,
    utcnow,
)
from .reactions import reactions_for, set_reaction

log = logging.getLogger("tudu")

forum_api = APIRouter(prefix="/api/forum", dependencies=[Depends(require_auth)])

DEFAULT_BOARD = N_("General")
DEFAULT_ABOUT = N_("Anything that deserves more than a quick chat message.")
PAGE = 100
# New topics (and, on "all" boards, replies) older than this don't show up as news,
# so turning the feature on doesn't bring up every old topic at once.
NEWS_DAYS = 3


def ensure_default_board(session: Session) -> None:
    if session.exec(select(ForumBoard).where(ForumBoard.is_default == True)).first() is None:  # noqa: E712
        session.add(ForumBoard(
            name=DEFAULT_BOARD, icon="📌", is_default=True,
            description=DEFAULT_ABOUT,
        ))
        session.commit()


# ---------- Helpers ----------

def _can_manage(board: ForumBoard, user: User) -> bool:
    return user.is_admin or (board.created_by is not None and board.created_by == user.id)


def _member_ids(session: Session, board: ForumBoard) -> list[int]:
    return list(session.exec(select(ForumBoardMember.user_id).where(ForumBoardMember.board_id == board.id)))


def _can_see(session: Session, board: ForumBoard, user: User) -> bool:
    if board.everyone:
        return True
    return session.exec(
        select(ForumBoardMember).where(ForumBoardMember.board_id == board.id, ForumBoardMember.user_id == user.id)
    ).first() is not None


def _board(session: Session, board_id: int, user: User) -> ForumBoard:
    """A board you can see; a private one you're not invited to is "not found"."""
    board = session.get(ForumBoard, board_id)
    if board is None or not _can_see(session, board, user):
        raise HTTPException(404, tr("Board not found"))
    return board


def _topic(session: Session, topic_id: int, user: User) -> tuple[ForumTopic, ForumBoard]:
    topic = session.get(ForumTopic, topic_id)
    if topic is None:
        raise HTTPException(404, tr("Topic not found"))
    board = session.get(ForumBoard, topic.board_id)
    if board is None or not _can_see(session, board, user):
        raise HTTPException(404, tr("Topic not found"))
    return topic, board


def _visible(user: User):
    """Boards for everyone, and private ones you're invited to."""
    mine = select(ForumBoardMember.board_id).where(ForumBoardMember.user_id == user.id)
    return (ForumBoard.everyone == True) | col(ForumBoard.id).in_(mine)  # noqa: E712


def _set_members(session: Session, board: ForumBoard, ids: list[int], me: User) -> None:
    people = _people(session)
    if any(i not in people for i in ids):
        raise HTTPException(404, tr("Account not found"))
    session.exec(delete(ForumBoardMember).where(ForumBoardMember.board_id == board.id))
    for i in sorted(set(ids) | {me.id}):
        session.add(ForumBoardMember(board_id=board.id, user_id=i))


def _reads(session: Session, user: User, topic_ids: list[int]) -> dict[int, ForumRead]:
    if not topic_ids:
        return {}
    rows = session.exec(select(ForumRead).where(ForumRead.user_id == user.id, col(ForumRead.topic_id).in_(topic_ids)))
    return {r.topic_id: r for r in rows}


def _read_row(session: Session, topic_id: int, user_id: int) -> ForumRead:
    row = session.exec(select(ForumRead).where(ForumRead.topic_id == topic_id, ForumRead.user_id == user_id)).first()
    return row or ForumRead(topic_id=topic_id, user_id=user_id)


def _others(user: User):
    """Posts that someone else wrote and that are still there."""
    return ((ForumPost.user_id == None) | (ForumPost.user_id != user.id)) & (ForumPost.deleted == False)  # noqa: E711, E712


def _quote(session: Session, post_id: int | None) -> ForumQuote | None:
    if post_id is None:
        return None
    q = session.get(ForumPost, post_id)
    if q is None:
        return None
    body = "" if q.deleted else (q.body if len(q.body) <= 200 else q.body[:197] + "…")
    return ForumQuote(id=q.id, author=q.author, body=body, deleted=q.deleted)


def _post(session: Session, p: ForumPost, user: User, reactions: list[ReactionRead] | None = None) -> ForumPostRead:
    return ForumPostRead(
        id=p.id, topic_id=p.topic_id, user_id=p.user_id, author=p.author,
        body="" if p.deleted else p.body, reply_to=_quote(session, p.reply_to),
        created_at=p.created_at, edited_at=p.edited_at, deleted=p.deleted, mine=p.user_id == user.id,
        reactions=reactions or [],
    )


def _posts(session: Session, rows: list[ForumPost], user: User) -> list[ForumPostRead]:
    """Posts with their reactions."""
    found = reactions_for(session, ForumReaction, "post_id", [p.id for p in rows], user)
    return [_post(session, p, user, found.get(p.id)) for p in rows]


def _last(session: Session, topic: ForumTopic, user: User) -> ForumLast | None:
    p = session.exec(
        select(ForumPost).where(ForumPost.topic_id == topic.id, ForumPost.deleted == False)  # noqa: E712
        .order_by(col(ForumPost.id).desc()).limit(1)
    ).first()
    if p is None:
        return None
    return ForumLast(topic_id=topic.id, topic_title=topic.title, post_id=p.id, author=p.author,
                     mine=p.user_id == user.id, created_at=p.created_at)


def _topics(session: Session, topics: list[ForumTopic], user: User, boards: dict[int, ForumBoard]) -> list[ForumTopicRead]:
    ids = [t.id for t in topics]
    if not ids:
        return []
    reads = _reads(session, user, ids)
    counts = dict(session.exec(
        select(ForumPost.topic_id, func.count()).where(col(ForumPost.topic_id).in_(ids), ForumPost.deleted == False)  # noqa: E712
        .group_by(ForumPost.topic_id)
    ).all())
    firsts = dict(session.exec(
        select(ForumPost.topic_id, func.min(ForumPost.id)).where(col(ForumPost.topic_id).in_(ids)).group_by(ForumPost.topic_id)
    ).all())
    out = []
    for t in topics:
        read = reads.get(t.id)
        last_read = read.last_read_id if read else 0
        unread = session.exec(
            select(func.count()).where(ForumPost.topic_id == t.id, ForumPost.id > last_read, _others(user))
        ).one()
        first = session.get(ForumPost, firsts[t.id]) if t.id in firsts else None
        excerpt = "" if first is None or first.deleted else " ".join(first.body.split())[:160]
        board = boards.get(t.board_id) or session.get(ForumBoard, t.board_id)
        mod = _can_manage(board, user)
        out.append(ForumTopicRead(
            **t.model_dump(), replies=max(0, int(counts.get(t.id, 0)) - (0 if first is None or first.deleted else 1)),
            unread=int(unread or 0), last_read_id=last_read, last=_last(session, t, user), excerpt=excerpt,
            muted=bool(read and read.muted), following=bool(read and read.following), mine=t.user_id == user.id,
            can_edit=mod or t.user_id == user.id, can_moderate=mod,
        ))
    return out


def _board_read(session: Session, board: ForumBoard, user: User) -> ForumBoardRead:
    topic_ids = list(session.exec(select(ForumTopic.id).where(ForumTopic.board_id == board.id)))
    posts = 0
    unread_topics = 0
    last = None
    if topic_ids:
        posts = session.exec(
            select(func.count()).where(col(ForumPost.topic_id).in_(topic_ids), ForumPost.deleted == False)  # noqa: E712
        ).one()
        newest = dict(session.exec(
            select(ForumPost.topic_id, func.max(ForumPost.id)).where(col(ForumPost.topic_id).in_(topic_ids), _others(user))
            .group_by(ForumPost.topic_id)
        ).all())
        reads = _reads(session, user, topic_ids)
        unread_topics = sum(1 for tid, pid in newest.items() if pid > (reads[tid].last_read_id if tid in reads else 0))
        p = session.exec(
            select(ForumPost).where(col(ForumPost.topic_id).in_(topic_ids), ForumPost.deleted == False)  # noqa: E712
            .order_by(col(ForumPost.id).desc()).limit(1)
        ).first()
        if p is not None:
            t = session.get(ForumTopic, p.topic_id)
            last = ForumLast(topic_id=t.id, topic_title=t.title, post_id=p.id, author=p.author,
                             mine=p.user_id == user.id, created_at=p.created_at)
    members: list[ChatPerson] = []
    if not board.everyone:
        people = _people(session)
        members = sorted((ChatPerson(id=i, username=people[i]) for i in _member_ids(session, board) if i in people), key=lambda p: p.username)
    return ForumBoardRead(
        **board.model_dump() | {"name": shown(board.name, DEFAULT_BOARD), "description": shown(board.description, DEFAULT_ABOUT)}, members=members, topics=len(topic_ids), posts=int(posts or 0), unread_topics=unread_topics,
        last=last, can_manage=_can_manage(board, user), notify=_levels(session, user.id, [board.id]).get(board.id, FORUM_NOTIFY_DEFAULT),
    )


def _levels(session: Session, user_id: int, board_ids: list[int]) -> dict[int, str]:
    """A person's notification setting per board (boards left out use the default)."""
    if not board_ids:
        return {}
    rows = session.exec(
        select(ForumBoardNotify).where(ForumBoardNotify.user_id == user_id, col(ForumBoardNotify.board_id).in_(board_ids))
    )
    return {r.board_id: r.level for r in rows}


def _audience(session: Session, board: ForumBoard) -> list[int]:
    """Everyone who can see a board."""
    if board.everyone:
        return list(session.exec(select(User.id)))
    return _member_ids(session, board)


def _involved(session: Session, topic: ForumTopic) -> set[int]:
    """People who started, wrote in or follow a topic."""
    ids = set(session.exec(select(ForumPost.user_id).where(ForumPost.topic_id == topic.id)))
    ids |= set(session.exec(select(ForumRead.user_id).where(ForumRead.topic_id == topic.id, ForumRead.following == True)))  # noqa: E712
    ids.add(topic.user_id)
    ids.discard(None)
    return ids


def _add_mentions(session: Session, board: ForumBoard, p: ForumPost) -> set[int]:
    """Record who a post @mentions (among those who can see the board); returns the newly mentioned."""
    people = _people(session)
    can_see = set(_audience(session, board))
    called = {i for i in mentioned(people, p.body) if i in can_see and i != p.user_id}
    have = set(session.exec(select(ForumMention.user_id).where(ForumMention.post_id == p.id)))
    for uid in called - have:
        session.add(ForumMention(post_id=p.id, topic_id=p.topic_id, user_id=uid))
    return called - have


def _mark_read(session: Session, topic_id: int, user_id: int, post_id: int) -> None:
    row = _read_row(session, topic_id, user_id)
    row.last_read_id = max(row.last_read_id, post_id)
    session.add(row)


def _touch(session: Session, topic: ForumTopic, board: ForumBoard) -> None:
    topic.last_at = board.last_at = utcnow()
    session.add(topic)
    session.add(board)


def _delete_topics(session: Session, topic_ids: list[int]) -> None:
    if not topic_ids:
        return
    session.exec(delete(ForumMention).where(col(ForumMention.topic_id).in_(topic_ids)))
    posts = select(ForumPost.id).where(col(ForumPost.topic_id).in_(topic_ids))
    session.exec(delete(ForumReaction).where(col(ForumReaction.post_id).in_(posts)))
    session.exec(delete(ForumPost).where(col(ForumPost.topic_id).in_(topic_ids)))
    session.exec(delete(ForumRead).where(col(ForumRead.topic_id).in_(topic_ids)))
    session.exec(delete(ForumTopic).where(col(ForumTopic.id).in_(topic_ids)))


# ---------- Boards ----------

@forum_api.get("/boards", response_model=list[ForumBoardRead])
def list_boards(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """All boards: General first, then the most recently active."""
    ensure_default_board(session)
    boards = session.exec(
        select(ForumBoard).where(_visible(user)).order_by(col(ForumBoard.is_default).desc(), col(ForumBoard.last_at).desc(), col(ForumBoard.id).desc())
    ).all()
    return [_board_read(session, b, user) for b in boards]


@forum_api.post("/boards", response_model=ForumBoardRead, status_code=201)
def create_board(body: ForumBoardCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    board = ForumBoard(
        name=body.name.strip() or "Board", icon=body.icon, description=body.description.strip(),
        everyone=body.everyone, created_by=user.id,
    )
    session.add(board)
    session.flush()
    if not body.everyone:
        _set_members(session, board, body.member_ids, user)
    session.commit()
    session.refresh(board)
    return _board_read(session, board, user)


@forum_api.get("/boards/{board_id}", response_model=ForumBoardRead)
def get_board(board_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _board_read(session, _board(session, board_id, user), user)


@forum_api.patch("/boards/{board_id}", response_model=ForumBoardRead)
def update_board(
    board_id: int, body: ForumBoardUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    board = _board(session, board_id, user)
    if not _can_manage(board, user):
        raise HTTPException(403, tr("Only the person who made this board (or an admin) can change it"))
    changes = body.model_dump(exclude_unset=True)
    if changes.get("name"):
        board.name = renamed(changes["name"], board.name, DEFAULT_BOARD)
    if changes.get("icon") is not None:
        board.icon = changes["icon"]
    if changes.get("description") is not None:
        text = changes["description"].strip()
        board.description = renamed(text, board.description, DEFAULT_ABOUT) if text else ""
    if board.is_default and changes.get("everyone") is False:
        raise HTTPException(409, tr("The General board is always for everyone"))
    if changes.get("everyone") is not None:
        if changes["everyone"]:
            session.exec(delete(ForumBoardMember).where(ForumBoardMember.board_id == board.id))
        elif board.everyone and body.member_ids is None:
            # From everyone to private: start with just you; invite the others.
            _set_members(session, board, [], user)
        board.everyone = changes["everyone"]
    if body.member_ids is not None and not board.everyone:
        _set_members(session, board, body.member_ids, user)
    session.add(board)
    session.commit()
    session.refresh(board)
    return _board_read(session, board, user)


@forum_api.delete("/boards/{board_id}", status_code=204)
def delete_board(board_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    board = _board(session, board_id, user)
    if board.is_default:
        raise HTTPException(409, tr("The General board can't be deleted"))
    if not _can_manage(board, user):
        raise HTTPException(403, tr("Only the person who made this board (or an admin) can delete it"))
    _delete_topics(session, list(session.exec(select(ForumTopic.id).where(ForumTopic.board_id == board.id))))
    session.exec(delete(ForumBoardMember).where(ForumBoardMember.board_id == board.id))
    session.exec(delete(ForumBoardNotify).where(ForumBoardNotify.board_id == board.id))
    session.delete(board)
    session.commit()
    return Response(status_code=204)


@forum_api.put("/boards/{board_id}/notify", response_model=ForumBoardRead)
def set_board_notify(
    board_id: int, body: ForumNotifySet, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    """How much you hear from this board: all, topics (the default), mine or off."""
    board = _board(session, board_id, user)
    row = session.exec(
        select(ForumBoardNotify).where(ForumBoardNotify.board_id == board.id, ForumBoardNotify.user_id == user.id)
    ).first()
    if body.level == FORUM_NOTIFY_DEFAULT:
        if row is not None:
            session.delete(row)
    else:
        row = row or ForumBoardNotify(board_id=board.id, user_id=user.id)
        row.level = body.level
        session.add(row)
    session.commit()
    return _board_read(session, board, user)


# ---------- Topics ----------

@forum_api.get("/boards/{board_id}/topics", response_model=list[ForumTopicRead])
def list_topics(board_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """A board's topics: pinned ones first, then the most recently answered."""
    board = _board(session, board_id, user)
    topics = session.exec(
        select(ForumTopic).where(ForumTopic.board_id == board.id)
        .order_by(col(ForumTopic.pinned).desc(), col(ForumTopic.last_at).desc(), col(ForumTopic.id).desc())
        .limit(500)
    ).all()
    return _topics(session, list(topics), user, {board.id: board})


@forum_api.post("/boards/{board_id}/topics", response_model=ForumTopicRead, status_code=201)
def create_topic(
    board_id: int, body: ForumTopicCreate, background: BackgroundTasks, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    board = _board(session, board_id, user)
    title, text = body.title.strip(), body.body.strip()
    if not title or not text:
        raise HTTPException(422, tr("Give the topic a title and write something"))
    topic = ForumTopic(board_id=board.id, user_id=user.id, author=user.username, title=title)
    session.add(topic)
    session.flush()
    p = ForumPost(topic_id=topic.id, user_id=user.id, author=user.username, body=text)
    session.add(p)
    _touch(session, topic, board)
    session.flush()
    _mark_read(session, topic.id, user.id, p.id)
    called = _add_mentions(session, board, p)
    session.commit()
    session.refresh(topic)
    background.add_task(_notify, topic.id, p.id, called, True)
    return _topics(session, [topic], user, {board.id: board})[0]


@forum_api.get("/topics/{topic_id}", response_model=ForumTopicRead)
def get_topic(topic_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    topic, board = _topic(session, topic_id, user)
    return _topics(session, [topic], user, {board.id: board})[0]


@forum_api.patch("/topics/{topic_id}", response_model=ForumTopicRead)
def update_topic(
    topic_id: int, body: ForumTopicUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    topic, board = _topic(session, topic_id, user)
    mod = _can_manage(board, user)
    changes = body.model_dump(exclude_unset=True)
    if changes.get("title") is not None:
        if not (mod or topic.user_id == user.id):
            raise HTTPException(403, tr("Only the person who started this topic can rename it"))
        topic.title = changes["title"].strip() or topic.title
    for key in ("pinned", "locked", "board_id"):
        if changes.get(key) is not None and not mod:
            raise HTTPException(403, tr("Only the board's maker (or an admin) can do that"))
    if changes.get("pinned") is not None:
        topic.pinned = changes["pinned"]
    if changes.get("locked") is not None:
        topic.locked = changes["locked"]
    if changes.get("board_id") is not None and changes["board_id"] != topic.board_id:
        board = _board(session, changes["board_id"], user)
        topic.board_id = board.id
    session.add(topic)
    session.commit()
    session.refresh(topic)
    return _topics(session, [topic], user, {board.id: board})[0]


@forum_api.delete("/topics/{topic_id}", status_code=204)
def delete_topic(topic_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """The person who started it can delete it while nobody else has answered; the board's maker and admins always can."""
    topic, board = _topic(session, topic_id, user)
    if not _can_manage(board, user):
        if topic.user_id != user.id:
            raise HTTPException(403, tr("That's someone else's topic"))
        answered = session.exec(select(func.count()).where(ForumPost.topic_id == topic.id, _others(user))).one()
        if answered:
            raise HTTPException(409, tr("Others have answered here. Ask the board's maker or an admin to delete it."))
    _delete_topics(session, [topic.id])
    session.commit()
    return Response(status_code=204)


@forum_api.post("/topics/{topic_id}/read", response_model=ForumTopicRead)
def mark_read(
    topic_id: int, body: ForumReadMark, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    """Mark posts up to last_read_id as read (never moves back), and/or mute the topic."""
    topic, board = _topic(session, topic_id, user)
    row = _read_row(session, topic.id, user.id)
    if body.last_read_id is not None:
        newest = session.exec(select(func.max(ForumPost.id)).where(ForumPost.topic_id == topic.id)).one() or 0
        row.last_read_id = max(row.last_read_id, min(body.last_read_id, newest))
    if body.muted is not None:
        row.muted = body.muted
        if body.muted:
            row.following = False
    if body.following is not None:
        row.following = body.following
        if body.following:
            row.muted = False
    session.add(row)
    session.commit()
    return _topics(session, [topic], user, {board.id: board})[0]


@forum_api.post("/boards/{board_id}/read", response_model=ForumBoardRead)
def mark_board_read(board_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Mark every topic on a board as read."""
    board = _board(session, board_id, user)
    newest = session.exec(
        select(ForumPost.topic_id, func.max(ForumPost.id)).join(ForumTopic, ForumTopic.id == ForumPost.topic_id)
        .where(ForumTopic.board_id == board.id).group_by(ForumPost.topic_id)
    ).all()
    for tid, pid in newest:
        _mark_read(session, tid, user.id, pid)
    session.commit()
    return _board_read(session, board, user)


@forum_api.get("/news", response_model=list[ForumTopicRead])
def news(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Topics with posts you haven't read that you'd be told about, newest first, each with a reason:
    "mention" (someone @mentioned you), "reply" (in a topic you started, wrote in or follow,
    or any topic on a board set to "all") or "new_topic" (a topic you haven't opened yet)."""
    boards = {b.id: b for b in session.exec(select(ForumBoard).where(_visible(user)))}
    levels = _levels(session, user.id, list(boards))
    since = utcnow() - timedelta(days=NEWS_DAYS)
    mine = select(ForumPost.topic_id).where(ForumPost.user_id == user.id)
    followed = select(ForumRead.topic_id).where(ForumRead.user_id == user.id, ForumRead.following == True)  # noqa: E712
    called = select(ForumMention.topic_id).where(ForumMention.user_id == user.id)
    topics = session.exec(
        select(ForumTopic).where(
            col(ForumTopic.board_id).in_(list(boards)),
            col(ForumTopic.id).in_(mine) | col(ForumTopic.id).in_(followed) | col(ForumTopic.id).in_(called)
            | (ForumTopic.user_id == user.id) | (col(ForumTopic.last_at) > since),
        ).order_by(col(ForumTopic.last_at).desc()).limit(300)
    ).all()
    wrote = set(session.exec(mine))
    out = []
    for t in _topics(session, list(topics), user, boards):
        if t.unread <= 0:
            continue
        unread_mention = session.exec(
            select(func.count()).select_from(ForumMention).where(
                ForumMention.topic_id == t.id, ForumMention.user_id == user.id, ForumMention.post_id > t.last_read_id,
            )
        ).one()
        level = levels.get(t.board_id, FORUM_NOTIFY_DEFAULT)
        involved = t.following or t.mine or t.id in wrote
        recent = t.last is not None and as_utc(t.last.created_at) > since
        fresh_topic = t.last_read_id == 0 and as_utc(t.created_at) > since
        reason = ""
        if unread_mention:
            reason = "mention"
        elif t.muted or level == "off":
            continue
        elif involved:
            reason = "reply"
        elif level in ("all", "topics") and fresh_topic:
            reason = "new_topic"
        elif level == "all" and recent:
            reason = "reply"
        if reason:
            out.append(t.model_copy(update={"reason": reason}))
    return out


# ---------- Posts ----------

@forum_api.get("/topics/{topic_id}/posts", response_model=list[ForumPostRead])
def list_posts(
    topic_id: int,
    after: int | None = None,
    before: int | None = None,
    limit: int = Query(default=PAGE, ge=1, le=200),
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Posts oldest first: the first ones, those after an id (new ones) or before one (older ones)."""
    topic, _ = _topic(session, topic_id, user)
    q = select(ForumPost).where(ForumPost.topic_id == topic.id)
    if before is not None:
        rows = session.exec(q.where(ForumPost.id < before).order_by(col(ForumPost.id).desc()).limit(limit)).all()
        return _posts(session, rows[::-1], user)
    if after is not None:
        q = q.where(ForumPost.id > after)
    rows = session.exec(q.order_by(col(ForumPost.id)).limit(limit)).all()
    return _posts(session, rows, user)


@forum_api.get("/topics/{topic_id}/changes", response_model=list[ForumPostRead])
def changed_posts(topic_id: int, since: str, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Posts edited, deleted or reacted to since a time, so an open topic stays right."""
    topic, _ = _topic(session, topic_id, user)
    try:
        t = as_utc(datetime.fromisoformat(since.replace("Z", "+00:00")))
    except ValueError:
        raise HTTPException(422, tr("since must be a time")) from None
    rows = session.exec(
        select(ForumPost).where(ForumPost.topic_id == topic.id, (ForumPost.edited_at > t) | (ForumPost.reacted_at > t))
        .order_by(col(ForumPost.id)).limit(200)
    ).all()
    return _posts(session, rows, user)


def _notify(topic_id: int, post_id: int, called: set[int] | None = None, new_topic: bool = False,
            only_mentions: bool = False) -> None:
    """Send Web Push about a new topic or reply, following each person's settings (see the top of this file).
    called: the people the post @mentions; only_mentions: tell only them (a post edited to add a mention)."""
    try:
        with Session(db.engine) as session:
            topic = session.get(ForumTopic, topic_id)
            p = session.get(ForumPost, post_id)
            board = session.get(ForumBoard, topic.board_id) if topic is not None else None
            if topic is None or p is None or board is None:
                return
            called = called or set()
            involved = _involved(session, topic)
            reads = {r.user_id: r for r in session.exec(select(ForumRead).where(ForumRead.topic_id == topic.id))}
            levels = {
                r.user_id: r.level
                for r in session.exec(select(ForumBoardNotify).where(ForumBoardNotify.board_id == board.id))
            }
            text = " ".join(p.body.split())
            body = text if len(text) <= 180 else text[:177] + "…"
            for uid in _audience(session, board):
                if uid is None or uid == p.user_id:
                    continue
                level = levels.get(uid, FORUM_NOTIFY_DEFAULT)
                read = reads.get(uid)
                say = body
                if uid in called:
                    title = lambda: tr("{author} mentioned you in “{title}”", author=p.author, title=topic.title)
                elif only_mentions or (read and read.muted) or level == "off":
                    continue
                elif new_topic and level in ("all", "topics"):
                    title = lambda: tr("New topic on {board}: “{title}”", board=shown(board.name, DEFAULT_BOARD), title=topic.title)
                    say = f"{p.author}: {body}"
                elif not new_topic and (level == "all" or uid in involved):
                    title = lambda: tr("{author} in “{title}”", author=p.author, title=topic.title)
                else:
                    continue
                push.send_to(session, uid, lambda: {"title": title(), "body": say, "tag": f"topic-{topic.id}", "url": f"#/boards/{board.id}/{topic.id}"})
    except Exception as e:  # never let a notification break posting
        log.warning("Board notification failed: %s", e)


@forum_api.post("/topics/{topic_id}/posts", response_model=ForumPostRead, status_code=201)
def create_post(
    topic_id: int,
    body: ForumPostCreate,
    background: BackgroundTasks,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    topic, board = _topic(session, topic_id, user)
    if topic.locked and not _can_manage(board, user):
        raise HTTPException(409, tr("This topic is locked"))
    text = body.body.strip()
    if not text:
        raise HTTPException(422, tr("Write something first"))
    reply_to = None
    if body.reply_to is not None:
        q = session.get(ForumPost, body.reply_to)
        if q is None or q.topic_id != topic.id:
            raise HTTPException(404, tr("The post you're answering isn't in this topic"))
        reply_to = q.id
    p = ForumPost(topic_id=topic.id, user_id=user.id, author=user.username, body=text, reply_to=reply_to)
    session.add(p)
    _touch(session, topic, board)
    session.flush()
    _mark_read(session, topic.id, user.id, p.id)
    called = _add_mentions(session, board, p)
    session.commit()
    session.refresh(p)
    background.add_task(_notify, topic.id, p.id, called)
    return _post(session, p, user)


def _editable(session: Session, user: User, topic_id: int, post_id: int, moderator_ok: bool) -> ForumPost:
    topic, board = _topic(session, topic_id, user)
    p = session.get(ForumPost, post_id)
    if p is None or p.topic_id != topic.id or p.deleted:
        raise HTTPException(404, tr("Post not found"))
    if p.user_id != user.id and not (moderator_ok and _can_manage(board, user)):
        raise HTTPException(403, tr("That's someone else's post"))
    return p


@forum_api.patch("/topics/{topic_id}/posts/{post_id}", response_model=ForumPostRead)
def edit_post(
    topic_id: int, post_id: int, body: ForumPostUpdate, background: BackgroundTasks,
    session: Session = Depends(get_session), user: User = Depends(require_auth),
):
    p = _editable(session, user, topic_id, post_id, moderator_ok=False)
    text = body.body.strip()
    if not text:
        raise HTTPException(422, tr("Write something first"))
    p.body = text
    p.edited_at = utcnow()
    session.add(p)
    topic, board = _topic(session, topic_id, user)
    called = _add_mentions(session, board, p)
    session.commit()
    session.refresh(p)
    if called:
        background.add_task(_notify, topic.id, p.id, called, only_mentions=True)
    return _posts(session, [p], user)[0]


@forum_api.delete("/topics/{topic_id}/posts/{post_id}", response_model=ForumPostRead)
def delete_post(topic_id: int, post_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Your own posts (the board's maker and admins: anyone's). It stays as "post deleted" so the topic still reads."""
    p = _editable(session, user, topic_id, post_id, moderator_ok=True)
    p.deleted = True
    p.body = ""
    p.edited_at = utcnow()
    session.add(p)
    session.exec(delete(ForumReaction).where(ForumReaction.post_id == p.id))
    session.commit()
    session.refresh(p)
    return _post(session, p, user)


@forum_api.put("/topics/{topic_id}/posts/{post_id}/reactions", response_model=ForumPostRead)
def react(
    topic_id: int, post_id: int, body: ReactionSet,
    session: Session = Depends(get_session), user: User = Depends(require_auth),
):
    """Put an emoji on anyone's post, or take yours away. Also in a locked topic: that only stops replies."""
    topic, _ = _topic(session, topic_id, user)
    p = session.get(ForumPost, post_id)
    if p is None or p.topic_id != topic.id or p.deleted:
        raise HTTPException(404, tr("Post not found"))
    set_reaction(session, ForumReaction, "post_id", p, body, user)
    return _posts(session, [p], user)[0]


def forget_user(session: Session, user_id: int) -> None:
    """When an account is deleted: its posts stay (with its name), its read marks and reactions go."""
    session.exec(delete(ForumReaction).where(ForumReaction.user_id == user_id))
    session.exec(update(ForumPost).where(ForumPost.user_id == user_id).values(user_id=None))
    session.exec(update(ForumTopic).where(ForumTopic.user_id == user_id).values(user_id=None))
    session.exec(delete(ForumRead).where(ForumRead.user_id == user_id))
    session.exec(delete(ForumMention).where(ForumMention.user_id == user_id))
    session.exec(delete(ForumBoardNotify).where(ForumBoardNotify.user_id == user_id))
    session.exec(delete(ForumBoardMember).where(ForumBoardMember.user_id == user_id))
    session.exec(update(ForumBoard).where(ForumBoard.created_by == user_id).values(created_by=None))
