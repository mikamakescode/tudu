"""The /api/chat endpoints: chat rooms for the people on this server.

Every server has an "Everyone" room that all accounts are in, also ones made later.
Anyone can make more rooms, for everyone or for the people they pick. Apps ask for
new messages every few seconds while a room is open (after=<last id>), and the
room list tells each person how many messages they haven't read yet.
"""

import logging
import re

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Query, Response
from sqlalchemy import delete, func, update
from sqlmodel import Session, col, select

from . import db, push
from .auth import require_auth
from .db import get_session
from .i18n import N_, renamed, shown, tr
from .models import (
    ChatMember,
    ChatMessage,
    ChatMessageCreate,
    ChatMessageRead,
    ChatPerson,
    ChatReaction,
    ChatRead,
    ChatReadMark,
    ChatRoom,
    ChatRoomCreate,
    ChatRoomRead,
    ChatRoomUpdate,
    ReactionRead,
    ReactionSet,
    User,
    as_utc,
    utcnow,
)
from .reactions import reactions_for, set_reaction

log = logging.getLogger("tudu")

chat_api = APIRouter(prefix="/api/chat", dependencies=[Depends(require_auth)])

DEFAULT_ROOM = N_("Everyone")


def ensure_default_room(session: Session) -> None:
    if session.exec(select(ChatRoom).where(ChatRoom.is_default == True)).first() is None:  # noqa: E712
        session.add(ChatRoom(name=DEFAULT_ROOM, icon="💬", everyone=True, is_default=True))
        session.commit()


def _people(session: Session) -> dict[int, str]:
    return {u.id: u.username for u in session.exec(select(User).order_by(col(User.username)))}


def mentioned(people: dict[int, str], text: str) -> set[int]:
    """The accounts @mentioned in a text (names are matched whole, any case)."""
    low = text.lower()
    out = set()
    for uid, name in people.items():
        if name and re.search(r"(?<![\w@])@" + re.escape(name.lower()) + r"(?![\w])", low):
            out.add(uid)
    return out


def _member_ids(session: Session, room: ChatRoom, people: dict[int, str] | None = None) -> list[int]:
    if room.everyone:
        return list((people or _people(session)).keys())
    return list(session.exec(select(ChatMember.user_id).where(ChatMember.room_id == room.id)))


def _can_see(session: Session, room: ChatRoom, user: User) -> bool:
    if room.everyone:
        return True
    return session.exec(
        select(ChatMember).where(ChatMember.room_id == room.id, ChatMember.user_id == user.id)
    ).first() is not None


def _can_manage(room: ChatRoom, user: User) -> bool:
    return user.is_admin or (room.created_by is not None and room.created_by == user.id)


def _get(session: Session, user: User, room_id: int) -> ChatRoom:
    room = session.get(ChatRoom, room_id)
    if room is None or not _can_see(session, room, user):
        raise HTTPException(404, tr("Chat room not found"))
    return room


def _read_row(session: Session, room_id: int, user_id: int) -> ChatRead:
    row = session.exec(select(ChatRead).where(ChatRead.room_id == room_id, ChatRead.user_id == user_id)).first()
    if row is None:
        row = ChatRead(room_id=room_id, user_id=user_id)
    return row


def _msg(m: ChatMessage, user: User, reactions: list[ReactionRead] | None = None) -> ChatMessageRead:
    return ChatMessageRead(
        id=m.id, room_id=m.room_id, user_id=m.user_id, author=m.author,
        body="" if m.deleted else m.body, created_at=m.created_at, edited_at=m.edited_at,
        deleted=m.deleted, mine=m.user_id == user.id, reactions=reactions or [],
    )


def _msgs(session: Session, rows: list[ChatMessage], user: User) -> list[ChatMessageRead]:
    """Messages with their reactions."""
    found = reactions_for(session, ChatReaction, "message_id", [m.id for m in rows], user)
    return [_msg(m, user, found.get(m.id)) for m in rows]


def _room(session: Session, room: ChatRoom, user: User, people: dict[int, str]) -> ChatRoomRead:
    read = _read_row(session, room.id, user.id)
    unread = session.exec(
        select(func.count()).where(
            ChatMessage.room_id == room.id, ChatMessage.id > read.last_read_id,
            (ChatMessage.user_id == None) | (ChatMessage.user_id != user.id),  # noqa: E711
            ChatMessage.deleted == False,  # noqa: E712
        )
    ).one()
    last = session.exec(
        select(ChatMessage).where(ChatMessage.room_id == room.id).order_by(col(ChatMessage.id).desc()).limit(1)
    ).first()
    members = [ChatPerson(id=i, username=people[i]) for i in _member_ids(session, room, people) if i in people]
    members.sort(key=lambda p: p.username)
    # Unread messages that @mention you (these notify even in a muted room).
    mention = False
    if unread:
        fresh = session.exec(
            select(ChatMessage.body).where(
                ChatMessage.room_id == room.id, ChatMessage.id > read.last_read_id,
                (ChatMessage.user_id == None) | (ChatMessage.user_id != user.id),  # noqa: E711
                ChatMessage.deleted == False,  # noqa: E712
            ).order_by(col(ChatMessage.id).desc()).limit(200)
        ).all()
        mine = {user.id: user.username}
        mention = any(mentioned(mine, b) for b in fresh)
    return ChatRoomRead(
        **room.model_dump() | {"name": shown(room.name, DEFAULT_ROOM)}, members=members, unread=int(unread or 0), last_read_id=read.last_read_id,
        last_message=_msg(last, user) if last else None, muted=read.muted, mentioned=mention,
        can_manage=_can_manage(room, user),
    )


def _set_members(session: Session, room: ChatRoom, ids: list[int], me: User) -> None:
    people = _people(session)
    wanted = {i for i in ids if i in people} | {me.id}
    unknown = [i for i in ids if i not in people]
    if unknown:
        raise HTTPException(404, tr("Account not found"))
    session.exec(delete(ChatMember).where(ChatMember.room_id == room.id))
    for i in sorted(wanted):
        session.add(ChatMember(room_id=room.id, user_id=i))


@chat_api.get("/people", response_model=list[ChatPerson])
def people(session: Session = Depends(get_session)):
    """Everyone with an account here, to pick who is in a room."""
    return [ChatPerson(id=i, username=n) for i, n in _people(session).items()]


@chat_api.get("/rooms", response_model=list[ChatRoomRead])
def list_rooms(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Your rooms, the newest conversation first."""
    ensure_default_room(session)
    people = _people(session)
    mine = select(ChatMember.room_id).where(ChatMember.user_id == user.id)
    rooms = session.exec(
        select(ChatRoom).where((ChatRoom.everyone == True) | col(ChatRoom.id).in_(mine))  # noqa: E712
        .order_by(col(ChatRoom.is_default).desc(), col(ChatRoom.last_at).desc(), col(ChatRoom.id).desc())
    ).all()
    return [_room(session, r, user, people) for r in rooms]


@chat_api.post("/rooms", response_model=ChatRoomRead, status_code=201)
def create_room(body: ChatRoomCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    room = ChatRoom(name=body.name.strip() or tr("Chat"), icon=body.icon, everyone=body.everyone, created_by=user.id)
    session.add(room)
    session.flush()
    if not body.everyone:
        _set_members(session, room, body.member_ids, user)
    session.commit()
    session.refresh(room)
    return _room(session, room, user, _people(session))


@chat_api.get("/rooms/{room_id}", response_model=ChatRoomRead)
def get_room(room_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _room(session, _get(session, user, room_id), user, _people(session))


@chat_api.patch("/rooms/{room_id}", response_model=ChatRoomRead)
def update_room(
    room_id: int, body: ChatRoomUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    room = _get(session, user, room_id)
    if not _can_manage(room, user):
        raise HTTPException(403, tr("Only the person who made this room (or an admin) can change it"))
    changes = body.model_dump(exclude_unset=True)
    if room.is_default and changes.get("everyone") is False:
        raise HTTPException(409, tr("The Everyone room always includes everyone"))
    if "name" in changes and changes["name"] is not None:
        room.name = renamed(changes["name"], room.name, DEFAULT_ROOM)
    if changes.get("icon") is not None:
        room.icon = changes["icon"]
    if changes.get("everyone") is not None:
        if changes["everyone"] and not room.everyone:
            session.exec(delete(ChatMember).where(ChatMember.room_id == room.id))
        elif not changes["everyone"] and room.everyone and body.member_ids is None:
            # From everyone to some: start from everyone who's here now.
            _set_members(session, room, list(_people(session)), user)
        room.everyone = changes["everyone"]
    if body.member_ids is not None and not room.everyone:
        _set_members(session, room, body.member_ids, user)
    session.add(room)
    session.commit()
    session.refresh(room)
    return _room(session, room, user, _people(session))


@chat_api.delete("/rooms/{room_id}", status_code=204)
def delete_room(room_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    room = _get(session, user, room_id)
    if room.is_default:
        raise HTTPException(409, tr("The Everyone room can't be deleted"))
    if not _can_manage(room, user):
        raise HTTPException(403, tr("Only the person who made this room (or an admin) can delete it"))
    messages = select(ChatMessage.id).where(ChatMessage.room_id == room.id)
    session.exec(delete(ChatReaction).where(col(ChatReaction.message_id).in_(messages)))
    for model in (ChatMessage, ChatMember, ChatRead):
        session.exec(delete(model).where(model.room_id == room.id))
    session.delete(room)
    session.commit()
    return Response(status_code=204)


@chat_api.post("/rooms/{room_id}/leave", status_code=204)
def leave_room(room_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    room = _get(session, user, room_id)
    if room.everyone:
        raise HTTPException(409, tr("Everyone is in this room. Mute it instead."))
    session.exec(delete(ChatMember).where(ChatMember.room_id == room.id, ChatMember.user_id == user.id))
    session.exec(delete(ChatRead).where(ChatRead.room_id == room.id, ChatRead.user_id == user.id))
    session.commit()
    return Response(status_code=204)


@chat_api.post("/rooms/{room_id}/read", response_model=ChatRoomRead)
def mark_read(
    room_id: int, body: ChatReadMark, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    """Mark messages up to last_read_id as read (never moves back), and/or mute the room."""
    room = _get(session, user, room_id)
    row = _read_row(session, room.id, user.id)
    if body.last_read_id is not None:
        newest = session.exec(select(func.max(ChatMessage.id)).where(ChatMessage.room_id == room.id)).one() or 0
        row.last_read_id = max(row.last_read_id, min(body.last_read_id, newest))
    if body.muted is not None:
        row.muted = body.muted
    session.add(row)
    session.commit()
    return _room(session, room, user, _people(session))


@chat_api.get("/rooms/{room_id}/messages", response_model=list[ChatMessageRead])
def list_messages(
    room_id: int,
    after: int | None = None,
    before: int | None = None,
    limit: int = Query(default=60, ge=1, le=200),
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Messages oldest first: the newest ones, those after an id (new ones) or before one (older ones).

    With after, edits and deletes since are not included; ask with since_edit for those.
    """
    room = _get(session, user, room_id)
    q = select(ChatMessage).where(ChatMessage.room_id == room.id)
    if after is not None:
        rows = session.exec(q.where(ChatMessage.id > after).order_by(col(ChatMessage.id)).limit(limit)).all()
        return _msgs(session, rows, user)
    if before is not None:
        q = q.where(ChatMessage.id < before)
    rows = session.exec(q.order_by(col(ChatMessage.id).desc()).limit(limit)).all()
    return _msgs(session, rows[::-1], user)


def _notify(room_id: int, message_id: int) -> None:
    """Tell the other people in the room, on the devices where they turned notifications on."""
    try:
        with Session(db.engine) as session:
            room = session.get(ChatRoom, room_id)
            m = session.get(ChatMessage, message_id)
            if room is None or m is None:
                return
            muted = set(session.exec(
                select(ChatRead.user_id).where(ChatRead.room_id == room.id, ChatRead.muted == True)  # noqa: E712
            ))

            def title(mention: bool) -> str:
                if mention:
                    return tr("{author} mentioned you", author=m.author) if room.is_default else tr("{author} mentioned you in {room}", author=m.author, room=room.name)
                return m.author if room.is_default else tr("{author} in {room}", author=m.author, room=room.name)

            body = m.body if len(m.body) <= 180 else m.body[:177] + "…"
            people = _people(session)
            called = mentioned(people, m.body)
            for uid in _member_ids(session, room, people):
                if uid == m.user_id or (uid in muted and uid not in called):
                    continue
                push.send_to(session, uid, lambda: {"title": title(uid in called), "body": body, "tag": f"chat-{room.id}", "url": f"#/chat/{room.id}"})
    except Exception as e:  # never let a notification break sending
        log.warning("Chat notification failed: %s", e)


@chat_api.post("/rooms/{room_id}/messages", response_model=ChatMessageRead, status_code=201)
def send_message(
    room_id: int,
    body: ChatMessageCreate,
    background: BackgroundTasks,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    room = _get(session, user, room_id)
    text = body.body.strip()
    if not text:
        raise HTTPException(422, tr("Write something first"))
    m = ChatMessage(room_id=room.id, user_id=user.id, author=user.username, body=text)
    session.add(m)
    room.last_at = utcnow()
    session.add(room)
    session.flush()
    # Your own message counts as read.
    row = _read_row(session, room.id, user.id)
    row.last_read_id = max(row.last_read_id, m.id)
    session.add(row)
    session.commit()
    session.refresh(m)
    background.add_task(_notify, room.id, m.id)
    return _msg(m, user)


def _own_message(session: Session, user: User, room_id: int, message_id: int, admin_ok: bool) -> ChatMessage:
    _get(session, user, room_id)
    m = session.get(ChatMessage, message_id)
    if m is None or m.room_id != room_id or m.deleted:
        raise HTTPException(404, tr("Message not found"))
    if m.user_id != user.id and not (admin_ok and user.is_admin):
        raise HTTPException(403, tr("That's someone else's message"))
    return m


@chat_api.patch("/rooms/{room_id}/messages/{message_id}", response_model=ChatMessageRead)
def edit_message(
    room_id: int,
    message_id: int,
    body: ChatMessageCreate,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    m = _own_message(session, user, room_id, message_id, admin_ok=False)
    text = body.body.strip()
    if not text:
        raise HTTPException(422, tr("Write something first"))
    m.body = text
    m.edited_at = utcnow()
    session.add(m)
    session.commit()
    session.refresh(m)
    return _msgs(session, [m], user)[0]


@chat_api.delete("/rooms/{room_id}/messages/{message_id}", response_model=ChatMessageRead)
def delete_message(
    room_id: int, message_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    """Your own messages (admins: anyone's). It stays as "message deleted" so the conversation still reads."""
    m = _own_message(session, user, room_id, message_id, admin_ok=True)
    m.deleted = True
    m.body = ""
    m.edited_at = utcnow()
    session.add(m)
    session.exec(delete(ChatReaction).where(ChatReaction.message_id == m.id))
    session.commit()
    session.refresh(m)
    return _msg(m, user)


@chat_api.put("/rooms/{room_id}/messages/{message_id}/reactions", response_model=ChatMessageRead)
def react(
    room_id: int,
    message_id: int,
    body: ReactionSet,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Put an emoji on anyone's message in a room you're in, or take yours away."""
    _get(session, user, room_id)
    m = session.get(ChatMessage, message_id)
    if m is None or m.room_id != room_id or m.deleted:
        raise HTTPException(404, tr("Message not found"))
    set_reaction(session, ChatReaction, "message_id", m, body, user)
    return _msgs(session, [m], user)[0]


@chat_api.get("/rooms/{room_id}/changes", response_model=list[ChatMessageRead])
def changed_messages(
    room_id: int,
    since: str,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Messages edited, deleted or reacted to since a time (as given in edited_at), so open rooms stay right."""
    from datetime import datetime

    room = _get(session, user, room_id)
    try:
        t = as_utc(datetime.fromisoformat(since.replace("Z", "+00:00")))
    except ValueError:
        raise HTTPException(422, tr("since must be a time")) from None
    rows = session.exec(
        select(ChatMessage).where(ChatMessage.room_id == room.id, (ChatMessage.edited_at > t) | (ChatMessage.reacted_at > t))
        .order_by(col(ChatMessage.id)).limit(200)
    ).all()
    return _msgs(session, rows, user)


def forget_user(session: Session, user_id: int) -> None:
    """When an account is deleted: its messages stay (with its name), its memberships and reactions go."""
    session.exec(delete(ChatReaction).where(ChatReaction.user_id == user_id))
    session.exec(update(ChatMessage).where(ChatMessage.user_id == user_id).values(user_id=None))
    session.exec(delete(ChatMember).where(ChatMember.user_id == user_id))
    session.exec(delete(ChatRead).where(ChatRead.user_id == user_id))
    session.exec(update(ChatRoom).where(ChatRoom.created_by == user_id).values(created_by=None))
