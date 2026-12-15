# Nitro Zone (integrated source)

## Android app

- Package: `com.nitrozone.space`
- Min SDK: 26
- Target SDK: 34
- Java: 17
- Android Gradle Plugin: 8.5.2
- Gradle: 8.7

Build from this directory with `gradle assembleDebug`. The debug APK is written to `app/build/outputs/apk/debug/`. The included GitHub Actions workflow also bundles it into `module/apk/NitroZone.apk` and creates `NitroZone-KernelSU.zip`.

## KernelSU module

The `module/` directory is the module payload. The CI workflow places the freshly built APK at `module/apk/NitroZone.apk` and packages the module contents at the ZIP root for installation through the KernelSU Manager. KernelSU module ZIPs are installed through the Manager, not a custom recovery. The old WebUI assets are removed; controls are migrated into the Android app.

## Safety note

The Smart profile selects among performance, balanced, and power-saving behavior using available temperature readings. Thermal services, thermal zones, and thermal/power policies are not disabled. Existing state from an older module session is restored on shutdown when restoration markers exist.
