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

## Your home

On the web, **Plants › Your home** describes your home: pets, and each room with its window
directions (N, NE, E ... NW), how bright it is and any notes ("radiator under the window").
TUDU uses it in three ways:

- **Care rounds.** Plants in the same room that need water within a day of each other share one
  task, "Water the living room plants". Feeding, repotting, dusting and the like are grouped for the
  whole home. Ticking a round logs every plant in it. Is one plant still wet? Use *Skip one* in the
  round's menu to move only that plant 2 days on. Turn rounds off in Your home if you prefer one task per plant.
- **Fits here?** Each plant's advice says how well it suits its room and the plants already there
  (light, humidity, pests, pets), with a better spot and set-up tips when needed.
- **Ideas for your home.** Ask for plant suggestions for the whole home or one room, optionally with
  a wish ("something trailing"). If you have pets, only plants that are safe for them are suggested,
  with how to set each one up (ceiling hooks, pebbles on the soil against digging, heavy pots against
  claws). *+ Add this plant* fills in the form.

## Plants that are poisonous to cats

TUDU flags plants that are poisonous to cats (lilies, pothos, monstera, snake plant, ficus, ZZ, aloe,
jade, ivy and many more, from the ASPCA list) with a red warning: while you type a new plant's name,
on the plant list and on the plant's page. Lilies are marked as deadly. The check uses a built-in list
as well as the AI's advice, so it works without an AI server too, and a plant on the list is never
suggested, whatever the AI says.

The Android app shows rounds, fit notes and ideas; set up rooms on the web.

## Real sources, every time

Before your AI writes any advice, TUDU looks the plant up in real sources:

- **iNaturalist** checks the species exists and gives a real photo of it (an open-licensed one where there is
  one), with the photographer's credit. A plant without a photo of your own gets this photo; take your own
  any time to replace it.
- **Wikipedia** gives a short description.
- **The ASPCA's list of plants that are toxic and non-toxic to cats** decides cat safety, with a link to the
  plant's ASPCA page. It is downloaded once a month and kept in the data folder.
- **A web search** (SearXNG, which `docker-compose.yml` runs next to TUDU) finds care guides; the top pages
  are read and handed to the AI.

The AI is told to base the advice only on these and to cite them like [1]. The sources are listed on the
plant's page. Plant ideas are checked the same way: an idea the AI made up (not on iNaturalist) is dropped,
and in a home with a cat only plants the ASPCA lists as non-toxic to cats are suggested, each with its photo
and sources.

## Connect your own AI

Care advice, and reading appointments from text and pictures in the Calendar, come from an AI server you run yourself. Anything that speaks the OpenAI chat API
works: llama.cpp, Ollama, LM Studio, LocalAI, vLLM, Open WebUI. Add to the `.env` file next to
`docker-compose.yml`:

```
TUDU_AI_URL=https://fastai.tdgs.org/v1
TUDU_AI_MODEL=currentmodel
TUDU_PLANT_REGION=Denmark
```

Then restart: `docker compose up -d`.

| Setting | What it does |
|---|---|
| `TUDU_AI_URL` | The server's address, ending in `/v1` (Ollama: `http://host:11434/v1`). |
| `TUDU_AI_MODEL` | Which model (or model alias, such as `currentmodel`) to use. Leave it out to use the first model the server lists. |
| `TUDU_AI_KEY` | A key, if your server asks for one. |
| `TUDU_AI_VISION_MODEL` | A model that can see pictures, for "Which plant is this?". Defaults to `TUDU_AI_MODEL`. |
| `TUDU_AI_TIMEOUT` | Seconds to wait for an answer (default 300). |
| `TUDU_PLANT_REGION` | Where the plants live, so advice fits the climate. |
| `TUDU_PLANT_WINTER_MONTHS` | Months with less light and water (default `11,12,1,2`). |
| `TUDU_SEARCH_URL` | The SearXNG web search (default: the one in `docker-compose.yml`). Leave empty to skip web search. |

Use the server's network address, not `localhost`: TUDU runs inside Docker, where `localhost` is TUDU itself.

Without an AI server, TUDU still makes a simple houseplant plan from the light and pot size.

## For assistants

The MCP endpoint (see [api.md](api.md)) has `list_plants`, `get_plant_care` and `log_plant_care`,
so you can tell your assistant "I watered the monstera".
