# Do?

A small, clean to-do app for Android: Slothy-style swiping plus Google Tasks-style deadlines and reminders, with home-screen widgets.

## What it does

Swipe left across the header or open space to go from **Today** to **Timeline**. Swipe right to return. Both views use the same items, so editing or finishing one updates both.

Swipe up on the bottom bar or from the end of either list to add an item. Choose **Project** and open **Checklist & details** to enter steps with the plus button or keyboard.

- **Today** shows everyday tasks, upcoming deadlines and the next open step of each project. Long-press and drag everyday tasks to reorder them.
- **Timeline** shows every active item with a deadline, sorted by date, followed by projects without deadlines. A bar shows how much time has passed since you added each dated item.
- **Card swipes** work in both views. Swipe right to finish. Swipe left to set an item aside for today or bring a Timeline item into Today.
- **Coming up** shows whole projects when you bring them into Today or their deadline is within a week. Deadlines turn red in the last two days.
- **Natural typing:** type it the way you'd say it, in English or Norwegian:
  - `lab report fri` → Today and Timeline, due Friday
  - `Hydro application by 15 dec` → Timeline (more than a week away)
  - `call mom at 18` → reminder today at 18:00
  - `kjøp melk i morgen kl 14` → due tomorrow, reminder at 14:00
  - `pay rent every month by 1/12` → repeats monthly
  - `! learn sourdough` → Timeline, no date (`#small` forces a task)
  - Paste a list and every line becomes an item. Lines starting with `-` under a line become its steps.
- **Quick add:** a Quick Settings tile, long-press shortcuts on the app icon, and **Share → Do?** from any app (a shared link becomes an item with the link as its note).
- **Daily nudge:** one notification a day at a time you pick, with **Later** and **Not today** buttons.
- **Reminders, repeats, Show in calendar:** optional per item.
- **Done log:** everything you finished in the last month, grouped by day.
- **Backup:** export and import as a JSON file (Settings → History and backup).
- **Glyph lights (Nothing phones):** while Do? is open, the light strip on the back shows how far through today's list you are, and blinks when you tick something off.
- **Widgets:** Today, Timeline and a dot-matrix Count.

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
  ui/       Compose screens: Today, Timeline, done log, add/edit sheet, settings, swipe, theme
  widget/   Glance widgets: Today, Timeline, Count
  glyph/    Nothing Glyph lights
app/src/test/      unit tests for the parser and the list logic
app/libs/          Nothing Glyph Developer Kit, downloaded on first build (not committed)
.github/workflows/ build on GitHub
```

Run the tests locally with `./gradlew testDebugUnitTest`.

Stack: Kotlin, Jetpack Compose (Material 3), Glance app widgets, kotlinx.serialization. minSdk 26, targetSdk 35.
