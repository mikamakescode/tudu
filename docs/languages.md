# Languages

TUDU speaks English, Danish, Spanish, Italian and Japanese, on the web and in the Android app.

## Choosing one

**Settings > Language**, or the choice under the login form. It changes TUDU's own words, dates, notifications and emails. What you wrote yourself stays as you wrote it.

The choice counts for the device you make it on. It is also saved with your account, so a new device starts in that language when you log in, and notifications and emails follow it.

## Oops!

Right after switching, a bar on top of every page says **Oops! Back to English**, always in English. It stays until you tap **Keep** next to it. After that the same button is at the top of Settings for as long as TUDU isn't in English.

## For developers

The English text is the key. Write `tr('Add a task')` on the web page, `tr("Add a task")` in the server and the app, and `{name}` for what is filled in: `tr('Moved to {day}', { day })`.

- One list per language for all three: `frontend/src/i18n/da.json`, `es.json`, `it.json` and `ja.json`.
- `cd frontend && npm run i18n` fails when a text has no translation; `-- --list da` prints the ones Danish lacks, `-- --tidy` drops unused ones. A missing one is shown in English.
- When one English word needs two translations, tell them apart after `##`: `tr('Low##light')`. The part after `##` is never shown.
- Date patterns in the Android app are texts too: `dateFormat(N_("MMMM d##date"))`. `N_()` marks a text that is translated later.
- A new language needs its own JSON file and a line in `frontend/src/lib/i18n.ts`, `backend/app/i18n.py` and the app's `I18n.kt`, plus `res/values-<language>/strings.xml` for the widgets' names.

The translations were made by an AI. Corrections are welcome: change the text in the JSON file.
