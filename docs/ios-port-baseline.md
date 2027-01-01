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

Phase 1 CI on `2b2091c` passed: shared tests on an iOS simulator and the iOS app build.

## Phase 2: data layer

- Entities, DAOs, `AppDatabase`, repositories, `StatementImporter`, `MoneyFlow` and `SettingsRepository` are in `shared/`.
- Room runs on the bundled SQLite driver (`sqlite-bundled` 2.5.1). `withTransaction` is our own wrapper around the writer connection; don't collect a `Flow` inside it.
- The database file, settings file, keys and `app/schemas/` are unchanged. `BackupManager` stays in `app/`.

| Check | Result |
|---|---|
| Unit tests | 160 passed (119 `shared`, 41 `app`) |
| Instrumented tests | 9 passed: 4 migrations, seeding, rollback, month totals by time zone, restoring the phase 0 backup, backup then restore |
| Upgrade from the phase 1 build with data | same balance, review item and budget on Home |
| Minified release build, debug-signed | launches and seeds a new database |
| iOS compile (main and tests) | passes, from Windows |
| iOS tests and app build in CI | not run for phase 2 yet |
| Unsigned release APK | 48,831,742 → 56,374,855 bytes (bundled SQLite) |

Migration tests start at versions 1, 2, 3 and 6. Versions 4, 5 and 7 have no separate test; version 7 is covered by the restore and upgrade checks.

## Phase 3: network, AI and Excel

| Check | Result |
|---|---|
| Compile for Android and iOS (klib) | pass |
| Unit tests | 172 (shared 143, app 29), 0 failures |
| Device tests (`connectedDebugAndroidTest`) | 11/11, including two temporary smoke tests |
| Excel output, old code vs new | XML parts and parsed cells identical |
| Excel export, then import of that file, in the app | 2 exported, 2 skipped as already recorded |
| Upgrade over the phase 1 debug build | data intact |
| Release build (R8), debug-signed | launches |
| Unsigned release APK | 55,409,121 bytes (phase 2: 56,374,855) |
| Claude and Gemini with a made-up key (from the PC) | both reported as a bad key |

Changes:
- The Anthropic Java SDK and direct OkHttp use are gone. `ClaudeClient` and `GeminiClient` are shared code on Ktor (OkHttp engine on Android, Darwin on iOS). Ktor is held at 3.5.1: 3.6.3 needs `compileSdk` 37.
- The Excel reader and writer are shared, with their own zip container, platform zlib and xmlutil for parsing.
- `Insights` month names are a plain list, so no `expect/actual` was needed.
- `CaptureLog` stays in the app, so it still uses `org.json`. `AiCheck`, `InsightsService`, `ReceiptReader` and `ExcelService` stay too: they need `Context` and string resources (phase 4).

Not done: AI features with a real key (insights, capture check, receipt scan), opening an exported file in Excel itself, and iOS tests (they need CI).

Note: on the development PC, Avast's HTTPS scanning makes the emulator report "secure connection failed" for AI calls.
