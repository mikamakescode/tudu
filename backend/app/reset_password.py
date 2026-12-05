"""Set a new password for an account from the server, for when nobody can log in.

    docker compose exec tudu python -m app.reset_password admin

It asks for the new password, and lists the accounts if the name isn't found.
"""

import getpass
import sys

from sqlmodel import Session, select

from . import db
from .auth import clean_username, hash_password
from .models import AuthToken, User


def main() -> int:
    if len(sys.argv) != 2:
        print("Usage: python -m app.reset_password <user name>")
        return 2
    db.init_engine()
    with Session(db.engine) as session:
        user = session.exec(select(User).where(User.username == clean_username(sys.argv[1]))).first()
        if user is None:
            names = ", ".join(u.username for u in session.exec(select(User))) or "(none)"
            print(f"No account called {sys.argv[1]!r}. Accounts: {names}")
            return 1
        password = getpass.getpass(f"New password for {user.username}: ")
        if len(password) < 6:
            print("Use at least 6 characters.")
            return 1
        if getpass.getpass("Type it again: ") != password:
            print("The two didn't match. Nothing changed.")
            return 1
        user.password_hash = hash_password(password)
        session.add(user)
        for token in session.exec(select(AuthToken).where(AuthToken.user_id == user.id)):
            session.delete(token)
        session.commit()
        print(f"Done. {user.username} can log in with the new password.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
