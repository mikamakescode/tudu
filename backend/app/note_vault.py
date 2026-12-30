"""Folders, files and whole-vault import/export for Notes.

- /api/note-folders: folders (kept while empty too). Renaming one moves everything in it.
- /api/note-files: pictures and other files put into notes. A note links to one by its
  name, Obsidian style: ![[photo.jpg]] shows it, [[report.pdf]] links to it.
- /api/notes-vault: everything as a zip laid out like an Obsidian vault (folders of .md
  files, .canvas boards and an attachments folder), and the same kind of zip read back in.
"""

import io
import json
import mimetypes
import re
import secrets
import zipfile
from pathlib import Path, PurePosixPath

from fastapi import APIRouter, Depends, HTTPException, Query, Request, Response
from sqlalchemy import delete
from sqlmodel import Session, col, select

from .auth import require_auth
from .config import settings
from .db import get_session
from .i18n import tr
from .models import Note, NoteFile, NoteFileRead, NoteFolder, NoteShare, User, utcnow
from .note_routes import _revision, clean_folder

folders_api = APIRouter(prefix="/api/note-folders", dependencies=[Depends(require_auth)])
files_api = APIRouter(prefix="/api/note-files", dependencies=[Depends(require_auth)])
vault_api = APIRouter(prefix="/api/notes-vault", dependencies=[Depends(require_auth)])

MAX_FILE = 25 * 1024 * 1024
MAX_VAULT = 300 * 1024 * 1024
ATTACHMENTS = "attachments"


def file_path(f: NoteFile) -> Path:
    return settings.data_dir / "note-files" / f"{f.user_id}-{f.id}.bin"


# ---------- Folders ----------

def _all_folders(session: Session, user: User) -> list[str]:
    """Saved folders, plus every folder a note is in (and the folders above those)."""
    paths = set(session.exec(select(NoteFolder.path).where(NoteFolder.user_id == user.id)))
    for nb in session.exec(select(Note.notebook).where(Note.user_id == user.id, Note.trashed_at == None, Note.notebook != "")):  # noqa: E711
        paths.add(nb)
    out = set()
    for p in paths:
        parts = p.split("/")
        for i in range(1, len(parts) + 1):
            out.add("/".join(parts[:i]))
    return sorted(out, key=str.lower)


@folders_api.get("", response_model=list[str])
def list_folders(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _all_folders(session, user)


@folders_api.post("", response_model=list[str], status_code=201)
def add_folder(body: dict, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    path = clean_folder(str(body.get("path", "")))
    if not path:
        raise HTTPException(422, tr("Give the folder a name"))
    if path not in _all_folders(session, user):
        session.add(NoteFolder(user_id=user.id, path=path))
        session.commit()
    return _all_folders(session, user)


def _under(path: str, folder: str) -> bool:
    return path == folder or path.startswith(folder + "/")


@folders_api.patch("", response_model=list[str])
def move_folder(body: dict, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Rename or move a folder: {"from": "Home", "to": "Life/Home"}. Its notes and folders go with it."""
    old = clean_folder(str(body.get("from", "")))
    new = clean_folder(str(body.get("to", "")))
    if not old or not new:
        raise HTTPException(422, tr("Say which folder and its new name"))
    if _under(new, old) and new != old:
        raise HTTPException(422, tr("A folder can't go inside itself"))
    for n in session.exec(select(Note).where(Note.user_id == user.id)):
        if _under(n.notebook, old):
            n.notebook = new + n.notebook[len(old):]
            session.add(n)
    for f in session.exec(select(NoteFolder).where(NoteFolder.user_id == user.id)):
        if _under(f.path, old):
            f.path = new + f.path[len(old):]
            session.add(f)
    if new not in [f.path for f in session.exec(select(NoteFolder).where(NoteFolder.user_id == user.id))]:
        session.add(NoteFolder(user_id=user.id, path=new))
    session.commit()
    return _all_folders(session, user)


@folders_api.delete("", response_model=list[str])
def delete_folder(path: str, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Remove a folder. Notes in it (and its folders) go to the trash."""
    folder = clean_folder(path)
    for n in session.exec(select(Note).where(Note.user_id == user.id, Note.trashed_at == None)):  # noqa: E711
        if _under(n.notebook, folder):
            n.trashed_at = utcnow()
            session.add(n)
    for f in session.exec(select(NoteFolder).where(NoteFolder.user_id == user.id)):
        if _under(f.path, folder):
            session.delete(f)
    session.commit()
    return _all_folders(session, user)


# ---------- Files ----------

def _safe_name(name: str) -> str:
    name = PurePosixPath(name.replace("\\", "/")).name.strip()
    name = re.sub(r'[\x00-\x1f<>:"|?*#^\[\]]', "", name)[:200]
    return name or "file"


def _unique_name(session: Session, user: User, name: str) -> str:
    taken = set(session.exec(select(NoteFile.name).where(NoteFile.user_id == user.id)))
    if name not in taken:
        return name
    stem, dot, ext = name.rpartition(".")
    if not dot:
        stem, ext = name, ""
    i = 2
    while f"{stem} {i}{dot}{ext}" in taken:
        i += 1
    return f"{stem} {i}{dot}{ext}"


def _store(session: Session, user: User, name: str, data: bytes, mime: str = "") -> NoteFile:
    name = _unique_name(session, user, _safe_name(name))
    mime = (mime or mimetypes.guess_type(name)[0] or "application/octet-stream")[:120]
    f = NoteFile(user_id=user.id, name=name, mime=mime, size=len(data))
    session.add(f)
    session.commit()
    session.refresh(f)
    path = file_path(f)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return f


def _read_file(f: NoteFile) -> NoteFileRead:
    return NoteFileRead(id=f.id, name=f.name, mime=f.mime, size=f.size, owner_id=f.user_id)


def _can_see_files_of(session: Session, user: User, owner_id: int) -> bool:
    """Your own files, and the files of someone who shares a note with you."""
    if owner_id == user.id:
        return True
    shared = select(NoteShare.note_id).where(NoteShare.user_id == user.id)
    return session.exec(
        select(Note.id).where(Note.user_id == owner_id, Note.trashed_at == None, col(Note.id).in_(shared))  # noqa: E711
    ).first() is not None


@files_api.get("", response_model=list[NoteFileRead])
def list_files(owner: int | None = None, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Your files (or, with owner=, the files of someone who shares notes with you)."""
    owner_id = owner or user.id
    if not _can_see_files_of(session, user, owner_id):
        raise HTTPException(404, tr("No such files"))
    files = session.exec(select(NoteFile).where(NoteFile.user_id == owner_id).order_by(col(NoteFile.name)))
    return [_read_file(f) for f in files]


@files_api.post("", response_model=NoteFileRead, status_code=201)
async def upload(request: Request, name: str = Query(..., max_length=255), session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Upload a file: its bytes as the body, its name as ?name=. A name in use gets a number."""
    data = await request.body()
    if not data:
        raise HTTPException(422, tr("The file is empty"))
    if len(data) > MAX_FILE:
        raise HTTPException(413, tr("The file is too big (25 MB at most)"))
    mime = request.headers.get("content-type", "").split(";")[0].strip()
    return _read_file(_store(session, user, name, data, "" if mime in ("", "application/octet-stream") else mime))


@files_api.get("/{file_id}")
def download(file_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    f = session.get(NoteFile, file_id)
    if f is None or not _can_see_files_of(session, user, f.user_id) or not file_path(f).exists():
        raise HTTPException(404, tr("No such file"))
    return Response(
        file_path(f).read_bytes(),
        media_type=f.mime,
        headers={"Cache-Control": "private, max-age=86400", "Content-Disposition": f'inline; filename="{f.name}"'},
    )


@files_api.delete("/{file_id}", status_code=204)
def delete_file(file_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    f = session.get(NoteFile, file_id)
    if f is None or f.user_id != user.id:
        raise HTTPException(404, tr("No such file"))
    file_path(f).unlink(missing_ok=True)
    session.delete(f)
    session.commit()
    return Response(status_code=204)


# ---------- The whole vault ----------

def _file_title(title: str) -> str:
    t = re.sub(r'[\\/:*?"<>|#^\[\]]', "-", title).strip(" .")
    return t or tr("Untitled")


def _front_matter(note: Note) -> str:
    """Tudu's own fields, as Obsidian properties, unless the note already has its own."""
    extra = []
    if note.icon:
        extra.append(f"icon: {json.dumps(note.icon, ensure_ascii=False)}")
    if note.pinned:
        extra.append("pinned: true")
    if note.hidden:
        extra.append("hidden: true")
    if not extra:
        return note.body
    body = note.body
    if body.startswith("---\n"):
        end = body.find("\n---", 4)
        if end > 0:
            have = body[4:end]
            missing = [e for e in extra if not re.search(rf"^{e.split(':')[0]}:", have, re.M)]
            return "---\n" + have.rstrip("\n") + ("\n" + "\n".join(missing) if missing else "") + body[end:]
    return "---\n" + "\n".join(extra) + "\n---\n" + body


@vault_api.get("/export")
def export_vault(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """All your notes as a zip that Obsidian opens as a vault."""
    buf = io.BytesIO()
    used: set[str] = set()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for folder in _all_folders(session, user):
            z.writestr(folder + "/", "")
        notes = session.exec(select(Note).where(Note.user_id == user.id, Note.trashed_at == None))  # noqa: E711
        for n in notes:
            ext = ".canvas" if n.kind == "canvas" else ".md"
            base = (n.notebook + "/" if n.notebook else "") + _file_title(n.title)
            path, i = base + ext, 2
            while path.lower() in used:
                path, i = f"{base} {i}{ext}", i + 1
            used.add(path.lower())
            z.writestr(path, n.body if n.kind == "canvas" else _front_matter(n))
        for f in session.exec(select(NoteFile).where(NoteFile.user_id == user.id)):
            if file_path(f).exists():
                z.writestr(f"{ATTACHMENTS}/{f.name}", file_path(f).read_bytes())
    return Response(
        buf.getvalue(),
        media_type="application/zip",
        headers={"Content-Disposition": f'attachment; filename="tudu-notes-{utcnow():%Y-%m-%d}.zip"'},
    )


@vault_api.post("/import")
async def import_vault(request: Request, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Read an Obsidian vault (zipped). Notes keep their folders; files become attachments.

    Nothing already here is replaced: a note with a name in use in the same folder gets a number.
    """
    data = await request.body()
    if len(data) > MAX_VAULT:
        raise HTTPException(413, tr("The zip is too big (300 MB at most)"))
    try:
        z = zipfile.ZipFile(io.BytesIO(data))
    except zipfile.BadZipFile:
        raise HTTPException(422, tr("That isn't a zip file"))
    names = [i for i in z.infolist() if not i.is_dir()]
    # One folder around everything (how zips of a folder usually look) is the vault itself.
    parts = [PurePosixPath(i.filename).parts for i in names]
    root = parts[0][0] if parts and all(len(p) > 1 and p[0] == parts[0][0] for p in parts) else None
    taken = {(n.notebook, n.title.lower()) for n in session.exec(select(Note).where(Note.user_id == user.id, Note.trashed_at == None))}  # noqa: E711
    counts = {"notes": 0, "canvases": 0, "files": 0, "skipped": 0}
    folders: set[str] = set()
    for info in names:
        p = PurePosixPath(info.filename)
        rel = p.parts[1:] if root else p.parts
        if not rel or any(part.startswith(".") for part in rel) or rel[0] in ("__MACOSX",):
            counts["skipped"] += 1  # .obsidian settings, .trash, macOS extras
            continue
        if info.file_size > MAX_FILE:
            counts["skipped"] += 1
            continue
        folder = clean_folder("/".join(rel[:-1]))
        name = rel[-1]
        stem, ext = PurePosixPath(name).stem, PurePosixPath(name).suffix.lower()
        raw = z.read(info)
        if ext in (".md", ".canvas"):
            try:
                text = raw.decode("utf-8-sig")
            except UnicodeDecodeError:
                text = raw.decode("latin-1")
            title, i = stem, 2
            while (folder, title.lower()) in taken:
                title, i = f"{stem} ({i})", i + 1
            taken.add((folder, title.lower()))
            icon, pinned, hidden, text = _own_props(text) if ext == ".md" else ("", False, False, text)
            note = Note(
                user_id=user.id, uid=secrets.token_hex(8), title=title[:300], body=text[:500_000], notebook=folder,
                kind="canvas" if ext == ".canvas" else "", icon=icon, pinned=pinned, hidden=hidden, updated_by=user.id,
            )
            session.add(note)
            session.commit()
            session.refresh(note)
            _revision(session, note, user)
            counts["canvases" if ext == ".canvas" else "notes"] += 1
            if folder:
                folders.add(folder)
        else:
            _store(session, user, name, raw)
            counts["files"] += 1
    have = set(session.exec(select(NoteFolder.path).where(NoteFolder.user_id == user.id)))
    for f in folders - have:
        session.add(NoteFolder(user_id=user.id, path=f))
    session.commit()
    return counts


def _own_props(text: str) -> tuple[str, bool, bool, str]:
    """Take Tudu's own icon/pinned/hidden properties back out of a note's front matter."""
    if not text.startswith("---\n"):
        return "", False, False, text
    end = text.find("\n---", 4)
    if end < 0:
        return "", False, False, text
    head = text[4:end]
    icon = ""
    pinned = False
    hidden = False
    keep = []
    for line in head.split("\n"):
        m = re.match(r"^(icon|pinned|hidden):\s*(.*)$", line)
        if m and m.group(1) == "icon":
            try:
                icon = str(json.loads(m.group(2)))[:32]
            except ValueError:
                icon = m.group(2).strip().strip("'\"")[:32]
        elif m and m.group(1) == "pinned":
            pinned = m.group(2).strip().lower() == "true"
        elif m:
            hidden = m.group(2).strip().lower() == "true"
        else:
            keep.append(line)
    rest = text[end + 4:]
    if rest.startswith("\n"):
        rest = rest[1:]
    if not any(line.strip() for line in keep):
        return icon, pinned, hidden, rest
    return icon, pinned, hidden, "---\n" + "\n".join(keep) + "\n---\n" + rest

