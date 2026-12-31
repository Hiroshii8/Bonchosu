# iOS port: phase 0 baseline

Recorded 2026-12-31 on branch `ios-support-refactor` at `a213b2e` (same as `master`). App version in this tree: 0.1.0 (code 1).

## Results

| Check | Result |
|---|---|
| `testDebugUnitTest` | 160 tests, 0 failures, 0 skipped |
| `connectedDebugAndroidTest` (MigrationTest) | 4 tests passed, Android 17 emulator (`Medium_Phone_API_37.0`) |
| `assembleRelease` | passes, unsigned APK 48,814,986 bytes |
| Debug APK | 90,622,770 bytes |

## Backup fixture

`app/src/androidTest/assets/backup-v7.zip`: database version 7, all made-up data. It was written by the app's own `BackupManager`, with rows in the wallet, transaction, budget, recurring, rule, bill and AI tables, and IDR and USD amounts. Restoring it has not been tested yet; that is part of the phase 2 gate.

## Versions

| Library | Now | Latest stable seen |
|---|---|---|
| Kotlin | 2.2.10 | 2.5.0 |
| AGP / Gradle | 9.1.0 / 9.3.1 | n/a |
| Compose Multiplatform | none (Jetpack BOM 2024.12.01) | 1.13.0 |
| Room | 2.7.2 | 2.8.5 |
| SQLite bundled | none | 2.7.1 |
| DataStore | 1.1.1 | 1.3.0 |
| Navigation (multiplatform) | 2.8.5 (Android) | 2.10.0 |
| Lifecycle (multiplatform) | 2.8.7 (Android) | 2.11.0 |
| kotlinx-datetime | none | 0.9.1 |
| Ktor | none | 3.6.3 |

From the Kotlin compatibility guide:

- Kotlin 2.4.0 to 2.4.10 supports AGP up to 9.1.0; 2.4.20 and 2.5.0 support newer. So AGP can stay.
- Compose Multiplatform 1.13.0 needs iOS 14 or later, and Kotlin 2.2.20 or later is recommended for iOS.
- Xcode: 26.4 for Kotlin 2.4.x, 27.0 for Kotlin 2.5.0.

## Carry into phase 1

- Upgrade Kotlin first, on its own, and rerun this baseline before adding `shared/`.
- Compose Multiplatform 1.13.0 is far ahead of the current Compose BOM. Expect the Android UI libraries, and possibly `compileSdk`, to move too (not checked).
- The 0.2.0 version bump and release notes are still in `stash@{0}`. Apply them before the next release.

## Kotlin upgrade (start of phase 1)

Kotlin 2.2.10 → 2.4.21 and KSP 2.3.6 → 2.3.16. `kotlinOptions { jvmTarget }` became `kotlin { compilerOptions { ... } }`, which Kotlin 2.4 requires. AGP, Gradle, Room and Compose are unchanged.

| Check | Result |
|---|---|
| `testDebugUnitTest` | 160 tests, 0 failures |
| `connectedDebugAndroidTest` | 4 tests passed |
| Debug app launch on emulator | home screen loads |
| `assembleRelease` | passes, unsigned APK 48,798,974 bytes |

The minified release build has not been run on a device (it is unsigned). The build still warns that the `org.jetbrains.kotlin.android` plugin is deprecated.

## Phase 1: shared module and pure logic

- `shared/` added (`com.android.kotlin.multiplatform.library`, iOS arm64 and simulator arm64).
- Pure logic moved there with kotlinx-datetime 0.8.0. `core/dates/Dates.kt` holds the `java.time`-style helpers.
- Stayed in `app/` for later phases: `MoneyFlow` (needs a Room row), `ReceiptAi` (Jackson), `Insights`, the zip/XML half of `Xlsx`.
- `iosApp/` (XcodeGen) and `.github/workflows/ios.yml` added. Neither has run yet: that needs a push and a macOS runner.

| Check | Result |
|---|---|
| Unit tests | 160 passed: 119 in `shared` (run on the JVM), 41 in `app` |
| iOS compile (main and test sources) | passes, from Windows |
| Shared tests on an iOS simulator | not run |
| `connectedDebugAndroidTest` | 4 passed |
| Debug app launch on emulator | starts, no crash |
| `assembleRelease` | passes, unsigned APK 48,831,742 bytes |
