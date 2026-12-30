"""What a project holds besides its tasks and notes: ideas, materials and pictures.

- /api/project-extras: all of it in one answer (the apps keep a copy).
- /api/projects/{id}/items and /api/project-items/{id}: ideas and materials.
- /api/projects/{id}/images and /api/project-images/{id}: pictures.
"""

from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, Query, Request, Response
from sqlalchemy import delete
from sqlmodel import Session, col, select

from .auth import require_auth
from .config import settings
from .db import get_session
from .i18n import tr
from .models import (
    ProjectExtras,
    ProjectImage,
    ProjectImageRead,
    ProjectImageUpdate,
    ProjectItem,
    ProjectItemCreate,
    ProjectItemRead,
    ProjectItemUpdate,
    User,
)
from .routes import _get_project

extras_api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])

# Only real pictures: anything else (SVG, HTML) could run scripts when opened.
IMAGE_TYPES = ("image/jpeg", "image/png", "image/webp", "image/gif")
MAX_IMAGE = 15 * 1024 * 1024


def image_path(image_id: int) -> Path:
    return settings.data_dir / "project-images" / f"{image_id}.bin"


def forget_extras(session: Session, project_id: int | None = None, user_id: int | None = None) -> list[Path]:
    """Drop a project's (or an account's) ideas, materials and pictures.

    Doesn't commit. Returns the picture files, to delete once the change is saved.
    """
    def mine(model):
        return model.project_id == project_id if project_id is not None else model.user_id == user_id

    paths = [image_path(i) for i in session.exec(select(ProjectImage.id).where(mine(ProjectImage)))]
    session.exec(delete(ProjectImage).where(mine(ProjectImage)))
    session.exec(delete(ProjectItem).where(mine(ProjectItem)))
    return paths


@extras_api.get("/project-extras", response_model=ProjectExtras)
def list_extras(project_id: int | None = None, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Ideas, materials and pictures, oldest first: of one project, or of all of them."""
    items = select(ProjectItem).where(ProjectItem.user_id == user.id).order_by(col(ProjectItem.id))
    images = select(ProjectImage).where(ProjectImage.user_id == user.id).order_by(col(ProjectImage.id))
    if project_id is not None:
        _get_project(session, user, project_id)
        items = items.where(ProjectItem.project_id == project_id)
        images = images.where(ProjectImage.project_id == project_id)
    return ProjectExtras(
        items=[ProjectItemRead(**i.model_dump()) for i in session.exec(items)],
        images=[ProjectImageRead(**i.model_dump()) for i in session.exec(images)],
    )


# ---------- Ideas and materials ----------

def _get_item(session: Session, user: User, item_id: int) -> ProjectItem:
    item = session.get(ProjectItem, item_id)
    if item is None or item.user_id != user.id:
        raise HTTPException(404, tr("Not found"))
    return item


@extras_api.post("/projects/{project_id}/items", response_model=ProjectItemRead, status_code=201)
def add_item(project_id: int, body: ProjectItemCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    _get_project(session, user, project_id)
    item = ProjectItem(**body.model_dump(), project_id=project_id, user_id=user.id)
    session.add(item)
    session.commit()
    session.refresh(item)
    return ProjectItemRead(**item.model_dump())


@extras_api.patch("/project-items/{item_id}", response_model=ProjectItemRead)
def update_item(item_id: int, body: ProjectItemUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    item = _get_item(session, user, item_id)
    item.sqlmodel_update(body.model_dump(exclude_unset=True, exclude_none=True))
    session.add(item)
    session.commit()
    session.refresh(item)
    return ProjectItemRead(**item.model_dump())


@extras_api.delete("/project-items/{item_id}", status_code=204)
def delete_item(item_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    session.delete(_get_item(session, user, item_id))
    session.commit()
    return Response(status_code=204)


# ---------- Pictures ----------

def _get_image(session: Session, user: User, image_id: int) -> ProjectImage:
    image = session.get(ProjectImage, image_id)
    if image is None or image.user_id != user.id:
        raise HTTPException(404, tr("No such picture"))
    return image


@extras_api.post("/projects/{project_id}/images", response_model=ProjectImageRead, status_code=201)
async def add_image(
    project_id: int,
    request: Request,
    caption: str = Query("", max_length=300),
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Add a picture: the picture itself as the body, with its Content-Type."""
    _get_project(session, user, project_id)
    mime = request.headers.get("content-type", "").split(";")[0].strip().lower()
    if mime not in IMAGE_TYPES:
        raise HTTPException(415, tr("Send a JPEG, PNG, WebP or GIF picture"))
    data = await request.body()
    if not data:
        raise HTTPException(422, tr("The picture is empty"))
    if len(data) > MAX_IMAGE:
        raise HTTPException(413, tr("The picture is too big (15 MB at most)"))
    image = ProjectImage(project_id=project_id, user_id=user.id, mime=mime, caption=caption.strip())
    session.add(image)
    session.flush()
    path = image_path(image.id)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    session.commit()
    session.refresh(image)
    return ProjectImageRead(**image.model_dump())


@extras_api.get("/project-images/{image_id}")
def get_image(image_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    image = _get_image(session, user, image_id)
    path = image_path(image.id)
    if not path.exists():
        raise HTTPException(404, tr("No such picture"))
    return Response(
        path.read_bytes(),
        media_type=image.mime,
        headers={"Cache-Control": "private, max-age=86400", "X-Content-Type-Options": "nosniff"},
    )


@extras_api.patch("/project-images/{image_id}", response_model=ProjectImageRead)
def update_image(image_id: int, body: ProjectImageUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    image = _get_image(session, user, image_id)
    image.caption = body.caption.strip()
    session.add(image)
    session.commit()
    session.refresh(image)
    return ProjectImageRead(**image.model_dump())


@extras_api.delete("/project-images/{image_id}", status_code=204)
def delete_image(image_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    image = _get_image(session, user, image_id)
    path = image_path(image.id)
    session.delete(image)
    session.commit()
    path.unlink(missing_ok=True)
    return Response(status_code=204)
