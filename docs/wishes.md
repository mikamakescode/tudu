# Wishes

The **Wishes** tab (web and Android, the present) is for wish lists: a birthday, Christmas, a new
home. You write the list, send its link, and people reserve what they want to give.

- **Add a wish** by hand, or paste a link to a shop: Tudu reads the name, price and picture from
  the shop's page. Some shops (Zalando, for one) don't let it. Then
  Tudu takes the name from the search engines or the link itself, and a picture if the search
  engines have one of that very page. Check the name and fill in the price yourself. A wish can have
  a note and a number ("3 pairs").
- **Paste a picture** instead of saving it first: copy it on any web page or in another app, and
  press Ctrl+V (⌘V) while adding or changing a wish, or press **Paste picture**. Tudu keeps its own
  copy. The button needs https in a browser; Ctrl+V doesn't.
- **Find a picture** searches the web with the name of the wish, and you pick the one that fits.
  Not there? **More pictures** shows others for the same words, or change the words and search
  again. The search stays open to go back to, so a wrong pick is easily swapped with **Find another**.
  It uses the same private search as Plants (SearXNG, part of `docker-compose.yml`; see
  `TUDU_SEARCH_URL` in [plants.md](plants.md)). The search engines see the words you search for
  coming from your server. The small previews are loaded by your own browser or phone.
- **Click a picture** to see it larger, on your own lists, on those shared with you and on the page
  guests open. In the app, pinch to look closer.
- **Find a shop**, under the link, searches for shops that sell the wish. Pick one and its link and
  price replace the ones the wish had; the name and picture are only filled in if they're missing.
  Shops with a price Tudu could read come first. It uses the same private search as pictures.
  - **Where** chooses a country or **Anywhere**. A country means its own addresses (.dk, .de) and
    its part of international shops (`ikea.com/dk`), without second-hand and price comparison
    sites. The next search starts with the place you used last.
  - **My shops** are shops you save, up to 30: press **Save shop** next to a result, or paste any
    link to the shop under **My shops**. Then search one of them, or all at once. Second-hand sites
    can be saved too. Each person has their own.
  - Accounts marked **Child** don't have the shop search: an admin switches that on or off under
    Settings > People.
- **Sharing** folds away: it shows in a few words who can see the list, and opens when you press it.
  It's closed each time you open a list. The next two are inside it.
- **Make a link** and send it. Whoever has it can open the list without an account. **Stop
  sharing** switches the link off; a new link gets another address. If your Tudu can't be reached
  from the internet, set up the [guest site](guest-site.md).
- **Share with people here** lets others with an account on your Tudu see the list. They find it
  under "Shared with you" in their own Wishes tab, and reserve from there. It works alongside the
  link, and a gift reserved in one place is taken in the other too.
- **In order of priority** is a switch on each list. On, the wishes are numbered: hold one and drag
  it to its place, or use the arrows. Whoever sees the list sees the numbers. Off, the list says
  "Not prioritized", and you can still mark single wishes as wished for the most. It's on for lists
  you make in the apps, and off for lists from before there was a switch.
- **I've got it** takes a wish off the list your guests see.
- **Clear all reservations** makes the list ready to use again next year.

## Reservations are a secret

Tudu never tells the person who made the list what is reserved, or whether anything is. No page
behind the login shows it, no answer from the API holds it, and changing or deleting a reserved
wish works just like any other. If a wish disappears from the list, whoever reserved it is told
when they open the link again.

The page a link opens has to show what's taken, so that two people don't buy the same thing. It
first asks whether the list is your own, and shows nothing about reservations until the visitor
says no. That guards against accidents, not against someone who wants to peek.

Guests aren't asked for their name, and nobody is told who reserved something. Their browser
remembers what they reserved, so they can change their mind there. To undo it from another device,
they can choose a secret word while reserving.

With an account it works the same way, without a word: you see what's taken but not by whom, and
the owner of the list sees nothing. Someone who runs the server and digs through its database
could still work out which account reserved what.

If you stop sharing a list with someone, what they reserved stays reserved, as they may have
bought it already.

## API

- `GET/POST /api/wishlists`, `GET/PATCH/DELETE /api/wishlists/{id}`, `POST/DELETE .../link`,
  `POST .../start-over`, `POST .../wishes`, `PUT .../order` with `{"ids": [...]}`; `PATCH/DELETE /api/wishes/{id}` and
  `GET/PUT/DELETE .../picture`. Changes answer with the whole list.
- `POST /api/wish-preview` with `{"url": ...}` reads a shop's page. Its `hint` says what is left to fill in when the shop refused. It won't fetch addresses on a
  private network.
- `POST /api/wish-pictures` with `{"query": ...}` finds pictures on the web, more with `"page": 2`;
  `POST /api/wish-pictures/fetch` with `{"url": ...}` answers with one of them.
- `POST /api/wish-shops` with `{"query": ..., "place": "dk"}` finds shops in a country, `"any"` or
  `"mine"` (all saved shops); `"shop_id"` instead searches one saved shop. `GET` answers with the
  places and saved shops, `POST .../saved` with `{"url": ...}` saves one and
  `DELETE .../saved/{id}` removes it. A child's account gets a 403.
- `PUT /api/wishlists/{id}/people` with `{"user_ids": [...]}` chooses which accounts see a list.
  They use `GET /api/shared-wishlists`, `POST .../{id}/reserve` with `{"wish_id", "count"}`
  (0 takes it back) and `GET .../{id}/pictures/{name}`.
- For guests, without a login: `GET /api/open/{token}`, `GET .../taken`, `POST .../reserve`,
  `POST .../undo`, `GET .../pictures/{name}`.
