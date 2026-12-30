"""Emoji reactions, the same for chat messages and forum posts.

ChatReaction and ForumReaction are alike apart from the column that says what they
are on, so these take the table and that column's name.
"""

from fastapi import HTTPException
from sqlmodel import Session, col, select

from .i18n import tr
from .models import ReactionRead, ReactionSet, User, utcnow

# Different emoji on one message; anyone can still join the ones already there.
MAX_EMOJI = 20


def _same(emoji: str) -> str:
    """❤ and ❤️ are the same emoji, with and without the mark that asks for colour."""
    return emoji.replace("\ufe0f", "")


def reactions_for(session: Session, table, key: str, ids: list[int], user: User) -> dict[int, list[ReactionRead]]:
    """The reactions on each message or post, in the order they were first used."""
    out: dict[int, list[ReactionRead]] = {}
    if not ids:
        return out
    target = getattr(table, key)
    rows = session.exec(
        select(target, table.emoji, table.user_id, User.username)
        .join(User, User.id == table.user_id).where(col(target).in_(ids)).order_by(col(table.id))
    ).all()
    for item_id, emoji, user_id, name in rows:
        found = out.setdefault(item_id, [])
        r = next((r for r in found if r.emoji == emoji), None)
        if r is None:
            r = ReactionRead(emoji=emoji)
            found.append(r)
        r.people.append(name)
        r.mine = r.mine or user_id == user.id
    return out


def set_reaction(session: Session, table, key: str, item, body: ReactionSet, user: User) -> None:
    """Add or take away this person's emoji on a message or post. Doing it twice changes nothing."""
    rows = session.exec(select(table).where(getattr(table, key) == item.id)).all()
    alike = [r for r in rows if _same(r.emoji) == _same(body.emoji)]
    mine = [r for r in alike if r.user_id == user.id]
    if body.on == bool(mine):
        return
    if body.on:
        if not alike and len({r.emoji for r in rows}) >= MAX_EMOJI:
            raise HTTPException(409, tr("That's enough different emoji on one message"))
        session.add(table(**{key: item.id}, user_id=user.id, emoji=alike[0].emoji if alike else body.emoji))
    for r in mine:
        session.delete(r)
    item.reacted_at = utcnow()
    session.add(item)
    session.commit()
    session.refresh(item)
