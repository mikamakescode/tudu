# SHTF (crisis preparedness)

The **SHTF** tab (called Prepared before v1.9) (web and Android) turns the Danish authorities' home preparedness
checklist into a list you tick off. The authorities recommend that every household can manage
on its own for three days.

The content comes from the pamphlet *Forberedt på kriser – For dig og fællesskabet*
(Styrelsen for Samfundssikkerhed, 2026, ISBN 978-87-85665-01-0), translated into English, with
the pamphlet page for each line. Nothing is added to it. More at [kriseinformation.dk](https://www.kriseinformation.dk).
The text lives in `backend/app/prepare.py`.

- **Your household**: the number of people scales the amounts (water 9 L per person, 250 kr cash
  per person, the Fødevarestyrelsen food list). Pets switch on the Pets section.
- **You have**: enter how much you have; enough for the household ticks the line off.
- **Best before**: set a date and a task to swap it shows up in Today, 7–60 days before
  (your choice). Change the date and the task moves.
- **Check it**: an optional repeating task, every 1–12 months (charge the power bank, look over the first aid kit).
- **Doesn't apply to us** hides a line; **Add your own** adds your own lines.
- **Your numbers and plan**, the important numbers (112, 114, out-of-hours doctors) and the
  *What to do if…* guide (sirens, air raid alarm, power cut, toilet, payment) are kept on the
  phone too, so the Android app shows them without internet.

The reminders sit in a hidden "SHTF" project, so they don't show under Projects.
