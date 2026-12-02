import hmac
import secrets

from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlmodel import Session

from .config import settings
from .db import get_session
from .models import AuthToken, utcnow

bearer = HTTPBearer(auto_error=False)


def check_password(password: str) -> bool:
    if not settings.password:
        return False
    return hmac.compare_digest(password.encode(), settings.password.encode())


def new_token(session: Session) -> str:
    token = secrets.token_urlsafe(32)
    session.add(AuthToken(token=token))
    session.commit()
    return token


def require_auth(
    creds: HTTPAuthorizationCredentials | None = Depends(bearer),
    session: Session = Depends(get_session),
) -> AuthToken:
    if creds is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Not logged in")
    row = session.get(AuthToken, creds.credentials)
    if row is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Invalid or expired token")
    row.last_used_at = utcnow()
    session.add(row)
    session.commit()
    return row
