# Ride Dash

A dashboard for your electric motorcycle, built for Ultraviolette riders. Mount an Android phone on the bike and it shows your speed, lean angle and the next turn from Google Maps. It also logs every ride and learns how much battery your riding really uses.

> **Not affiliated with Ultraviolette.** Ride Dash is an independent, open source project made by a rider. It is not made, approved or supported by Ultraviolette Automotive. It does not connect to the bike, its Bluetooth link, the Ultraviolette app or Ultraviolette's servers. Model names appear only to say which bikes it suits. Battery and charging figures come from public reviews and spec sheets and may be wrong, so treat every estimate as a guide.

## What it does

**While riding**
- Speed ring that eases between GPS readings, with an optional speed alert
- Lean angle with left and right maximums, plus accelerating, braking and cornering G
- 0 to 60 and 0 to 100 km/h timers that start themselves, with a card for a new personal best
- Next turn, distance and arrival time read from Google Maps' navigation notification
- Music controls and caller name
- Split screen with Google Maps, or Maps' floating window
- Live battery estimate, and a trip planner that speaks a warning if the battery won't last

**After riding**
- Every ride saved with its route, speed and lean graphs, and time moving and stopped
- Rides grouped by day, a ride screen in clear sections, a full screen route map
- Totals, personal bests and a monthly report: distance, energy, charging spend and carbon saved compared with a petrol bike
- Share card and GPX export, plus GPX import from other apps

**Battery and charging**
- Pick your model and variant and the battery size and chargers fill in. Any other electric bike works as a custom bike.
- Log the % the bike shows. After a charge, log the charger, from %, to % and price per unit.
- The app compares its estimates with your readings and learns your real Wh per km
- Charging calculator: time, cost and range after a charge
- Find a charger nearby, through Google Maps
- Home screen widget with battery % and range

**Everyday**
- First run setup that explains each permission
- Dark, light (for direct sunlight) or automatic theme using the light sensor, plus wallpaper colours
- Kilometres or miles, and your currency
- Service reminders by distance or date
- Backup and restore to a single file

## Supported bikes

The list lives in [`app/src/main/assets/bikes.json`](app/src/main/assets/bikes.json):

| Model | Variants and battery |
|---|---|
| F77 Mach 2 | Standard 7.1 kWh, Recon 10.3 kWh |
| F77 SuperStreet | Standard 7.1 kWh, Recon 10.3 kWh |
| X47 Crossover | Original and Original+ 7.1 kWh, Recon and Recon+ 10.3 kWh |
| X47 Venom | about 11 kWh |
| Shockwave | 4 kWh |
| Tesseract | 3.5, 5 or 6 kWh |
| Other bike | any battery size you type |

To add a model or correct a figure, edit `bikes.json` and open a pull request. No code changes are needed, and a test checks the file.

## Your data

Everything stays on the phone: rides, battery logs, reminders and settings. There are no accounts, ads or analytics. The only internet calls are OpenStreetMap map tiles and an Open-Meteo rain forecast for your location. Use **Settings > Your data > Save a backup** to keep a copy.

## Install

Download the APK from [Releases](../../releases), or build it yourself:

1. Install [Android Studio](https://developer.android.com/studio), or a JDK 17 and the Android SDK.
2. Clone this repository and open it, or run:
   ```
   ./gradlew assembleRelease
   ```
3. Install `app/build/outputs/apk/release/app-release.apk` on the phone.

It needs Android 12 or later. Release builds are signed with your machine's debug key, so an update must come from the same machine as the first install.

## First ride

1. Open the app and follow the setup: your bike, then the permissions. Only Location is required.
2. Mount the phone firmly, then tap **Start ride**. Or turn on **Open on bike charger** in Settings, and plugging the phone into the bike's USB starts a ride.
3. Log the battery % right after charging and again before the next charge. Estimates sharpen with each pair.

On Xiaomi phones, also allow Autostart and background pop ups (Settings > Setup), or MIUI may stop the app.

## How the numbers are worked out

- **Speed and distance** come from GPS, with a filter that holds 0 when the bike is still.
- **Lean angle** comes from how fast the bike turns and its speed, using the phone's gyroscope, and is checked against the turn GPS saw. It needs the phone fixed in a holder. Readings during GPS dropouts are ignored.
- **Battery** is a physics model of each ride: rolling resistance, air drag, acceleration and regen. It is scaled by how far off past estimates were from the battery % you logged.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Bug reports and new bike data are welcome.

## Licence

GNU General Public License v3.0. See [LICENSE](LICENSE). You may use, study, change and share this app. Versions you share must stay open source under the same licence.

Map data © OpenStreetMap contributors. Weather from Open-Meteo.
