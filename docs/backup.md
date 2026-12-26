# Backups

TUDU makes a backup every night: the database, and all pictures and files, in one zip. It opens
each one to check that it works. It keeps the newest of each day for 7 days, and the newest of
each week for 4 weeks. If the server was off at night, the backup is made when it starts again.

Admins see them in **Settings → Backups** in the web app, and can make one or download one there.
If a backup fails, it says so there, and admins with browser notifications on get a message.

Your calendars are in it, unless you keep them in Nextcloud. Not in the backup: the `.env` file (your
passwords and addresses for TUDU itself), so keep a copy of that too. A backup holds everyone's
private things and their logins. Keep it somewhere only you can open.

All commands below are run in TUDU's folder on the server, for example `cd /opt/tudu`.

## Keep them on another disk

The backups are in the `backups` folder next to `docker-compose.yml`. That helps when something is
deleted or an update goes wrong, but not when the disk breaks. To put them on another disk or a
network drive, add its folder to `.env`:

```
TUDU_BACKUP_PATH=/mnt/nas/tudu-backups
```

and run `docker compose up -d`. Earlier backups stay in the old folder; move them if you like.

## Try a backup without changing anything

```
docker compose run --rm --no-deps tudu python -m app.restore --test
```

It opens the newest backup and says how much is in it. TUDU can keep running.

## Put a backup back

1. See which there are:

   ```
   docker compose run --rm --no-deps tudu python -m app.restore
   ```

2. Stop TUDU:

   ```
   docker compose stop tudu
   ```

3. Put one back, with its name from the list:

   ```
   docker compose run --rm --no-deps tudu python -m app.restore tudu-20261223-020000.zip
   ```

4. Start TUDU again:

   ```
   docker compose up -d
   ```

Everything is then as it was when that backup was made; anything newer is gone from TUDU. What was
there before isn't deleted: it is in a `before-restore-...` folder inside `data`. Delete that
folder once you're happy.

On a new server: install TUDU, put the zip in its `backups` folder, and follow the same steps.
