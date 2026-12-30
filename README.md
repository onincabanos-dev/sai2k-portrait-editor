# SAI2K PORTRAIT EDITOR

Native Android application for NBA 2K20 Mobile portrait CDF inspection and editing.

## Android APK

- Native UI: Kotlin + Jetpack Compose
- Minimum Android version: Android 6.0 (API 23)
- Build workflow: GitHub Actions
- Debug APK artifact: `SAI2K-Portrait-Editor-debug`

Open **Actions → Build SAI2K Portrait Editor APK** and download the artifact from a successful run.

## Planned V1 tools

- Open and inspect `PORTRAIT.CDF`
- Portrait database
- Search by player code
- Browse decoded portraits
- Replace a portrait using PNG/JPG
- Resize replacement images to the original portrait dimensions
- Rebuild and export CDF

## Current development status

The repository now contains the native Android project foundation and an APK build workflow. The first APK is a UI/build foundation only: CDF parsing, portrait replacement, verified record mapping, and CDF rebuilding still need to be integrated and tested.

The existing `cdf-reader.js` and `portrait-engine.js` files are retained as reference implementations for the CDF research. They are not yet connected to the Android app.

Original CDF files must remain unchanged; edits should be made to a separate working copy.
