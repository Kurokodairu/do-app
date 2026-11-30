# Do?

A small, clean to-do app for Android: Slothy-style swiping plus Google Tasks-style deadlines and reminders, with home-screen widgets.

## What it does

- **To do:** small stuff with no date. It stays on the list until you tick it off, with no overdue labels. Swipe right when it's done, or swipe left for **Not today** and it's back tomorrow. Long-press and drag to put things in your own order.
- **Timeline:** bigger things, with or without a deadline. Ones with a deadline are sorted by date and have a bar showing how much of the time has gone by. Swipe left to work on one today.
- **Steps:** break a bigger thing into steps. The next open step shows up in To do under "Next steps", so big things move forward a bit at a time.
- **Coming up:** anything with a deadline in the next 7 days moves to the top of To do. Deadlines only turn red in the last 2 days.
- **Natural typing:** type it the way you'd say it, in English or Norwegian:
  - `lab report fri` → To do, due Friday
  - `Hydro application by 15 dec` → Timeline (more than a week away)
  - `call mom at 18` → reminder today at 18:00
  - `kjøp melk i morgen kl 14` → due tomorrow, reminder at 14:00
  - `pay rent every month by 1/12` → repeats monthly
  - `! learn sourdough` → Timeline, no date (`#small` forces To do)
  - Paste a list and every line becomes an item. Lines starting with `-` under a line become its steps.
- **Quick add:** a Quick Settings tile, long-press shortcuts on the app icon, and **Share → Do?** from any app (a shared link becomes an item with the link as its note).
- **Daily nudge:** one notification a day at a time you pick, with **Later** and **Not today** buttons.
- **Reminders, repeats, Show in calendar:** optional per item.
- **Done log:** everything you finished in the last month, grouped by day.
- **Backup:** export and import as a JSON file (Settings → History and backup).
- **Glyph lights (Nothing phones):** while Do? is open, the light strip on the back shows how far through today's list you are, and blinks when you tick something off.
- **Widgets:** To do, Timeline and a dot-matrix Count.

Everything is stored on the phone in one JSON file. There's no account and no sync.

## Getting the APK from GitHub

1. Push this folder to a GitHub repository (it can be private).
2. Every push runs the tests and builds the app (the Actions tab, workflow "Build"). When it's green, open the run and download **Do-apk** at the bottom.
3. Push a tag like `v1.0` (`git tag v1.0 && git push --tags`) to also get a GitHub release with the APK attached, which is easy to open from your phone.


## Project layout

```
app/src/main/java/dev/jsvendsli/doq/
  data/     Item model, natural-typing parser, JSON store, settings
  notify/   daily nudge, reminders, notification buttons, calendar sync, boot/midnight receivers
  ui/       Compose screens: To do, Timeline, done log, add/edit sheet, settings, swipe, theme
  widget/   Glance widgets: To do, Timeline, Count
  glyph/    Nothing Glyph lights
app/src/test/      unit tests for the parser and the list logic
app/libs/          Nothing Glyph Developer Kit, downloaded on first build (not committed)
.github/workflows/ build on GitHub
```

Run the tests locally with `./gradlew testDebugUnitTest`.

Stack: Kotlin, Jetpack Compose (Material 3), Glance app widgets, kotlinx.serialization. minSdk 26, targetSdk 35.
