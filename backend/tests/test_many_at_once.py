"""Several pages loading at once: every request gets its answer."""

import asyncio

import httpx


def test_many_calendar_requests_at_once(client, monkeypatch):
    """Each holds a database connection while it needs another one, more of them than the pool keeps."""
    from app import dav, db

    monkeypatch.setattr(db.engine.pool, "_timeout", 2)  # with a limit, fail soon rather than after 30 s
    count = 30
    here = []
    everyone = asyncio.Event()
    usual = dav.LocalTransport.handle_async_request

    async def together(self, request):
        # Wait until all requests hold their first connection.
        here.append(1)
        if len(here) >= count:
            everyone.set()
        try:
            await asyncio.wait_for(everyone.wait(), 5)
        except TimeoutError:
            pass
        return await usual(self, request)

    monkeypatch.setattr(dav.LocalTransport, "handle_async_request", together)

    async def load():
        transport = httpx.ASGITransport(app=client.app, raise_app_exceptions=False)
        async with httpx.AsyncClient(transport=transport, base_url="http://test", headers=dict(client.headers), timeout=60) as c:
            return await asyncio.gather(
                *(c.get("/api/calendar/events", params={"start": "2026-12-01", "end": "2027-01-10"}) for _ in range(count))
            )

    assert [r.status_code for r in asyncio.run(load())] == [200] * count
