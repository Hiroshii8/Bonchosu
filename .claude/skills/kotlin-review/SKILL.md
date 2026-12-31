---
name: kotlin-review
description: Review Kotlin/Android code in Bonchosu for real bugs - coroutines and cancellation, Flow, Compose, Room, null safety, leaks, state modelling, and money/currency handling. Use when asked to review Kotlin code, a diff, a branch, a file or a screen in this repo, or to check Kotlin changes before committing.
argument-hint: "[file, folder, branch or commit range; default: uncommitted changes]"
---

# Kotlin review

Report problems that matter, with evidence. This is a review: don't edit code unless the user asks for fixes.

## 1. Pick the scope

- Target given in the arguments: review that.
- Otherwise: uncommitted changes, `git diff HEAD -- '*.kt' '*.kts' '*.xml'`, plus untracked files from `git status --short -uall` (a diff doesn't show them).
- Working tree clean: the current branch against master, `git diff master...HEAD`.

## 2. Read before judging

Read each changed function in full, plus its callers and the DAO queries or flows it uses. A diff hunk alone is not enough to call something a bug.

Then read [references/kotlin-android.md](references/kotlin-android.md) for the topics the change touches.

## 3. Check this app's own rules first

These cause the most damage here, and a generic Kotlin review misses them.

**Money**
- Amounts are `Long` minor units (`core/Money.kt`, `core/Currency.kt`). No `Double`/`Float` in stored or summed amounts; only short chart labels may use them.
- Never add up amounts in different currencies. Totals must filter by currency, as `TransactionRepository` does with `baseCurrency`.
- Pass the wallet's or row's currency to `Money.format` and `Money.parseAmount`. Both default to IDR, so a forgotten argument compiles and shows or stores an amount 100x wrong for USD.
- Splits and percentages: the parts must add up to the original total after rounding.
- Transfers are neither income nor expense.
- Captured, imported or scanned items stay in review and must not affect balances or budgets until confirmed.

**Data**
- An entity change needs a version bump, a migration in `AppDatabase.kt`, the exported schema JSON in `app/schemas`, and `MigrationTest` coverage. Destructive fallback is never acceptable.
- Related writes that must succeed together go in `db.withTransaction` or an `@Transaction` DAO method. No network or file work inside it.
- New settings and tables must survive backup and restore, and old backups must still load.

**Privacy**
- Never log or put in a backup: API keys, prompts, AI answers, notification text. AI failures go through `AiLog`.
- AI calls must respect the user's AI switches in settings (for example `aiEnabled`, `aiReceipts`).

**App structure**
- Dependencies come from `AppContainer` (manual DI). Don't suggest Hilt, use-case classes or an offline-first layer; the app is already local-first.
- User-visible text goes in both `values/strings.xml` and `values-in/strings.xml`, with matching placeholders.
- Code reached only by reflection or the manifest may need a rule in `proguard-rules.pro`, since release builds are minified.

## 4. Verify each finding

For every candidate, name the input or sequence of events that goes wrong and what the user would see. Look for whatever already prevents it (a caller's guard, a constraint, a test). Drop it if you can't describe a failure.

When a test would settle it, run the unit tests from the repo root:

```
./gradlew :app:testDebugUnitTest
```

Say so if you didn't run them or they couldn't run.

Skip formatting, naming taste, speculative performance advice and "best practice" with no consequence. Keep problems that predate the change separate and brief.

## 5. Report

Worst first:

- **High**: wrong money, lost data, leaked private data, crash in normal use
- **Medium**: wrong behaviour in a realistic edge case, leak, swallowed cancellation with a visible effect
- **Low**: small but real, worth fixing while in the file

For each: `path/File.kt:line`, what's wrong, when it happens, and the smallest fix (a short snippet only if it helps). If the change adds logic in `core/` or a parser without a test, name the missing case.

If nothing holds up, say so plainly. Don't pad the list.
