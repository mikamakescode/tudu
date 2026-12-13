import asyncio, json, os, sys
sys.path.insert(0, "backend")
os.environ["TUDU_DATA_DIR"] = "/tmp/probe"
from app import plant_sources as s

async def main():
    e = await s.aspca_entries()
    print("ASPCA entries:", len(e or []), "toxic:", sum(1 for x in e or [] if x["toxic"]))
    for x in (e or [])[:3] + [x for x in e or [] if not x["toxic"]][:3]:
        print("  ", x)
    for q in ["Monstera deliciosa", "Chlorophytum comosum", "Dracaena trifasciata", "Calathea orbifolia", "Pilea peperomioides", "Ficus lyrata", "Chamaedorea elegans", "Nephrolepis exaltata", "Lilium longiflorum", "Hoya carnosa"]:
        m = s.aspca_match(e or [], q)
        t = await s.inat_taxon(q)
        print(q, "->", m and (m["name"], m["toxic"], m["url"]), "| inat:", t and (t["name"], t["common_name"], t["photo"]))
    f = await s.research("Monty", "Monstera deliciosa")
    print(json.dumps({k: v for k, v in f.items() if k != "sources"}, indent=1))
    for x in f["sources"]:
        print("SRC", x["title"], x["url"], x.get("text", "")[:200])

asyncio.run(main())
