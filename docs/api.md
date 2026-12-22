# Using TUDU from an AI assistant or a script

TUDU has two ways in for other programs:

- **MCP** (Model Context Protocol), for AI assistants. The assistant gets ready-made tools such as "list today's tasks" and "add a task".
- **The JSON API**, for scripts and anything else. It is the same API the web page and the Android app use.

Both need an **API key**. A key works like being logged in as you: it can see and change your tasks, projects, labels and calendar. It can't change your password, make more keys or manage other people. Each person makes their own keys, so an assistant only ever sees that person's things.

## 1. Make a key

1. Open TUDU and go to **Settings**.
2. Find the **API keys** box and press **Make a key**.
3. Give it a name you will recognise, such as "My assistant", and press **Make key**.
4. Press **Copy**. The key starts with `tudu_`. It is only shown this once, so paste it somewhere safe straight away.

To cut an assistant off, press **Delete** next to its key. It stops working at once. Changing your password does not delete keys.

## 2a. Connect an AI assistant (MCP)

The MCP address is shown under the keys in Settings. For the main server it is:

```
https://tudu.tdgs.org/mcp
```

Most assistants ask for:

| Setting | What to fill in |
| --- | --- |
| Type / transport | Streamable HTTP (sometimes just "HTTP") |
| URL | `https://tudu.tdgs.org/mcp` |
| Header | `Authorization` = `Bearer tudu_your_key_here` |

If your assistant only has a box for the address and no place for headers, put the key in the address instead:

```
https://tudu.tdgs.org/mcp?key=tudu_your_key_here
```

That works too, but the key then shows up in web server logs, so prefer the header when you can.

### Example: Claude Code

```
claude mcp add --transport http tudu https://tudu.tdgs.org/mcp --header "Authorization: Bearer tudu_your_key_here"
```

### Example: a JSON config file (Claude Desktop, Cursor, and others that use `mcp-remote`)

```json
{
  "mcpServers": {
    "tudu": {
      "command": "npx",
      "args": ["-y", "mcp-remote", "https://tudu.tdgs.org/mcp", "--header", "Authorization: Bearer tudu_your_key_here"]
    }
  }
}
```

### What the assistant can do

| Tool | What it does |
| --- | --- |
| `list_tasks` | Today (with overdue), Someday (no date or project; its view is still named `inbox`), upcoming days, a date range, one project, recently done, or everything; can search. Like the app, it leaves out projects set to show their tasks only in the project |
| `get_task` | One task with its subtasks |
| `create_task` | Add a task (date, time, project by name, labels, priority, repeat, reminder, subtask) |
| `update_task` | Change any of those, or tick off / reopen |
| `complete_task` | Tick off a task (repeating tasks get their next copy) |
| `delete_task` | Delete a task for good |
| `list_projects`, `create_project` | Projects |
| `get_project` | One project with its date and time, open tasks, ideas, materials, notes and picture captions |
| `add_project_item` | Add an idea or a material to a project |
| `list_labels` | Labels |
| `list_calendar_events`, `create_calendar_event` | Your connected Nextcloud calendar |
| `read_notes`, `write_note` | Your notes (and those shared with you): search or read them, make a note, or add to one |

## 2b. Use the JSON API

Send the key in the `Authorization` header. For example, to list your tasks:

```
curl -H "Authorization: Bearer tudu_your_key_here" https://tudu.tdgs.org/api/tasks
```

and to add one:

```
curl -X POST https://tudu.tdgs.org/api/tasks \
  -H "Authorization: Bearer tudu_your_key_here" \
  -H "Content-Type: application/json" \
  -d '{"title": "Buy milk", "due_date": "2026-12-24"}'
```

Every endpoint is listed, with a "Try it out" button, at **https://tudu.tdgs.org/docs** (press **Authorize** and paste the key first). The machine-readable description is at `/openapi.json`.
