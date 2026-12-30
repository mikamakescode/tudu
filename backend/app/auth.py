import hashlib
import hmac
import logging
import secrets

from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy import update
from sqlmodel import Session, SQLModel, select

from .config import settings
from .db import get_session
from .i18n import tr
from .models import AuthToken, User, utcnow

log = logging.getLogger("tudu")

bearer = HTTPBearer(auto_error=False)

# scrypt settings (from the Python docs' recommendation), stored with each hash.
_N, _R, _P = 2**14, 8, 1


def hash_password(password: str) -> str:
    salt = secrets.token_bytes(16)
    digest = hashlib.scrypt(password.encode(), salt=salt, n=_N, r=_R, p=_P, maxmem=64 * 1024 * 1024)
    return f"scrypt${_N}${_R}${_P}${salt.hex()}${digest.hex()}"


def verify_password(password: str, stored: str) -> bool:
    try:
        algo, n, r, p, salt, digest = stored.split("$")
        if algo != "scrypt":
            return False
        got = hashlib.scrypt(
            password.encode(), salt=bytes.fromhex(salt), n=int(n), r=int(r), p=int(p), maxmem=64 * 1024 * 1024
        )
    except (ValueError, TypeError):
        return False
    return hmac.compare_digest(got, bytes.fromhex(digest))


def clean_username(name: str) -> str:
    return name.strip().lower()


def owner(session: Session) -> User | None:
    return session.exec(select(User).where(User.is_owner == True).order_by(User.id)).first()  # noqa: E712


def authenticate(session: Session, username: str | None, password: str) -> User | None:
    if username is None or not username.strip():
        user = owner(session)
    else:
        user = session.exec(select(User).where(User.username == clean_username(username))).first()
    if user is None:
        # Spend the same time as a real check, so wrong names can't be told apart.
        verify_password(password, hash_password("x"))
        return None
    return user if verify_password(password, user.password_hash) else None


def new_token(session: Session, user: User) -> str:
    token = secrets.token_urlsafe(32)
    session.add(AuthToken(token=token, user_id=user.id))
    session.commit()
    return token


# API keys start with this, so they are easy to spot (and to tell from login tokens).
API_KEY_PREFIX = "tudu_"


def hash_key(key: str) -> str:
    return hashlib.sha256(key.encode()).hexdigest()


def new_api_key(session: Session, user: User, name: str) -> tuple[str, AuthToken]:
    key = API_KEY_PREFIX + secrets.token_urlsafe(32)
    row = AuthToken(token=hash_key(key), user_id=user.id, kind="api", name=name.strip())
    session.add(row)
    session.commit()
    session.refresh(row)
    return key, row


def find_token(session: Session, credential: str) -> AuthToken | None:
    """The login or API key row for a bearer token, or None."""
    if credential.startswith(API_KEY_PREFIX):
        row = session.get(AuthToken, hash_key(credential))
        kind = "api"
    else:
        row = session.get(AuthToken, credential)
        kind = "login"
    if row is None or row.user_id is None or row.kind != kind:
        return None
    return row


def require_token(
    creds: HTTPAuthorizationCredentials | None = Depends(bearer),
    session: Session = Depends(get_session),
) -> AuthToken:
    if creds is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, tr("Not logged in"))
    row = find_token(session, creds.credentials)
    if row is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, tr("Invalid or expired token"))
    row.last_used_at = utcnow()
    session.add(row)
    session.commit()
    return row


def require_auth(
    token: AuthToken = Depends(require_token),
    session: Session = Depends(get_session),
) -> User:
    user = session.get(User, token.user_id)
    if user is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, tr("This account no longer exists"))
    return user


def require_login(token: AuthToken = Depends(require_token)) -> AuthToken:
    """For account settings: a person who logged in, not an API key."""
    if token.kind != "login":
        raise HTTPException(status.HTTP_403_FORBIDDEN, tr("API keys can't change account settings"))
    return token


def require_admin(user: User = Depends(require_auth), _login: AuthToken = Depends(require_login)) -> User:
    if not user.is_admin:
        raise HTTPException(status.HTTP_403_FORBIDDEN, tr("Only an admin can do that"))
    return user


# Tables whose rows belong to one person.
def _owned_tables():
    from .models import AuthToken, Label, Project, PushSubscription, Task

    return [Project, Label, Task, PushSubscription, AuthToken]


def bootstrap(session: Session) -> None:
    """Make the first account the first time the server starts with accounts.

    Before accounts, TUDU had one password (TUDU_PASSWORD) and no user names. That
    password becomes the first account (the owner, an admin), named by
    TUDU_ADMIN_USERNAME (default "admin"), and everything already saved is given to it.
    Devices that are logged in stay logged in.
    """
    first = owner(session)
    if first is None:
        if session.exec(select(User)).first() is not None:
            return
        if not settings.password:
            log.warning("No accounts yet: set TUDU_PASSWORD to make the first one")
            return
        first = User(
            username=clean_username(settings.admin_username) or "admin",
            password_hash=hash_password(settings.password),
            is_admin=True,
            is_owner=True,
        )
        session.add(first)
        session.commit()
        session.refresh(first)
        log.info("Made the first account, %r, from TUDU_PASSWORD", first.username)
    # Anything saved without an owner (from before accounts) belongs to the first account.
    for model in _owned_tables():
        table: type[SQLModel] = model
        session.exec(update(table).where(table.user_id == None).values(user_id=first.id))  # noqa: E711
    session.commit()
