# Plants

Add a houseplant and TUDU plans its care. Each plant gets two care plans:

- **Best**: the ideal routine (watering, feeding, misting, turning, dusting, repotting...).
- **Good enough**: fewer, less frequent tasks that still keep it healthy.

Pick one and its care becomes repeating tasks in a **Plants** project, so it shows in Today,
Week and the calendar. You can switch plans or change how often each thing happens at any time.

- **Seasons**: watering has a longer gap in winter (November to February by default), and
  feeding only happens in the growing season.
- **Ticking off** a care task writes it in the plant's care log and plans the next one from that day.
- **Watered today** on a plant does the same without opening the task.
- **Soil still wet?** In the task's date menu, move it 1-5 days on. That's noted in the log too.
- **Which plant is this?** With a model that can see pictures, TUDU guesses the species from the photo.

## Connect your own AI

Care advice comes from an AI server you run yourself. Anything that speaks the OpenAI chat API
works: llama.cpp, Ollama, LM Studio, LocalAI, vLLM, Open WebUI. Add to the `.env` file next to
`docker-compose.yml`:

```
TUDU_AI_URL=http://10.0.10.23:8080/v1
TUDU_PLANT_REGION=Denmark
```

Then restart: `docker compose up -d`.

| Setting | What it does |
|---|---|
| `TUDU_AI_URL` | The server's address, ending in `/v1` (Ollama: `http://host:11434/v1`). |
| `TUDU_AI_MODEL` | Which model to use. Leave it out to use the first model the server lists. |
| `TUDU_AI_KEY` | A key, if your server asks for one. |
| `TUDU_AI_VISION_MODEL` | A model that can see pictures, for "Which plant is this?". Defaults to `TUDU_AI_MODEL`. |
| `TUDU_AI_TIMEOUT` | Seconds to wait for an answer (default 300). |
| `TUDU_PLANT_REGION` | Where the plants live, so advice fits the climate. |
| `TUDU_PLANT_WINTER_MONTHS` | Months with less light and water (default `11,12,1,2`). |

Use the server's network address, not `localhost`: TUDU runs inside Docker, where `localhost` is TUDU itself.

Without an AI server, TUDU still makes a simple houseplant plan from the light and pot size.

## For assistants

The MCP endpoint (see [api.md](api.md)) has `list_plants`, `get_plant_care` and `log_plant_care`,
so you can tell your assistant "I watered the monstera".
