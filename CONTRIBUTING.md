# Contributing

Thanks for helping. A few ground rules keep the app useful and safe for riders.

## What fits

- **Bike data:** new models, variants, battery sizes, weights and published charge times in `app/src/main/assets/bikes.json`. Please link your source in the pull request.
- **Bug fixes** with a short note on how to reproduce the bug.
- **Features** that work from the phone alone: GPS, motion sensors, Google Maps' notification and what the rider types in.

## What does not fit

- Anything that connects to the bike, its Bluetooth link, the Ultraviolette app or Ultraviolette's servers. Their terms forbid it, and it could put riders' accounts at risk.
- Ultraviolette logos, fonts, photos or the brand name as the app's name.
- Trackers, ads, analytics, or anything that sends ride data off the phone.

## Working on the code

- Kotlin and Jetpack Compose, one module, no dependency injection.
- Run the tests before a pull request: `./gradlew testReleaseUnitTest`.
- Use full words for names (`ride`, not `r`), and add a comment only when the reason is not obvious from the code.
- User facing text is sentence case, plain and short. No dashes as punctuation, no all caps, and 12 hour times ("2:00 PM").
- Keep the riding screen calm: large type, large touch targets and no decorative motion.

## Adding a bike

1. Add an entry to `models` in `bikes.json` with an `id`, `name`, `massKg` (bike without rider), `dragArea` and its `variants`.
2. Each variant lists `batteryKwh` and the `chargers` it supports, using ids from the `chargers` block.
3. Run `./gradlew testReleaseUnitTest`. `BikesTest` checks every variant names known chargers and a sensible battery size.
