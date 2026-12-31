# iOS port plan

Goal: ship Bonchosu on iOS from one Kotlin codebase (Kotlin Multiplatform + Compose Multiplatform) without breaking the Android app or losing anyone's data.

## Ground rules

- Android stays shippable at the end of every phase.
- One phase, one branch, one PR.
- Refactor only. No new features until parity.
- The database schema and backup format don't change, so an Android backup can be restored on iOS.

## Exit gate for every phase

1. Android unit tests pass.
2. `MigrationTest` passes on the emulator.
3. The Android app installs over the previous version with data intact.
4. From phase 1 on: CI on macOS compiles the iOS targets.

## Target layout

```
app/       Android app: activity, services, Android-only features
shared/    commonMain, commonTest, androidMain, iosMain
iosApp/    Xcode project that hosts the shared UI
```

## Decisions needed before starting

| Question | Suggested default |
|---|---|
| Mac available, or CI only? | CI for compiling. A Mac is strongly advised from phase 5. |
| Apple Developer account ($99/year)? | Not needed until TestFlight. |
| Minimum iOS version | 16 |
| iOS auto-capture replacement | Skip in the first release |
| AI features in the first iOS release | Yes, same bring-your-own-key model |

## Phase 0: Prepare (S)

- Commit or set aside the uncommitted changes and branch from a clean state.
- Record a baseline: test results, release APK size, a backup file made by the current app.
- Keep that backup as a test fixture. Use made-up data only.
- Check current compatible versions of Kotlin, Compose Multiplatform, Room, AGP 9 and the KMP library plugin.

## Phase 1: Shared module and pure logic (M)

- Add `shared/` using `com.android.kotlin.multiplatform.library` (needed with AGP 9).
- Add a minimal `iosApp/` that shows one screen. This proves the toolchain early.
- Add a macOS CI workflow that builds it.
- Move:
  - `core/` (`Money` and `Currency` are already pure)
  - `bill/` parsers, `statement/StatementParser`
  - `capture/Categorizer`, `NotificationParser`
  - `backup/BackupFormat`
  - `excel/TransactionSheet`
- Replace `java.time` with kotlinx-datetime, `java.util.Base64` with `kotlin.io.encoding.Base64`.
- Move their tests to `commonTest` with `kotlin.test`.

Risks: regex and date behaviour can differ on Kotlin/Native. Run the shared tests on an iOS simulator in CI, not only on the JVM.

## Phase 2: Data layer (L, highest risk)

- Move entities, DAOs, `AppDatabase` and repositories to `shared/`.
- Switch Room to the KMP driver API with the bundled SQLite driver:
  - `withTransaction` becomes the driver-based transaction API.
  - `FillCurrencies` and `SeedCallback` move from `SupportSQLiteDatabase` to `SQLiteConnection`.
  - The default wallet name is passed in, not read from `R.string`.
- Rewrite `BackupManager` around this: it uses `openHelper` and Android's `SQLiteDatabase`, which the driver setup doesn't provide.
- Move `SettingsRepository` to multiplatform DataStore, keeping file name and keys.
- Keep the files in `app/schemas/` identical.

Extra gate: restore the phase 0 backup, and upgrade from databases at versions 1 to 7.

## Phase 3: Network, AI and Excel (M)

- Replace the Anthropic Java SDK and OkHttp with Ktor + kotlinx.serialization. Keep the same error handling: bad key, no permission, rate limit, no connection, refusal or cut-off reply.
- Replace `org.json` in `CaptureLog` if it moves to shared.
- Move `Xlsx` to multiplatform zip and XML libraries. It uses `java.util.zip`, DOM parsing and `BigDecimal`.
- Month and language formatting in `Insights` gets an `expect/actual`.

Extra gate: files exported before and after open the same in Excel and re-import; AI checked by hand with a real key.

## Phase 4: UI (L)

- Move strings and plurals to Compose Multiplatform resources (about 700 references). Check that Indonesian loads on both platforms (Android folder is `values-in`).
- Switch to the multiplatform navigation and lifecycle artifacts.
- Move theme, components, then screens a few at a time.
- Put platform actions behind interfaces: file and photo pickers, share, clipboard, toast, haptics, system bars, in-app language.

Extra gate: screenshot comparison against the current app in both languages, light and dark.

## Phase 5: iOS platform services (L)

| Android | iOS |
|---|---|
| Keystore (`AiKeyStore`) | Keychain |
| ML Kit OCR | Vision |
| PDFBox | PDFKit, including password-protected files. Its text order differs, so test the statement parser with it. |
| WorkManager (recurring, AI checks) | BGTaskScheduler, plus catch-up on app open |
| `BudgetNotifier` | UserNotifications |
| Pickers, share, backup restore and restart | Document picker, share sheet, restore on next launch |

Recurring transactions must not rely on background timing. Running the catch-up twice must not create duplicates.

## Phase 6: Release (M)

- Hide what iOS can't do: notification listener, installed-apps picker, capture screens and settings.
- App icon, launch screen, privacy manifest, App Store privacy answers (including what AI features send out).
- TestFlight, then App Store.

Later, optional: Share Extension or an iOS Shortcuts automation for capture.

## Stays Android-only

`TransactionListenerService`, `CaptureController`, `InstalledApps`, and the screens that configure them.

Sizes (S, M, L) are relative to each other, not time estimates.
