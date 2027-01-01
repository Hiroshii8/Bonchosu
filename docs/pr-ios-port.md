# Prepare Bonchosu for iOS: shared Kotlin Multiplatform module (v0.3.0)

## Summary

Moves most of Bonchosu into a `shared` Kotlin Multiplatform module, so an iOS app can be built on top of it later. Android users get the same app with no new features.

Follows `docs/ios-port-plan.md`, phases 0–4. There is no iOS app yet: shared code compiles for iOS, but nothing runs there.

## What moved to `shared`

- **Data:** Room database (now Room KMP), repositories, settings, dates (`kotlinx-datetime`).
- **Logic:** AI clients (now Ktor), AI check, insights, receipt reading, Excel import and export, statement parsing.
- **UI:** theme, components, strings (English and Indonesian), routes, and all screens except the three notification-capture ones.

## What stays in `app`

- Notification capture and its screens (Android only).
- `AppRoot`, `MainActivity`, `BonchosuApplication`.
- Android implementations: database driver, file and photo pickers, share, clipboard, toast, language, backup, PDF and OCR reading, key storage, budget notifications.

## How shared code reaches the platform

- `AppContainer` is an interface; `AndroidAppContainer` builds it.
- `platform/Platform.kt` covers UI actions (pickers, share, clipboard, toast, language, notification permission, back button).
- `Services.kt` covers services (AI keys, statement and photo reading, backup, capture access, budget alerts).
- Haptics use Compose's `LocalHapticFeedback`, which is already multiplatform.

## Dependency changes

- Compose Multiplatform 1.11.1. On Android this takes Compose from 1.7.6 to 1.11.2 and material3 from 1.3.1 to 1.4.0.
- Navigation and lifecycle use the multiplatform artifacts.
- Room KMP and Ktor replace the Android-only equivalents.
- Added `.github/workflows/ios.yml` to compile and test iOS on macOS.

## Testing

- [x] Unit tests (`app` and `shared`)
- [x] Device tests on an emulator, including restoring a backup made before the port
- [x] Debug and release builds
- [x] iOS compile (`iosArm64`, `iosSimulatorArm64`)
- [ ] iOS CI on the latest commit
- [ ] Old and new screenshot comparison of every screen (English and Indonesian, light and dark). Done for the tabs, Appearance and add transaction before the screens moved.
- [ ] Install the signed release over 0.2.0 and check data is intact
- [ ] AI features with a real API key
- [ ] Open an export in Excel
- [ ] Budget alert notification

## Known differences

- The date picker's dropdown arrow is black instead of grey, likely from the material3 upgrade.

## Not in this PR

- iOS implementations of the platform interfaces, and the iOS app itself.

🤖 Generated with [Claude Code](https://claude.com/claude-code)
