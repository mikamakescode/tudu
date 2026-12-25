# Kitchen

The **Kitchen** tab (web and Android, the cooking pot) shows what's for dinner and one shopping list.
Both live in [PantryNanny](https://github.com/icewall905/pantrynanny), a separate app for the pantry,
recipes and meal plan. Tudu shows them and passes changes on; it keeps no copy on the server.

## Connect it

On the web, open **Settings → PantryNanny** and fill in its address and your user name and password
there. The password is used once, to get a key for Tudu, and isn't saved. The key shows in
PantryNanny as the device "Tudu", where it can be taken back; *Disconnect* does that too.

The Tudu server has to be able to reach the address. One PantryNanny can serve several people: tick
who else sees the dinners and uses the list. They need no login in PantryNanny.

## What it does

- **Today** shows tonight's dinner: how long it takes and what isn't in the house. *Add* puts those
  things on the shopping list. The recipe opens in PantryNanny, and so does the meal plan.
- **The shopping list** takes lines like `2 l milk`, `3 onions` or a pasted list. Something that is
  on the list already isn't added twice.
- **From elsewhere in Tudu:** *To get and bring* in Gather (what nobody brings), *Materials* in a
  project (what isn't ticked) and SHTF (what's short, or needs swapping) have a 🛒 button. The list
  says what each thing is for. Ticking it there doesn't tick it in the party or the project.
- **What's missing this week** adds up the meals of the next seven days. Meals whose things are on
  the list already are left out, so nothing is bought twice.

On Android, the list and the dinners are kept on the phone, and things can be ticked without a
connection. Adding and changing need the server.

## API

`GET /api/kitchen` returns the meals (a week back, two weeks ahead) and the list, and so does every
change below. `problem` says why both are empty when PantryNanny can't be reached.

`POST /api/kitchen/items` with `{"items": [{"text": "2 l milk", "amount": ""}], "source": "Party"}`,
`PATCH /api/kitchen/items/{id}` (`checked` or `text`), `DELETE /api/kitchen/items/{id}`,
`POST /api/kitchen/items/clear-checked`, `POST /api/kitchen/missing` with `start` and `days`, or
`start` and `meal_id`.

`GET/POST/DELETE /api/kitchen/connection`, `PUT /api/kitchen/connection/people` with `user_ids`.
