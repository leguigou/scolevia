"""Adapt PRONOTE sessions to the data displayed by Scolévia."""

import json
import logging
import re
import sys
from datetime import date, timedelta
from threading import RLock
from types import SimpleNamespace
from urllib.parse import urlsplit, urlunsplit

import pronotepy
import requests
from pronotepy import pronoteAPI
from pronotepy.dataClasses import Period
from pronotepy.exceptions import ChildNotFound, DataError, ExpiredObject, MFAError, PronoteAPIError, QRCodeDecryptError


_DEMO_ORIGIN = "https://demo.index-education.net/pronote/"
_SPACES = {"parent": "parent", "student": "eleve"}
_lock = RLock()
_sessions = []
_client = None

# Never let messages from the upstream protocol reach app logs.
logging.getLogger("pronotepy").setLevel(logging.CRITICAL + 1)


class ConnectorError(Exception):
    pass


class _HttpsSession(requests.Session):
    def __init__(self):
        super().__init__()
        _sessions.append(self)

    def request(self, method, url, **kwargs):
        if urlsplit(url).scheme != "https":
            raise ConnectorError("url")
        # A redirect may hand off to an ENT. Let the user sign in there in
        # their browser and generate a configuration QR code.
        kwargs.update(timeout=(8, 15), allow_redirects=False)
        response = super().request(method, url, **kwargs)
        if response.is_redirect:
            response.close()
            raise ConnectorError("redirect")
        response.raise_for_status()
        return response


# PronotePy 2 uses this namespace only to create its transport sessions.
pronoteAPI.requests = SimpleNamespace(Session=_HttpsSession)


class _ExplicitSession:
    def _login(self):
        if not super()._login():
            raise ConnectorError("credentials" if self.login_mode == "normal" else "expired")
        return True

    def refresh(self):
        # PronotePy calls this inside its retry handler. Resource IDs belong
        # to the current session, so return the original failure to the app.
        original_error = sys.exception()
        if isinstance(original_error, PronoteAPIError):
            raise original_error
        raise ConnectorError("expired")


class _ParentClient(_ExplicitSession, pronotepy.ParentClient):
    pass


class _StudentClient(_ExplicitSession, pronotepy.Client):
    pass


def _url(raw, role, qr=False):
    raw = raw.strip()
    if re.search(r"[\s\\]", raw):
        raise ConnectorError("url")
    try:
        parts = urlsplit(raw)
        port = parts.port
    except ValueError:
        raise ConnectorError("url") from None
    if parts.scheme != "https" or not parts.hostname or parts.username is not None or port == 0:
        raise ConnectorError("url")

    page = parts.path.rsplit("/", 1)[-1].lower()
    space = _SPACES[role]
    if page in {"parent.html", "mobile.parent.html", "eleve.html", "mobile.eleve.html"}:
        if page.removeprefix("mobile.") != f"{space}.html":
            raise ConnectorError("wrong_role")
        path = parts.path if qr else parts.path.rsplit("/", 1)[0] + f"/{space}.html"
    elif not qr and (not parts.path.strip("/") or page == "pronote" or parts.path.rstrip("/").endswith("/pronote") or page == "index.html"):
        if page == "index.html":
            directory = parts.path.rsplit("/", 1)[0]
        else:
            directory = parts.path.rstrip("/") or "/pronote"
        path = f"{directory}/{space}.html"
    else:
        raise ConnectorError("qr" if qr else "url")
    return urlunsplit(("https", parts.netloc, path, "", ""))


def _qr(text, role):
    try:
        data = json.loads(text)
        if not all(isinstance(data[key], str) for key in ("url", "login", "jeton")):
            raise ValueError
        if not all(re.fullmatch(r"(?:[a-fA-F0-9]{32})+", data[key]) for key in ("login", "jeton")):
            raise ValueError
    except (ValueError, KeyError, TypeError):
        raise ConnectorError("qr") from None
    data["url"] = _url(data["url"], role, qr=True)
    return data


def _select(child_id):
    if _client is None:
        raise ConnectorError("expired")
    if isinstance(_client, pronotepy.ParentClient):
        child = next((child for child in _client.children if child.id == child_id), None)
        if child is None:
            raise ConnectorError("child")
        _client.set_child(child)
    elif child_id != _client.info.id:
        raise ConnectorError("child")


def _profiles():
    members = _client.children if isinstance(_client, pronotepy.ParentClient) else [_client.info]
    return [
        {"id": member.id, "name": member.name, "group": member.class_name, "school": member.establishment}
        for member in members
    ]


def _notes(child_id, period_id):
    _select(child_id)
    periods = _client.periods
    period = next((item for item in periods if item.id == period_id), None)
    if period is None and periods:
        try:
            period = _client.current_period
        except (KeyError, IndexError):
            today = date.today()
            period = next((item for item in periods if item.start.date() <= today <= item.end.date()), periods[0])

    grades = sorted(period.grades, key=lambda grade: grade.date, reverse=True) if period else []
    return {
        "period_id": period.id if period else None,
        "periods": [{"id": item.id, "name": item.name} for item in periods],
        "items": [
            {
                "date": grade.date.isoformat(),
                "subject": grade.subject.name,
                "title": grade.comment or "",
                "value": grade.grade,
                "out_of": grade.out_of,
            }
            for grade in grades
        ],
    }


def _week(child_id, section):
    _select(child_id)
    today = date.today()
    end = today + timedelta(days=6)
    if section == "homework":
        return [
            {"date": item.date.isoformat(), "subject": item.subject.name, "detail": item.description, "done": item.done}
            for item in sorted(_client.homework(today, end), key=lambda item: item.date)
        ]
    return [
        {
            "date": item.start.date().isoformat(),
            "subject": item.subject.name if item.subject else (item.status or "Cours"),
            "detail": ", ".join(item.classrooms or []),
            "time": f"{item.start:%H:%M} – {item.end:%H:%M}",
            "canceled": item.canceled,
        }
        for item in sorted(_client.lessons(today, end), key=lambda item: item.start)
    ]


def _dispatch(action, args):
    global _client
    if action == "disconnect":
        _client = None
        return {}
    if action in ("demo", "direct", "qr"):
        _client = None
        Period.instances.clear()
        role = args["role"]
        login_type = _ParentClient if role == "parent" else _StudentClient
        if action == "demo":
            client = login_type(f"{_DEMO_ORIGIN}{_SPACES[role]}.html", "demonstration", "pronotevs")
        elif action == "direct":
            client = login_type(
                _url(args["url"], role), args["username"], args["password"],
                account_pin=args.get("account_pin"), device_name="Scolévia",
            )
        else:
            pin = args["pin"]
            if not re.fullmatch(r"[0-9]{4}", pin):
                raise ConnectorError("pin")
            client = login_type.qrcode_login(
                _qr(args["qr"], role), pin, args["device_id"],
                account_pin=args.get("account_pin"), device_name="Scolévia",
            )
        if not client.logged_in:
            raise ConnectorError("credentials")
        # The account PIN is only needed during authentication.
        client.account_pin = None
        _client = client
        return {"profiles": _profiles()}
    if action == "grades":
        return _notes(args["child_id"], args.get("period_id"))
    if action in ("homework", "schedule"):
        return {"items": _week(args["child_id"], action)}
    raise ConnectorError("unavailable")


def run(action, payload):
    """Public bridge. Calls are serialized because the parent client has a mutable child."""
    global _client
    with _lock:
        error = "unavailable"
        try:
            return json.dumps(_dispatch(action, json.loads(payload)), ensure_ascii=False)
        except ConnectorError as exc:
            error = str(exc)
        except QRCodeDecryptError:
            error = "pin"
        except MFAError:
            error = "mfa"
        except ChildNotFound:
            error = "child"
        except ExpiredObject:
            error = "expired"
        except (requests.Timeout, requests.ConnectionError):
            error = "network"
        except requests.HTTPError as exc:
            if exc.response is not None and exc.response.status_code == 429:
                error = "rate"
        except PronoteAPIError as exc:
            if exc.pronote_error_code == 25:
                error = "rate"
            elif exc.pronote_error_code == 10:
                error = "expired"
        except (DataError, KeyError, ValueError, IndexError):
            pass
        finally:
            if error == "expired":
                _client = None
            active = _client.communication.session if _client is not None else None
            for session in _sessions:
                if session is not active:
                    session.close()
            _sessions[:] = [active] if active is not None else []
            Period.instances.intersection_update(_client.periods if active is not None else ())
        return json.dumps({"error": error})
