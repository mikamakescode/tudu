"""Emails to the guests of an appointment: invitations, changes and cancellations (iMIP, RFC 6047).

Only for calendars that live in TUDU; Nextcloud sends its own. Each email carries the appointment
in the form that Gmail, Outlook and Apple Mail show with buttons to answer. Those answers go to the
person who invited, by email. With a guest site, the email also has a link to a page to answer on,
and what guests say there shows on the appointment (event_guests.py).
"""

import logging
import smtplib
import ssl
from collections.abc import Callable
from datetime import date, datetime, timedelta, timezone
from email.message import EmailMessage
from email.utils import formataddr, formatdate, make_msgid

import icalendar
from sqlmodel import Session

from . import db, push
from .calendar import _address, _as_list, _master
from .config import settings
from .i18n import long_date, tr, use
from .models import User

log = logging.getLogger("tudu")

# What went wrong the last time, for each person; gone when it works again.
last_error: dict[int, str] = {}

# Changes to these are worth an email; a new reminder or colour isn't.
_TOLD = ("DTSTART", "DTEND", "DURATION", "RRULE", "RDATE", "EXDATE", "SUMMARY", "LOCATION", "DESCRIPTION", "STATUS", "URL", "RECURRENCE-ID")


class MailError(Exception):
    pass


def _line(text: str) -> str:
    return " ".join(str(text).split())


def _send(messages: list[EmailMessage]) -> None:
    if not settings.smtp_host:
        raise MailError(tr("This TUDU can't send email yet: no email account is set up on the server."))
    try:
        if settings.smtp_security == "ssl":
            server = smtplib.SMTP_SSL(settings.smtp_host, settings.smtp_port, timeout=30, context=ssl.create_default_context())
        else:
            server = smtplib.SMTP(settings.smtp_host, settings.smtp_port, timeout=30)
        with server:
            if settings.smtp_security == "starttls":
                server.starttls(context=ssl.create_default_context())
            if settings.smtp_user:
                server.login(settings.smtp_user, settings.smtp_password)
            failed = []
            for m in messages:
                try:
                    server.send_message(m)
                except smtplib.SMTPRecipientsRefused:
                    failed.append(str(m["To"]))
            if failed:
                raise MailError(tr("The mail server refused {failed}.", failed=', '.join(failed)))
    except smtplib.SMTPAuthenticationError as e:
        raise MailError(tr("The mail server refused the user name or password.")) from e
    except (smtplib.SMTPException, OSError) as e:
        raise MailError(tr("The email couldn't be sent ({error}: {details}).", error=e.__class__.__name__, details=_line(e)[:200])) from e


def _message(user: User, to: str, subject: str, text: str) -> EmailMessage:
    m = EmailMessage()
    m["From"] = formataddr((f"{user.username} (TUDU)", settings.smtp_from))
    m["To"] = to
    if user.email:
        m["Reply-To"] = user.email
    m["Subject"] = _line(subject)[:300]
    m["Date"] = formatdate(localtime=False)
    m["Message-ID"] = make_msgid(domain=settings.smtp_from.rpartition("@")[2] or "tudu.invalid")
    m.set_content(text)
    return m


def send_test(user: User) -> None:
    _send([_message(user, user.email, tr("TUDU can send email"), tr("It works: TUDU can email invitations to your guests.") + "\n")])


# ---------- What to tell whom ----------


def _read(ics: str) -> icalendar.Calendar | None:
    return icalendar.Calendar.from_ical(ics) if ics else None


def _events(cal: icalendar.Calendar | None) -> list[icalendar.Event]:
    return [c for c in cal.subcomponents if c.name == "VEVENT"] if cal else []


def _guests(cal: icalendar.Calendar | None, me: str) -> list[str]:
    """Everyone invited to it or to one of its repeats, when this person is the one inviting."""
    out: dict[str, None] = {}
    for ev in _events(cal):
        if _address(ev.get("ORGANIZER")) == me:
            out.update((a, None) for a in map(_address, _as_list(ev.get("ATTENDEE"))) if a and a != me)
    return list(out)


def _told(cal: icalendar.Calendar | None) -> list:
    def text(value) -> str:
        return ";".join(v.to_ical().decode() if hasattr(v, "to_ical") else str(v) for v in _as_list(value))

    return sorted([text(ev.get(k)) for k in _TOLD] for ev in _events(cal))


def _over(cal: icalendar.Calendar) -> bool:
    ev = _master(cal)
    if ev is None or ev.get("RRULE") is not None or "DTSTART" not in ev:
        return False
    end = (ev.get("DTEND") or ev["DTSTART"]).dt
    day = end.date() if isinstance(end, datetime) else end
    return day < datetime.now(timezone.utc).date() - timedelta(days=1)


def _when(ev: icalendar.Event) -> str:
    start = ev["DTSTART"].dt
    end = ev["DTEND"].dt if ev.get("DTEND") is not None else start

    def day(d: date) -> str:
        return long_date(d, year=True)

    if not isinstance(start, datetime):
        last = end - timedelta(days=1)
        return day(start) if last <= start else tr("{start} to {end}", start=day(start), end=day(last))
    if start.tzinfo and end.tzinfo:
        end = end.astimezone(start.tzinfo)
    zone = getattr(start.tzinfo, "key", None) or (start.tzname() or "")
    until = f"{end:%H:%M}" if end.date() == start.date() else f"{day(end)} {end:%H:%M}"
    return f"{day(start)}, " + tr("{start} to {end}", start=f"{start:%H:%M}", end=until) + (f" ({zone})" if zone else "")


def _for_mail(cal: icalendar.Calendar, method: str) -> bytes:
    """The appointment as guests get it: without the sender's own reminders and TUDU's notes to itself."""
    out = icalendar.Calendar.from_ical(cal.to_ical())
    out.pop("METHOD", None)
    out.add("method", method)
    for ev in _events(out):
        ev.subcomponents = []
        for key in [k for k in ev if k.upper().startswith("X-TUDU")]:
            del ev[key]
        if method == "CANCEL":
            seq = int(ev.get("SEQUENCE", 0))
            for key in ("STATUS", "SEQUENCE"):
                ev.pop(key, None)
            ev.add("status", "CANCELLED")
            ev.add("sequence", seq + 1)
    return out.to_ical()


def _mail(user: User, to: str, cal: icalendar.Calendar, kind: str, link: str = "") -> EmailMessage:
    ev = _master(cal)
    title = _line(ev.get("SUMMARY", "")) or tr("Appointment")
    subject, lead = {
        "invite": (tr("Invitation: {title}", title=title), tr("{name} invited you to {title}.", name=user.username, title=title)),
        "change": (tr("Changed: {title}", title=title), tr("{name} changed {title}.", name=user.username, title=title)),
        "cancel": (tr("Cancelled: {title}", title=title), tr("{title} is cancelled, or you are no longer invited to it.", title=title)),
    }[kind]
    lines = [lead, "", tr("When: {time}, repeating", time=_when(ev)) if ev.get("RRULE") is not None else tr("When: {time}", time=_when(ev))]
    if ev.get("LOCATION"):
        lines.append(tr("Where: {place}", place=_line(ev["LOCATION"])))
    if ev.get("DESCRIPTION") and kind != "cancel":
        lines += ["", str(ev["DESCRIPTION"]).strip()]
    if kind != "cancel":
        lines += [
            "", tr("Are you coming? Answer here, you don't need an account:"), link, "",
            tr("(The buttons your mail app may show send {name} an email instead.)", name=user.username),
        ] if link else ["", tr("Answer with the buttons your mail app shows, or reply to this email.")]
    m = _message(user, to, subject, "\n".join(lines) + "\n")
    method = "CANCEL" if kind == "cancel" else "REQUEST"
    ics = _for_mail(cal, method)
    m.add_alternative(ics.decode(), subtype="calendar", params={"method": method})
    m.add_attachment(ics, maintype="application", subtype="ics", filename="invite.ics")
    return m


def emails(user: User, changes: list[tuple[str, str]], link: Callable[[str, str], str] = lambda uid, guest: "") -> list[EmailMessage]:
    """The emails that go with changes (each an appointment before and after; "" is none).
    link gives the address where a guest can answer."""
    # A move to another calendar is an appointment made there and one deleted here.
    by_uid: dict[str, list] = {}
    for before, after in changes:
        old, new = _read(before), _read(after)
        ev = _master(new or old)
        both = by_uid.setdefault(str(ev.get("UID", "")), [None, None])
        both[0], both[1] = both[0] or old, new or both[1]
    out = []
    for uid, (old, new) in by_uid.items():
        if not user.email or _over(new or old):
            continue
        had, has = _guests(old, user.email), _guests(new, user.email)
        changed = old is not None and _told(old) != _told(new)
        for guest in has:
            if guest not in had:
                out.append(_mail(user, guest, new, "invite", link(uid, guest)))
            elif changed:
                out.append(_mail(user, guest, new, "change", link(uid, guest)))
        out += [_mail(user, guest, old, "cancel") for guest in had if guest not in has]
    return out


def tell_guests(user_id: int, changes: list[tuple[str, str]]) -> None:
    """Send the emails for these changes. Runs after the answer to the app, so it reports problems by itself."""
    if not settings.smtp_host:
        return
    from .event_guests import guest_link

    with Session(db.engine) as session:
        user = session.get(User, user_id)

        def link(uid: str, guest: str) -> str:
            # Without an address that is known here, the email couldn't say where the page is.
            return guest_link(session, user_id, uid, guest) if settings.guest_url else ""

        try:
            with use(user.language if user else None):
                messages = emails(user, changes, link)
            session.commit()
            if not messages:
                return
            _send(messages)
            last_error.pop(user_id, None)
        except Exception as e:
            log.warning("Invitation emails: %s", e, exc_info=not isinstance(e, MailError))
            with use(user.language if user else None):
                last_error[user_id] = str(e) if isinstance(e, MailError) else tr("The invitation email couldn't be made.")
            push.send_to(session, user_id, lambda: {
                "title": tr("Your guests didn't get an email"), "body": last_error[user_id], "tag": "invite-mail", "url": "#/settings",
            })
