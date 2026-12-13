import asyncio, base64, json, sys
sys.path.insert(0, "backend")
from app import plant_sources as s

async def main():
    for q in ["Monstera deliciosa", "Chlorophytum comosum", "Goeppertia orbifolia", "Chamaedorea elegans", "Nephrolepis exaltata", "Ficus lyrata", "Peperomia obtusifolia"]:
        t = await s.inat_taxon(q)
        b = await s.photo_bytes(t["photo"]["url"])
        print("PHOTO", json.dumps({"q": q, "name": t["name"], "common": t["common_name"], "id": t["id"], "photo": t["photo"]}))
        print("B64", base64.b64encode(b[0]).decode())
asyncio.run(main())
