# The guest site

Invitations, wish lists and the appointments you invite people to by email are pages that people open with a
link, without an account. If your
Tudu is only reachable at home, they can't get to it. The guest site solves that: a small
separate server on the internet that shows only what you have shared.

- **Your Tudu stays private.** It connects *out* to the guest site; nothing connects in, and no
  port has to be opened at home. The guest site can only ask for the shared pages.
- **Answers come straight back.** When a guest answers, the guest site passes it to Tudu over
  that connection, usually within a second.
- **When Tudu is off**, guests still see the last copy of the page, but are asked to come back
  later if they want to answer.
- **Switching a link off** removes the page, and its copy, from the guest site.

## Set it up

You need a server that the internet can reach (a VPS) with Docker, and a web address that points
at it, such as `guests.example.org`.

1. Make a secret, on any machine, and keep it for steps 2 and 4:

   ```
   openssl rand -hex 32
   ```

2. On the VPS (fill in the secret and your address):

   ```
   git clone https://github.com/mikamakescode/tudu.git
   cd tudu/guest
   echo "TUDU_GUEST_KEY=the-secret" > .env
   echo "TUDU_GUEST_DOMAIN=guests.example.org" >> .env
   ```

3. Start it. **If nothing else on the VPS uses ports 80 and 443**, this also starts Caddy, which
   takes care of https:

   ```
   docker compose --profile caddy up -d --build
   ```

   **If you already have Traefik, nginx or Caddy there**, start it without:

   ```
   docker compose up -d --build
   ```

   and point your web server at `http://127.0.0.1:8640` (change the port with `TUDU_GUEST_PORT`).

4. At home, add these two lines to the `.env` next to Tudu's `docker-compose.yml`:

   ```
   TUDU_GUEST_URL=https://guests.example.org
   TUDU_GUEST_KEY=the-secret
   ```

   and restart Tudu:

   ```
   docker compose up -d
   ```

5. Open `https://guests.example.org/health`. It should say `"tudu_connected":true`.

To update it later, on the VPS: `cd tudu/guest && git pull && docker compose up -d --build`
(with `--profile caddy` if you used it).

## Without a guest site

If people can already reach your Tudu from outside, you don't need one: the links then lead to
`/open/...` on Tudu itself. Set `TUDU_GUEST_URL` (without a key) if that address isn't the one
you use yourself.

## For developers

Pages register with `@open_page` in `backend/app/public_links.py`; visitors' routes go in
`OPEN_ROUTERS` in `backend/app/open_routes.py`, and the pages themselves in `frontend/src/open`.
Tudu asks `POST /bridge/next` for visitors' requests, answers on `/bridge/answer/{id}`, and sends
copies to `/bridge/pages` (`backend/app/guest_bridge.py`, `guest/guest_site.py`).
