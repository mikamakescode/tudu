"""The /api/notes endpoints: notes in Markdown, private unless shared.

A note belongs to the person who made it. They can share it with other accounts
on this server, to read only or to write in too. Saves say which version they
started from; when someone else saved in between, both changes are merged
(notes.merge3), so two people can write in one note at the same time.

Deleting a note puts it in the trash for 30 days. Someone a note is shared with
can't delete it, only take it off their own list.
"""

import secrets
from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, Response
from sqlalchemy import delete
from sqlmodel import Session, col, select

from .auth import require_auth
from .db import get_session
from .models import (
    Note,
    NoteCreate,
    NoteRead,
    NoteRevision,
    NoteRevisionRead,
    NoteShare,
    NoteShareItem,
    NoteUpdate,
    Project,
    User,
    as_utc,
    utcnow,
)
from .notes import merge3

notes_api = APIRouter(prefix="/api/notes", dependencies=[Depends(require_auth)])

TRASH_DAYS = 30
# Recent versions are all kept (a writer may still be working from one of them);
# older ones thin out to the last of each writing session.
KEEP_ALL = timedelta(days=2)
SESSION_GAP = timedelta(minutes=15)
MAX_REVISIONS = 300


def _people(session: Session) -> dict[int, str]:
    return {u.id: u.username for u in session.exec(select(User))}


def _shares(session: Session, note_id: int) -> list[NoteShare]:
    return list(session.exec(select(NoteShare).where(NoteShare.note_id == note_id)))


def _access(session: Session, note: Note, user: User) -> tuple[bool, bool]:
    """(can see, can edit)."""
    if note.user_id == user.id:
        return True, True
    if note.trashed_at is not None:
        return False, False
    share = session.exec(select(NoteShare).where(NoteShare.note_id == note.id, NoteShare.user_id == user.id)).first()
    return (share is not None, bool(share and share.can_edit))


def _read(session: Session, note: Note, user: User, people: dict[int, str] | None = None, merge: str = "", merged_with: str = "") -> NoteRead:
    people = people or _people(session)
    mine = note.user_id == user.id
    shares = _shares(session, note.id)
    can_edit = mine or any(s.user_id == user.id and s.can_edit for s in shares)
    return NoteRead(
        id=note.id,
        uid=note.uid,
        title=note.title,
        body=note.body,
        icon=note.icon,
        notebook=note.notebook,
        kind=note.kind,
        pinned=note.pinned,
        hidden=note.hidden,
        project_id=note.project_id if mine else None,
        version=note.version,
        trashed=note.trashed_at is not None,
        owner_id=note.user_id,
        owner=people.get(note.user_id, ""),
        mine=mine,
        can_edit=can_edit,
        # Owners see everyone; others see who else has it, so they know who reads along.
        shares=[NoteShareItem(user_id=s.user_id, username=people.get(s.user_id, ""), can_edit=s.can_edit) for s in shares],
        updated_by=people.get(note.updated_by, "") if note.updated_by else "",
        created_at=note.created_at,
        updated_at=note.updated_at,
        merge=merge,
        merged_with=merged_with,
    )


def _get(session: Session, user: User, note_id: int, edit: bool = False) -> Note:
    note = session.get(Note, note_id)
    if note is None:
        raise HTTPException(404, "Note not found")
    see, can_edit = _access(session, note, user)
    if not see:
        raise HTTPException(404, "Note not found")
    if edit and not can_edit:
        raise HTTPException(403, "This note is shared with you to read only")
    return note


def _own(session: Session, user: User, note_id: int) -> Note:
    note = session.get(Note, note_id)
    if note is None or note.user_id != user.id:
        raise HTTPException(404, "Note not found")
    return note


def _check_project(session: Session, user: User, project_id: int | None) -> int | None:
    if not project_id:
        return None
    p = session.get(Project, project_id)
    if p is None or p.user_id != user.id:
        raise HTTPException(422, "No such project")
    return project_id


def _revision(session: Session, note: Note, user: User) -> None:
    session.add(NoteRevision(note_id=note.id, version=note.version, title=note.title, body=note.body, user_id=user.id, at=utcnow()))


def _prune(session: Session, note_id: int) -> None:
    revs = list(session.exec(select(NoteRevision).where(NoteRevision.note_id == note_id).order_by(col(NoteRevision.version))))
    now = utcnow()
    drop: list[int] = []
    for i, r in enumerate(revs[:-1]):
        nxt = revs[i + 1]
        old = now - as_utc(r.at) > KEEP_ALL
        same_session = nxt.user_id == r.user_id and as_utc(nxt.at) - as_utc(r.at) < SESSION_GAP
        if old and same_session:
            drop.append(r.id)
    kept = [r for r in revs if r.id not in drop]
    if len(kept) > MAX_REVISIONS:
        drop += [r.id for r in kept[: len(kept) - MAX_REVISIONS]]
    if drop:
        session.exec(delete(NoteRevision).where(col(NoteRevision.id).in_(drop)))


def _empty_trash(session: Session, user: User) -> None:
    cutoff = utcnow() - timedelta(days=TRASH_DAYS)
    old = [n for n in session.exec(select(Note).where(Note.user_id == user.id, Note.trashed_at != None)) if as_utc(n.trashed_at) < cutoff]  # noqa: E711
    for n in old:
        _forget(session, n)
    if old:
        session.commit()


def _forget(session: Session, note: Note) -> None:
    session.exec(delete(NoteShare).where(NoteShare.note_id == note.id))
    session.exec(delete(NoteRevision).where(NoteRevision.note_id == note.id))
    session.delete(note)


def clean_folder(path: str) -> str:
    """ " Home / Garden/ " -> "Home/Garden": no empty parts, no slashes at the ends."""
    return "/".join(p.strip() for p in path.replace("\\", "/").split("/") if p.strip() and p.strip() not in (".", ".."))[:300]


def forget_user_notes(session: Session, user_id: int) -> None:
    """For deleting an account: its notes, folders and files, and its places in other people's."""
    from .models import NoteFile, NoteFolder
    from .note_vault import file_path

    for n in session.exec(select(Note).where(Note.user_id == user_id)):
        _forget(session, n)
    session.exec(delete(NoteShare).where(NoteShare.user_id == user_id))
    session.exec(delete(NoteFolder).where(NoteFolder.user_id == user_id))
    for f in session.exec(select(NoteFile).where(NoteFile.user_id == user_id)):
        file_path(f).unlink(missing_ok=True)
        session.delete(f)


@notes_api.get("", response_model=list[NoteRead])
def list_notes(
    q: str = "",
    trash: bool = False,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """The person's own notes and the ones shared with them, newest change first.

    `q` keeps notes whose title or text has all its words; `trash` lists the trash instead.
    """
    _empty_trash(session, user)
    people = _people(session)
    if trash:
        notes = list(session.exec(select(Note).where(Note.user_id == user.id, Note.trashed_at != None)))  # noqa: E711
    else:
        shared_ids = select(NoteShare.note_id).where(NoteShare.user_id == user.id)
        notes = list(session.exec(
            select(Note).where(Note.trashed_at == None, (Note.user_id == user.id) | col(Note.id).in_(shared_ids))  # noqa: E711
        ))
    words = q.lower().split()
    if words:
        notes = [n for n in notes if all(w in (n.title + "\n" + n.body).lower() for w in words)]
    notes.sort(key=lambda n: as_utc(n.updated_at), reverse=True)
    return [_read(session, n, user, people) for n in notes]


@notes_api.post("", response_model=NoteRead, status_code=201)
def create_note(body: NoteCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """A new note. Sending the same uid twice (a phone retrying) gives back the first one."""
    if body.uid:
        found = session.exec(select(Note).where(Note.user_id == user.id, Note.uid == body.uid)).first()
        if found is not None:
            return _read(session, found, user)
    note = Note(
        user_id=user.id,
        uid=body.uid or secrets.token_hex(8),
        title=body.title.strip(),
        body=body.body,
        icon=body.icon.strip(),
        notebook=clean_folder(body.notebook),
        kind="canvas" if body.kind == "canvas" else "",
        pinned=body.pinned,
        hidden=body.hidden,
        project_id=_check_project(session, user, body.project_id),
        updated_by=user.id,
    )
    session.add(note)
    session.commit()
    session.refresh(note)
    _revision(session, note, user)
    session.commit()
    return _read(session, note, user)


@notes_api.get("/{note_id}", response_model=NoteRead)
def get_note(note_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _read(session, _get(session, user, note_id), user)


@notes_api.patch("/{note_id}", response_model=NoteRead)
def update_note(note_id: int, body: NoteUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Change a note. Title and text changes made from an older version are merged with what's there now."""
    note = _get(session, user, note_id, edit=True)
    mine = note.user_id == user.id
    merge = ""
    others: set[str] = set()
    title, text = note.title, note.body
    if body.title is not None or body.body is not None:
        new_title = body.title.strip() if body.title is not None else note.title
        new_body = body.body if body.body is not None else note.body
        base_v = body.base_version if body.base_version is not None else note.version
        if base_v < note.version:
            # Who saved since this writer's starting point: a merge with only one's own
            # earlier saves (a phone catching up) is nothing to mention.
            people = _people(session)
            others = {
                people.get(r.user_id, "")
                for r in session.exec(select(NoteRevision).where(NoteRevision.note_id == note.id, NoteRevision.version > base_v))
                if r.user_id != user.id
            }
            base = session.exec(
                select(NoteRevision).where(NoteRevision.note_id == note.id, NoteRevision.version == base_v)
            ).first()
            if base is None:
                # Too old to merge: this save wins, and what was there is kept in History.
                merge = "conflict"
                title, text = new_title, new_body
            else:
                text, clashed = merge3(base.body, note.body, new_body)
                title = new_title if new_title != base.title else note.title
                merge = "conflict" if clashed else "merged"
        else:
            title, text = new_title, new_body
    if (title, text) != (note.title, note.body):
        note.title, note.body = title, text
        note.version += 1
        note.updated_by = user.id
        note.updated_at = utcnow()
        _revision(session, note, user)
    # How the note is filed is the owner's business.
    if mine:
        if body.icon is not None:
            note.icon = body.icon.strip()
        if body.notebook is not None:
            note.notebook = clean_folder(body.notebook)
        if body.pinned is not None:
            note.pinned = body.pinned
        if body.hidden is not None:
            note.hidden = body.hidden
        if body.project_id is not None:
            note.project_id = _check_project(session, user, body.project_id)
    session.add(note)
    session.commit()
    _prune(session, note.id)
    session.commit()
    session.refresh(note)
    if not others:
        merge = ""
    return _read(session, note, user, merge=merge, merged_with=", ".join(sorted(n for n in others if n)))


@notes_api.delete("/{note_id}", status_code=204)
def delete_note(
    note_id: int,
    forever: bool = False,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Owner: to the trash (or gone with forever=true). Others: off their list."""
    note = _get(session, user, note_id) if not forever else _own(session, user, note_id)
    if note.user_id != user.id:
        session.exec(delete(NoteShare).where(NoteShare.note_id == note.id, NoteShare.user_id == user.id))
    elif forever:
        _forget(session, note)
    else:
        note.trashed_at = utcnow()
        session.add(note)
    session.commit()
    return Response(status_code=204)


@notes_api.post("/{note_id}/restore", response_model=NoteRead)
def restore_note(note_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    note = _own(session, user, note_id)
    note.trashed_at = None
    session.add(note)
    session.commit()
    session.refresh(note)
    return _read(session, note, user)


@notes_api.put("/{note_id}/shares", response_model=NoteRead)
def set_shares(
    note_id: int,
    shares: list[NoteShareItem],
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Who the note is shared with, and whether each can write in it. Only the owner can change this."""
    note = _own(session, user, note_id)
    people = _people(session)
    wanted: dict[int, bool] = {}
    for s in shares:
        if s.user_id not in people:
            raise HTTPException(422, "No such person")
        if s.user_id != user.id:
            wanted[s.user_id] = s.can_edit
    have = {s.user_id: s for s in _shares(session, note.id)}
    for uid, s in have.items():
        if uid not in wanted:
            session.delete(s)
        elif s.can_edit != wanted[uid]:
            s.can_edit = wanted[uid]
            session.add(s)
    for uid, can_edit in wanted.items():
        if uid not in have:
            session.add(NoteShare(note_id=note.id, user_id=uid, can_edit=can_edit))
    session.commit()
    return _read(session, note, user, people)


@notes_api.get("/{note_id}/history", response_model=list[NoteRevisionRead])
def history(note_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Earlier versions of the note, newest first."""
    note = _get(session, user, note_id)
    people = _people(session)
    revs = session.exec(
        select(NoteRevision).where(NoteRevision.note_id == note.id).order_by(col(NoteRevision.version).desc())
    )
    return [NoteRevisionRead(version=r.version, title=r.title, body=r.body, by=people.get(r.user_id, ""), at=r.at) for r in revs]
