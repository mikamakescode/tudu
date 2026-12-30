from app import event_ai, plants


INVITE = """BEGIN:VCALENDAR
VERSION:2.0
BEGIN:VEVENT
UID:abc@example.com
SUMMARY:Board meeting
DTSTART;TZID=Europe/Copenhagen:20270105T140000
DTEND;TZID=Europe/Copenhagen:20270105T153000
LOCATION:Room 4
ATTENDEE;CN=Bo:mailto:bo@example.com
END:VEVENT
BEGIN:VEVENT
UID:def@example.com
SUMMARY:Holiday
DTSTART;VALUE=DATE:20270110
DTEND;VALUE=DATE:20270113
END:VEVENT
END:VCALENDAR
"""


def test_ics_invitation_is_read_without_ai(client):
    r = client.post("/api/calendar/extract", json={"text": INVITE, "today": "2026-12-19", "timezone": "Europe/Copenhagen"})
    assert r.status_code == 200, r.text
    a, b = r.json()["events"]
    assert a["title"] == "Board meeting" and a["date"] == "2027-01-05" and a["start"] == "14:00" and a["end"] == "15:30"
    assert a["timezone"] == "Europe/Copenhagen" and a["guests"] == ["bo@example.com"] and a["location"] == "Room 4"
    assert b["start"] == "" and b["date"] == "2027-01-10" and b["end_date"] == "2027-01-12"


def test_text_without_ai_server_says_how_to_set_it_up(client, monkeypatch):
    monkeypatch.setattr(plants.settings, "ai_url", "")
    r = client.post("/api/calendar/extract", json={"text": "Lunch with Bo on Friday at noon"})
    assert r.status_code == 502 and "TUDU_AI_URL" in r.json()["detail"]
    assert client.get("/api/calendar/ai").json() == {"configured": False}


def test_ai_answer_is_cleaned(client, monkeypatch):
    monkeypatch.setattr(plants.settings, "ai_url", "http://ai.invalid/v1")
    seen = {}

    async def fake_chat(messages, model=None, translate=True):
        seen["system"] = messages[0]["content"]
        return '```json\n{"events": [{"title": "Lunch with Bo", "date": "2026-12-25", "start": "12:00", "end": "11:00", "guests": ["bo@x.dk", "nope"], "url": "javascript:alert(1)"}, {"title": "No date"}, {"title": "Bad", "date": "2026-02-30"}]}\n```'

    monkeypatch.setattr(event_ai.ai, "chat", fake_chat)
    r = client.post("/api/calendar/extract", json={"text": "Lunch with Bo on Friday at noon", "today": "2026-12-19", "timezone": "Europe/Copenhagen"})
    assert r.status_code == 200, r.text
    [ev] = r.json()["events"]
    assert ev["title"] == "Lunch with Bo" and ev["start"] == "12:00" and ev["end"] == "" and ev["url"] == ""
    assert ev["guests"] == ["bo@x.dk"]
    assert "2026-12-19 (Saturday)" in seen["system"] and "Europe/Copenhagen" in seen["system"]


def test_extract_needs_something_and_a_real_picture(client):
    assert client.post("/api/calendar/extract", json={"text": "  "}).status_code == 422
    assert client.post("/api/calendar/extract", json={"image": "data:text/html;base64,AAAA"}).status_code == 422
