from datetime import date

from fastapi import APIRouter, Depends, HTTPException, Query, Response, status
from sqlalchemy import func
from sqlmodel import Session, col, select

from .auth import check_password, new_token, require_auth
from .db import get_session
from .models import (
    AuthToken,
    LoginRequest,
    LoginResponse,
    Project,
    ProjectCreate,
    ProjectRead,
    ProjectUpdate,
    Task,
    TaskCreate,
    TaskRead,
    TaskUpdate,
    utcnow,
)

public = APIRouter(prefix="/api")
api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


# ---------- Auth ----------

@public.post("/login", response_model=LoginResponse)
def login(body: LoginRequest, session: Session = Depends(get_session)):
    if not check_password(body.password):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Wrong password")
    return LoginResponse(token=new_token(session))


@public.get("/health")
def health():
    return {"ok": True}


@api.post("/logout", status_code=204)
def logout(token: AuthToken = Depends(require_auth), session: Session = Depends(get_session)):
    row = session.get(AuthToken, token.token)
    if row:
        session.delete(row)
        session.commit()
    return Response(status_code=204)


# ---------- Projects ----------

def _project_read(session: Session, project: Project) -> ProjectRead:
    total, done = session.exec(
        select(func.count(Task.id), func.coalesce(func.sum(Task.done), 0)).where(
            Task.project_id == project.id
        )
    ).one()
    return ProjectRead(**project.model_dump(), task_count=total, done_count=int(done))


@api.get("/projects", response_model=list[ProjectRead])
def list_projects(include_archived: bool = False, session: Session = Depends(get_session)):
    q = select(Project).order_by(col(Project.created_at))
    if not include_archived:
        q = q.where(Project.archived == False)  # noqa: E712
    return [_project_read(session, p) for p in session.exec(q)]


@api.post("/projects", response_model=ProjectRead, status_code=201)
def create_project(body: ProjectCreate, session: Session = Depends(get_session)):
    project = Project.model_validate(body)
    session.add(project)
    session.commit()
    session.refresh(project)
    return _project_read(session, project)


def _get_project(session: Session, project_id: int) -> Project:
    project = session.get(Project, project_id)
    if project is None:
        raise HTTPException(404, "Project not found")
    return project


@api.get("/projects/{project_id}", response_model=ProjectRead)
def get_project(project_id: int, session: Session = Depends(get_session)):
    return _project_read(session, _get_project(session, project_id))


@api.patch("/projects/{project_id}", response_model=ProjectRead)
def update_project(project_id: int, body: ProjectUpdate, session: Session = Depends(get_session)):
    project = _get_project(session, project_id)
    project.sqlmodel_update(body.model_dump(exclude_unset=True))
    project.updated_at = utcnow()
    session.add(project)
    session.commit()
    session.refresh(project)
    return _project_read(session, project)


@api.delete("/projects/{project_id}", status_code=204)
def delete_project(project_id: int, session: Session = Depends(get_session)):
    """Deletes the project. Its tasks are kept and move back to the inbox."""
    project = _get_project(session, project_id)
    for task in session.exec(select(Task).where(Task.project_id == project_id)):
        task.project_id = None
        task.updated_at = utcnow()
        session.add(task)
    session.delete(project)
    session.commit()
    return Response(status_code=204)


# ---------- Tasks ----------

@api.get("/tasks", response_model=list[TaskRead])
def list_tasks(
    session: Session = Depends(get_session),
    inbox: bool = Query(False, description="Only tasks with no date and no project"),
    project_id: int | None = None,
    start: date | None = Query(None, description="Due on or after this date"),
    end: date | None = Query(None, description="Due on or before this date"),
    done: bool | None = None,
):
    q = select(Task)
    if inbox:
        q = q.where(Task.due_date == None, Task.project_id == None)  # noqa: E711
    if project_id is not None:
        q = q.where(Task.project_id == project_id)
    if start is not None:
        q = q.where(Task.due_date >= start)
    if end is not None:
        q = q.where(Task.due_date <= end)
    if done is not None:
        q = q.where(Task.done == done)
    q = q.order_by(col(Task.done), col(Task.sort_order), col(Task.priority).desc(), col(Task.id))
    return session.exec(q).all()


@api.post("/tasks", response_model=TaskRead, status_code=201)
def create_task(body: TaskCreate, session: Session = Depends(get_session)):
    if body.project_id is not None:
        _get_project(session, body.project_id)
    task = Task.model_validate(body)
    session.add(task)
    session.commit()
    session.refresh(task)
    return task


def _get_task(session: Session, task_id: int) -> Task:
    task = session.get(Task, task_id)
    if task is None:
        raise HTTPException(404, "Task not found")
    return task


@api.get("/tasks/{task_id}", response_model=TaskRead)
def get_task(task_id: int, session: Session = Depends(get_session)):
    return _get_task(session, task_id)


@api.patch("/tasks/{task_id}", response_model=TaskRead)
def update_task(task_id: int, body: TaskUpdate, session: Session = Depends(get_session)):
    task = _get_task(session, task_id)
    changes = body.model_dump(exclude_unset=True)
    if changes.get("project_id") is not None:
        _get_project(session, changes["project_id"])
    if "done" in changes and changes["done"] != task.done:
        task.done_at = utcnow() if changes["done"] else None
    task.sqlmodel_update(changes)
    task.updated_at = utcnow()
    session.add(task)
    session.commit()
    session.refresh(task)
    return task


@api.delete("/tasks/{task_id}", status_code=204)
def delete_task(task_id: int, session: Session = Depends(get_session)):
    session.delete(_get_task(session, task_id))
    session.commit()
    return Response(status_code=204)
