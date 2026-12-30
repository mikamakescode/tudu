"""The /api/journal endpoints: one diary page per day, with a mood.

Pages are keyed by their day, so the phone can write offline and send the page
later (PUT is "this is the page now"). Writing an empty page deletes it.
"""

from datetime import date

from fastapi import APIRouter, Depends, HTTPException, Response
from sqlmodel import Session, col, select

from .auth import require_auth
from .db import get_session
from .i18n import tr
from .models import JournalEntry, JournalRead, JournalWrite, User, utcnow

journal_api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


def _find(session: Session, user: User, day: date) -> JournalEntry | None:
    return session.exec(
        select(JournalEntry).where(JournalEntry.user_id == user.id, JournalEntry.day == day)
    ).first()


def _blank(mood: str, text: str) -> bool:
    return not mood.strip() and not text.strip()


@journal_api.get("/journal", response_model=list[JournalRead])
def list_pages(
    q: str = "",
    start: date | None = None,
    end: date | None = None,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Every page, newest first. `q` keeps pages that mention all its words; start/end limit the days."""
    query = select(JournalEntry).where(JournalEntry.user_id == user.id)
    if start:
        query = query.where(JournalEntry.day >= start)
    if end:
        query = query.where(JournalEntry.day <= end)
    for word in q.split():
        query = query.where(col(JournalEntry.text).icontains(word))
    return session.exec(query.order_by(col(JournalEntry.day).desc())).all()


@journal_api.get("/journal/{day}", response_model=JournalRead)
def get_page(day: date, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    page = _find(session, user, day)
    if page is None:
        raise HTTPException(404, tr("Nothing written that day"))
    return page


@journal_api.put("/journal/{day}", response_model=JournalRead | None)
def write_page(
    day: date,
    body: JournalWrite,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Save the day's page as it is now. An empty page (no words, no mood) is removed and null is returned."""
    page = _find(session, user, day)
    if _blank(body.mood, body.text):
        if page is not None:
            session.delete(page)
            session.commit()
        return None
    if page is None:
        page = JournalEntry(user_id=user.id, day=day)
    page.mood = body.mood.strip()
    page.text = body.text
    page.updated_at = utcnow()
    session.add(page)
    session.commit()
    session.refresh(page)
    return page


@journal_api.delete("/journal/{day}", status_code=204)
def delete_page(day: date, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    page = _find(session, user, day)
    if page is not None:
        session.delete(page)
        session.commit()
    return Response(status_code=204)
