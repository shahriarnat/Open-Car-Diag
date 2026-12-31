<p align="center">
  <img src="docs/cover.png" alt="Open-Car-Diag: OBD-II diagnostics and service manager for Android" width="100%">
</p>

<p align="center">
  <b>English</b> · <a href="README.fa.md">فارسی</a>
</p>

<p align="center">
  <img alt="Platform: Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin 2.5" src="https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose and Material 3" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white">
  <img alt="Licence: MIT" src="https://img.shields.io/badge/licence-MIT-blue">
  <img alt="Status: early development" src="https://img.shields.io/badge/status-early%20development-orange">
</p>

# Open-Car-Diag

**Open-Car-Diag** is a free, open-source Android app that turns a low-cost ELM327 adapter into a practical car diagnostic tool. It reads live engine data and trouble codes over OBD-II, checks inspection readiness, produces a shareable PDF report, and keeps track of your car's maintenance schedule.

It is designed first for **Iranian cars** (Iran Khodro, SAIPA and others), with a catalog of their engine ECUs and a protocol search tuned for them, and it works with any OBD-II compliant vehicle. Persian (right-to-left, Jalali calendar) is the default language; English, Chinese (Simplified), French and German are also available.

The app runs **entirely offline**: no account, no server, no tracking.

> [!IMPORTANT]
> **Early development (v1.10.0).** The app has read its first real car: an Iran Khodro Dena with a Bosch ME7.4.9 ECU, on K-Line, through an ELM327 v1.5 Wi-Fi adapter. Everything else has only been tested against the built-in demo vehicle and a simulated adapter on an emulator: Bluetooth adapters and CAN cars are **not** yet tested for real. Full scans and traffic logs from real vehicles are very welcome; see [Contributing](#contributing).

## Contents

- [Features](#features)
- [Safety](#safety)
- [Getting started](#getting-started)
- [Permissions and privacy](#permissions-and-privacy)
- [Architecture](#architecture)
- [Contributing](#contributing)
- [Licence and credits](#licence-and-credits)

## Features

### Diagnostics

| | |
|---|---|
| **Connection** | Bluetooth Classic (SPP) and **Wi-Fi** ELM327 adapters, plus a built-in **demo vehicle** to try the app without a car. The Wi-Fi socket is bound to the adapter's network, so the phone does not route around it. |
| **Car picker** | Choose your car visually: brand logos, model photos and model year. For foreign brands the app explains how likely OBD-II support is for that year; for Iranian cars you choose the engine ECU (Bosch, Siemens, Sagem, Valeo, …), each marked with how reliable its catalog entry is. Choosing "not sure" lets the app detect everything automatically. |
| **Live data** | A dashboard of the values the car reports: RPM, speed, coolant and intake temperature, voltage, load, throttle, fuel trims, MAF, O₂ sensor and more. About 80 further standard values (lambda, catalyst temperature, fuel-rail pressure, torque, …) can be switched on when the car offers them. **Values outside their normal range are highlighted in red** with an icon and a written warning, never by colour alone. Tap a tile for a live chart; choose which tiles appear and in what order. Only visible values are polled, which keeps slow K-Line links responsive. |
| **Fuel consumption** | Kilometres per litre right now and for the trip, with L/100 km, distance and fuel used. Uses the best source the car offers: the ECU's own fuel rate, the air flow sensor, absolute load, or manifold pressure (the last two need the engine size, which the app asks for and never guesses). The figure can be corrected with your real, tank-to-tank consumption. Petrol only, and measured only while the page is open. Not yet checked on a moving car; see [how it is calculated](features/04-fuel-consumption.md) (in Persian). |
| **Trouble codes** | Stored, pending and permanent DTCs with plain-language descriptions in every app language (more than 400 standard codes; the area of the car for the rest), the check-engine (MIL) status, VIN and **freeze frame** data. Each standard code shows how urgent it is, its likely causes and what to check, easiest first. Codes that couldn't be read are named, never shown as "none". Clearing codes always requires explicit confirmation. |
| **Dashboard light guide** | What 28 dashboard lights mean, how urgent each one is, the difference between steady and flashing, likely causes and what to do. Searchable by name or shape and filtered by colour; works without a car. The check-engine entry shows what the car itself reports. Meanings come from the Samand LX and Dena handbooks (also Dena Plus and turbo) and part of the Peugeot 206 handbook, or are marked as coming from repair sites and general knowledge; other cars' handbooks have not been read yet ([sources](features/05-dashboard-lights.md), in Persian). It does not read faults from the cluster, ABS or airbag units. |
| **Code history** | What was read and cleared, and when, kept on the phone without the VIN. |
| **Scan comparison** | Two saved scans side by side: new, confirmed, remaining and gone codes, and self-tests whose result changed. |
| **Recording** | Live values to a CSV table for Excel or Google Sheets, while the live page is open. |
| **Saved trips** | Distance, fuel and average km/L of earlier trips. |
| **Inspection readiness** | Shows which emission monitors (catalyst, O₂ sensor, EVAP, EGR, …) are complete, so you know whether the car is ready for a technical inspection. |
| **Full vehicle scan** | Reads everything the car is willing to tell and saves it to a JSON file: control units, all advertised sensors, codes, freeze frame, self-test results with their limits, how often each self-test ran, calibration IDs, and the manufacturer's own data blocks. Runs by itself once for each type of car (can be switched off); start it by hand for a second car of the same type. It sends **read requests only**, and the end of the VIN is hidden in the file. |
| **EVAP leak test** | Asks the engine ECU to close the fuel-vapour system for a leak check, on cars that support it. Always asks for confirmation first. |
| **PDF report** | A shareable report with the vehicle, protocol, VIN, MIL status, codes, readiness and freeze frame. |
| **Raw adapter log** | Every command and answer with timings, shareable as a text file for bug reports. The VIN is masked and the adapter's name and address are never recorded. |

### Service manager

- **Unlimited cars**, each with its own name, model, year, plate and odometer.
- **17 illustrated service types**: engine oil and filters, spark plugs, brake pads and fluid, coolant, transmission oil, timing belt, tyres, battery, wipers, technical inspection, insurance, and custom services. Every interval can be edited or paused.
- **Automatic due dates** by distance, by date, or whichever comes first, based on how much you actually drive.
- **Clear status** (on track, due soon, overdue) with icons and text, and a banner for overdue critical items such as brakes, timing belt and insurance.
- **Full history** with date, odometer, cost, workshop and notes, plus total spending.
- **Offline reminders**: one notification when a service becomes due soon and one when it is overdue, never a daily repeat.

### Personalisation

- Light, dark or system theme, and five colour palettes (including the wallpaper colours on Android 12+). Every palette is tested for WCAG AA contrast.
- Persian, English, Chinese (Simplified), French or German, chosen from a drop-down list; Jalali dates in Persian, Gregorian in the others.
- Backup and restore of all garage data to a JSON file, validated before anything is changed.
- Phone and tablet layouts, portrait and landscape.

## Safety

- The app is **read-only by default**. Only two actions make the car do something, clearing trouble codes and starting the EVAP leak test, and both require explicit confirmation. The full scan can never send either.
- **Do not operate the app while driving.** Use it while parked, or let a passenger operate it.
- Normal ranges and service intervals are general guidelines. Always follow your vehicle's owner's manual.

## Getting started

### Requirements

- An Android phone or tablet running **Android 8.0** or newer.
- An **ELM327-compatible** OBD-II adapter (Bluetooth Classic or Wi-Fi). Bluetooth adapters must be paired in the phone's settings first.

### Build from source

You need JDK 17 or newer (the JBR bundled with Android Studio works) and the Android SDK.

```powershell
./gradlew :app:assembleDebug
```

Install on a connected device or emulator:

```powershell
./gradlew :app:installDebug
```

### Quality checks

Every change must pass all of the following, with zero Lint findings:

```powershell
./gradlew spotlessCheck detekt lint testDebugUnitTest :core:obd:test
```

Run `./gradlew spotlessApply` to fix formatting.

## Permissions and privacy

| Permission | Purpose | When it is requested |
|---|---|---|
| `BLUETOOTH_CONNECT` (Android 12+), `BLUETOOTH` (Android 11 and older) | Connect to an already-paired adapter | When you connect over Bluetooth |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Open a connection to a Wi-Fi adapter on its own network; nothing is sent anywhere else | At install |
| `ACCESS_LOCAL_NETWORK` (Android 17+) | Reach the Wi-Fi adapter on the local network | When you connect over Wi-Fi |
| `POST_NOTIFICATIONS` (Android 13+) | Service reminders | Only when you turn reminders on |

The app does not scan for nearby devices, does not use location, and never sends data to a server. Garage data is stored privately on the device and written atomically, so a crash cannot corrupt it.

## Architecture

| Module | Contents |
|---|---|
| `core/obd` | Pure Kotlin/JVM: ELM327 session (serialised commands, timeouts, resynchronisation), OBD-II PID and DTC decoding, freeze frame, readiness, Iranian ECU catalog, self-test results, fuel consumption, full vehicle scan and replay, demo vehicle, raw traffic log |
| `app` | Android app built with Jetpack Compose and Material 3: diagnostics screens, car picker, PDF report, Bluetooth and Wi-Fi transports, service manager, reminders, settings |
| `features/` | Research notes (in Persian) on diagnostic features, vehicles, ECUs and protocols used in Iranian cars |
| `config/detekt` | Static analysis configuration |

**Tech stack:** Kotlin 2.5 · Jetpack Compose (BOM) · Material 3 · Coroutines and Flow · DataStore · kotlinx-serialization · WorkManager · JUnit, Truth and kotlinx-coroutines-test · Spotless (ktlint), detekt and Android Lint · minSdk 26, targetSdk 37.

## Contributing

Contributions are welcome. Please:

- Keep commits small and focused, with an imperative subject line.
- Add a regression test with every bug fix; protocol parsing is table-tested.
- Follow the project conventions in [CLAUDE.md](CLAUDE.md).

**Scans of real cars are the most valuable contribution.** Connect to your car, run **Full scan**, tap **Share scan file** and attach the file to an [issue](https://github.com/shahriarnat/Open-Car-Diag/issues), together with the car model, year and adapter type. If the app can't connect at all, use **Share raw adapter log** instead. A scan can be replayed as if the car were present, so it goes straight into the tests; see [how scans are used](core/obd/src/test/resources/captures/README.md).

## Licence and credits

The source code is released under the [MIT Licence](LICENSE).

Car photos are from Wikimedia Commons and keep their original Creative Commons licences; brand logos are trademarks of their owners and are used only to identify vehicles. The full list of authors and licences is in [CREDITS.md](CREDITS.md).


## Star History

<a href="https://www.star-history.com/?repos=shahriarnat%2Fopen-car-diag&type=date&legend=top-left">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=shahriarnat/open-car-diag&type=date&theme=dark&legend=top-left" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=shahriarnat/open-car-diag&type=date&legend=top-left" />
   <img alt="Star History Chart" src="https://api.star-history.com/chart?repos=shahriarnat/open-car-diag&type=date&legend=top-left" />
 </picture>
</a>
