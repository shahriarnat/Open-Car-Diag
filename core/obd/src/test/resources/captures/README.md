# Vehicle scans

Each `.json` file here is a full scan saved by the app (**Full scan** tab, then **Share scan file**). They are the
raw material for supporting more cars.

`demo.json` comes from the built-in demo car. Its manufacturer data is invented; learn nothing from it.

## Adding a car

1. Open the scan in a text editor and check that `vin` and the answers to `0902`, `1A90` and `22F190` end in `*`.
2. Name the file after the car and its ECU, e.g. `peugeot-206-bosch-m797.json`, and put it here.
3. Run `./gradlew :core:obd:test`. `CaptureFilesTest` replays every file: the app must connect to it, read its codes
   and show its values.

## Reading a scan

| Field | Meaning |
|---|---|
| `info` | App version, time, connection type and what the user picked as brand, model, year and ECU |
| `protocol`, `header`, `ecus` | How the car was reached and which control units answered |
| `complete` | `false` when the scan was stopped or the car went silent |
| `exchanges` | Every request in order: `step`, `command`, `status`, raw answer `lines`, duration `ms`, `header` |

To work out what a manufacturer block (`21xx`, `22xxxx`) means, compare its answers in the `SAMPLES` step with the
standard sensor values (`01xx`) read in the same round: a byte that moves together with, say, the coolant temperature
is probably that sensor. Confirm with a second scan of the same model before adding it to the app.
