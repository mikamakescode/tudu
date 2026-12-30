"""The invitation to a gathering: a page that guests open without an account.

Everyone can get the same link. A guest who answers gets a key, kept in their browser, so they
can change their answer later. Guests already on the host's list have a key from the start, and
can be sent a link of their own (the key after a #), so that the page knows who they are.
"""

from sqlmodel import Session, col, select
from fastapi import APIRouter, Depends, HTTPException

from . import push
from .db import get_session
from .i18n import tr
from .models import (
    Gathering,
    GatheringDate,
    GatheringGuest,
    GatheringMoment,
    GatheringSupply,
    GatheringVote,
    InvitationAnswer,
    InvitationBring,
    PublicLink,
    User,
    utcnow,
)
from .public_links import OpenPage, VisitorKey, new_key, open_page, show, visitor

invitation_api = APIRouter(prefix="/api/open")

MAX_GUESTS = 500


def _on(g: Gathering, part: str) -> bool:
    return part in g.parts.split(",")


def _gathering(session: Session, link: PublicLink) -> Gathering:
    g = session.get(Gathering, link.target_id)
    if g is None or not _on(g, "invite"):
        raise HTTPException(404, tr("This invitation has been closed. Ask the host."))
    return g


def _guest(session: Session, g: Gathering, key: str | None) -> GatheringGuest | None:
    if not key:
        return None
    return session.exec(select(GatheringGuest).where(GatheringGuest.gathering_id == g.id, GatheringGuest.key == key)).first()


def _rows(session: Session, model: type, g: Gathering) -> list:
    return list(session.exec(select(model).where(model.gathering_id == g.id).order_by(col(model.id))))


def _iso(d) -> str | None:
    return d.isoformat() if d else None


@open_page("invitation")
def invitation(session: Session, link: PublicLink, key: str | None) -> OpenPage | None:
    g = session.get(Gathering, link.target_id)
    if g is None or not _on(g, "invite"):
        return None
    host = session.get(User, g.user_id)
    me = _guest(session, g, key)
    guests = _rows(session, GatheringGuest, g)
    votes = _rows_votes(session, g)
    # Only what guests are meant to see: no notes, prices, booking numbers or other people's answers.
    data = {
        "icon": g.icon or {"party": "🎉", "dinner": "🍽️", "trip": "🧳", "celebration": "🎂", "meetup": "☕"}.get(g.kind, "✨"),
        "title": g.title,
        # "admin" is a role, not somebody's name.
        "host": g.invite_host or (host.username if host and host.username != "admin" else ""),
        "cancelled": g.status == "cancelled",
        "start_date": _iso(g.start_date),
        "end_date": _iso(g.end_date),
        "start_time": g.start_time,
        "end_time": g.end_time,
        "place": g.place,
        "text": g.invite_text,
        "question": g.invite_question,
        "answer_by": _iso(g.answer_by),
        "ask_people": g.ask_people,
        "ask_diet": g.ask_diet,
        "coming": [{"name": x.name, "people": x.people} for x in guests if x.reply == "yes"] if g.show_guests else None,
        "programme": [
            {"title": m.title, "day": _iso(m.day or g.start_date), "time": m.time}
            for m in sorted(
                (m for m in _rows(session, GatheringMoment, g) if not m.idea),
                key=lambda m: (_iso(m.day or g.start_date) or "", m.time or "99:99", m.id),
            )
        ] if g.show_programme and _on(g, "programme") else [],
        # Days to vote on, until there is one.
        "dates": [] if g.start_date else [
            {
                "id": d.id, "day": _iso(d.day), "time": d.time,
                "yes": sum(1 for v in votes if v.date_id == d.id and v.vote == "yes"),
                "maybe": sum(1 for v in votes if v.date_id == d.id and v.vote == "maybe"),
                "mine": next((v.vote for v in votes if me and v.date_id == d.id and v.guest_id == me.id), None),
            }
            for d in sorted(_rows(session, GatheringDate, g), key=lambda d: (d.day, d.time or ""))
        ],
        "bring": [
            {"id": s.id, "title": s.title, "taken": bool(s.who) or s.done, "mine": bool(me and s.guest_id == me.id)}
            for s in _rows(session, GatheringSupply, g) if s.wanted
        ] if _on(g, "supplies") else [],
        "me": {
            "name": me.name, "reply": me.reply if me.reply in ("yes", "maybe", "no") else "", "people": me.people,
            "diet": [d for d in me.diet.split(",") if d], "note": me.note, "message": me.message, "answer": me.answer,
            "answered": me.answered_at is not None,
        } if me else None,
    }
    when = f"{g.start_date.day} {g.start_date:%B %Y}" if g.start_date else ""
    return OpenPage(title=g.title, description=", ".join(x for x in (when, g.place) if x) or tr("You're invited"), data=data)


def _rows_votes(session: Session, g: Gathering) -> list[GatheringVote]:
    return list(session.exec(select(GatheringVote).where(GatheringVote.gathering_id == g.id)))


@invitation_api.post("/{token}/answer")
def answer(
    body: InvitationAnswer,
    link: PublicLink = Depends(visitor("invitation")),
    key: str | None = VisitorKey,
    session: Session = Depends(get_session),
):
    g = _gathering(session, link)
    if g.status == "cancelled":
        raise HTTPException(409, tr("This has been cancelled."))
    name = " ".join(body.name.split())
    if not name:
        raise HTTPException(422, tr("Write your name first"))
    guest = _guest(session, g, key)
    if guest is None:
        guests = _rows(session, GatheringGuest, g)
        # Someone on the host's list who hasn't answered yet: don't list them twice.
        guest = next((x for x in guests if x.answered_at is None and x.reply in ("", "invited") and x.name.casefold() == name.casefold()), None)
        if guest is None:
            if len(guests) >= MAX_GUESTS:
                raise HTTPException(409, tr("The guest list is full. Ask the host."))
            guest = GatheringGuest(gathering_id=g.id, user_id=g.user_id, name=name)
        # A new key: whoever had a link of their own to this name keeps it no longer.
        guest.key = new_key()
    first, before = guest.answered_at is None, guest.reply
    guest.name = name
    if body.reply:
        guest.reply = body.reply
    elif not guest.reply:
        guest.reply = "invited"
    if g.ask_people:
        guest.people = body.people
    if g.ask_diet:
        guest.diet = ",".join(body.diet)
        guest.note = body.note.strip()
    guest.message = body.message.strip()
    if g.invite_question:
        guest.answer = body.answer.strip()
    guest.answered_at = utcnow()
    session.add(guest)
    session.flush()
    if not g.start_date:
        options = {d.id for d in _rows(session, GatheringDate, g)}
        for date_id, vote in body.votes.items():
            if date_id in options:
                row = session.get(GatheringVote, (date_id, guest.id)) or GatheringVote(date_id=date_id, guest_id=guest.id, gathering_id=g.id, vote=vote)
                row.vote = vote
                session.add(row)
    if guest.reply == "no":
        _put_back(session, g, guest)
    session.commit()
    if first or guest.reply != before:
        def says() -> str:
            name = f"{guest.name} ({guest.people})" if guest.reply == "yes" and guest.people > 1 else guest.name
            if guest.reply == "yes":
                return tr("{name} is coming.", name=name)
            if guest.reply == "maybe":
                return tr("{name} might come.", name=name)
            return tr("{name} can't come.", name=name) if guest.reply == "no" else tr("{name} voted for a day.", name=name)

        push.send_to(session, g.user_id, lambda: {"title": g.title, "body": says(), "tag": f"gather-{g.id}-{guest.id}", "url": f"#/gather/{g.id}"})
    return {"key": guest.key, "page": show(session, link, guest.key)}


def _put_back(session: Session, g: Gathering, guest: GatheringGuest) -> None:
    for s in session.exec(select(GatheringSupply).where(GatheringSupply.gathering_id == g.id, GatheringSupply.guest_id == guest.id)):
        s.guest_id, s.who = None, ""
        session.add(s)


@invitation_api.post("/{token}/bring")
def bring(
    body: InvitationBring,
    link: PublicLink = Depends(visitor("invitation")),
    key: str | None = VisitorKey,
    session: Session = Depends(get_session),
):
    """Pick something to bring, or put it back."""
    g = _gathering(session, link)
    guest = _guest(session, g, key)
    if guest is None or guest.answered_at is None:
        raise HTTPException(403, tr("Answer the invitation first, so the host knows who brings it"))
    s = session.get(GatheringSupply, body.supply_id)
    if s is None or s.gathering_id != g.id or not s.wanted:
        raise HTTPException(404, tr("That isn't on the list any more"))
    if body.bring and s.guest_id != guest.id:
        if s.who or s.done:
            raise HTTPException(409, tr("Someone else just picked that"))
        s.guest_id, s.who = guest.id, guest.name
    elif not body.bring and s.guest_id == guest.id:
        s.guest_id, s.who = None, ""
    session.add(s)
    session.commit()
    return show(session, link, key)
