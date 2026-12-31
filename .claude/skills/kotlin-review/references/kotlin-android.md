# Kotlin / Android review reference

What to look for, and when it is *not* a problem. Read the sections the change touches.

- [Coroutines](#coroutines)
- [Flow](#flow)
- [Compose](#compose)
- [Null safety](#null-safety)
- [Leaks and lifecycles](#leaks-and-lifecycles)
- [ViewModel and repository](#viewmodel-and-repository)
- [State and results](#state-and-results)

## Coroutines

**Scope.** No `GlobalScope`. Use `viewModelScope` for screen work, `BonchosuApplication.appScope` for work that must outlive the screen, WorkManager for work that must survive the process. A save launched in `viewModelScope` is cancelled if the user leaves before it finishes; check whether that loses data.

**Swallowed cancellation.** `catch (e: Exception)`, `catch (e: Throwable)` and `runCatching` around a suspend call all catch `CancellationException`.

```kotlin
// Bad: leaving the screen is reported as a failure
val r = runCatching { service.generate() }.getOrElse { Outcome.FAILED }

// Good
val r = try {
    service.generate()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Outcome.FAILED
}
```

`runCatching` around plain non-suspend code (parsing a date, reading JSON) is fine. Rate by effect: a false error, retry or saved state matters; a scope that is ending anyway may not.

**Blocking calls.** Room suspend functions and DataStore are main-safe and need no `withContext`. Files, `ContentResolver`, blocking HTTP and PDF reading need `Dispatchers.IO`; heavy parsing or bitmap work needs `Dispatchers.Default`. Blocking code ignores cancellation: `runInterruptible` helps only if the call responds to thread interruption; for OkHttp, cancel the `Call`.

**Long CPU loops.** Call `ensureActive()` or `yield()` periodically. Not needed for short loops.

**Structure.**
- `launch(Job())` or `async(Job())` detaches the child from its parent, so it is neither cancelled nor awaited.
- `async` whose result is never awaited should be `launch`.
- `withContext(NonCancellable)` belongs around short cleanup, not whole operations.
- One failing child cancels its siblings unless under `supervisorScope`/`SupervisorJob`. An uncaught exception in a root `launch` still crashes the app, even with `SupervisorJob`.

**Races.** Look for read-then-write across a suspension point, double taps on Save, and an older request finishing after a newer one. Use `MutableStateFlow.update { }`, not `value = value.copy(...)`, when writers can overlap.

**`runBlocking`.** Can freeze the main thread. Only acceptable for a small, unavoidable startup read, with a reason.

## Flow

**Cold vs hot.** Each collector of a cold flow reruns its work. For screens, share it with `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)`. Call `stateIn` once in a property, not in a function that makes a new one per call.

**Context.** Emitting from inside `withContext` in a `flow { }` builder throws `IllegalStateException`. Use `flowOn`, or `channelFlow` with `send`. Wrapping only the computation and emitting outside is legal.

```kotlin
flow { withContext(Dispatchers.IO) { emit(load()) } }    // throws
flow { emit(withContext(Dispatchers.IO) { load() }) }    // fine
flow { emit(load()) }.flowOn(Dispatchers.IO)             // usual form
```

**Collecting in UI.** Use `collectAsStateWithLifecycle()` in Compose, `repeatOnLifecycle` outside it. Plain `collectAsState()` keeps collecting in the background: wasteful, rarely a bug.

**Errors.** `.catch` handles upstream failures only, not exceptions thrown in `collect`. Either `.catch` or `try/catch` is fine if it covers what the author intended. An uncaught exception ends the flow, so a long-lived collector stops for good.

**One-off events.** `SharedFlow` with `replay = 0` drops events while nobody collects, such as during rotation. A buffered `Channel` with `receiveAsFlow()` keeps them for a single collector. State the UI clears after handling also works.

**Operators.** `flatMapLatest`/`collectLatest` cancel the previous block, so don't put writes that must finish inside. `combine` waits for every source to emit once. Values such as "today" captured when the flow is created go stale after midnight.

## Compose

This project uses Kotlin 2.2, where strong skipping is on by default. So:

- **Don't** flag lambdas for missing `remember`; the compiler memoizes them.
- **Don't** flag `List` parameters or missing `@Immutable` just for being unstable. Unstable parameters are compared by instance, stable ones by `equals`. It matters only if a new equal instance is made often in a hot path.
- `@Immutable` on a type that can actually change is a bug: the UI goes stale.

Do look for:

- **Side effects in the composable body** (loading, saving, navigating). Use `LaunchedEffect(key)`, or an event callback. Check that the keys include everything that should restart it, and use `rememberUpdatedState` for callbacks that change during a long effect.
- **`remember` without the right keys**, so a value computed from a parameter goes stale.
- **State lost on rotation or process death.** Form input needs `rememberSaveable` or a ViewModel. The value must be Bundle-saveable or have a `Saver`.
- **Fast-changing state read too high**, such as scroll position. Use `derivedStateOf` when the input changes much more often than the result, or read it in a layout/draw lambda.
- **Lazy lists**: a stable, unique `key` when items move or hold state. Duplicate keys crash.
- **Mutable collections in state**: changing a `MutableList` in place doesn't recompose. Replace it or use `mutableStateListOf`.
- **State hoisting** where a parent needs the value. Purely local UI state, such as an open menu, can stay local.
- **`DisposableEffect`** must undo what it registered in `onDispose`.
- **Accessibility**: icon-only buttons need a `contentDescription`.

## Null safety

- `!!`: flag it when null is reachable, and name the path. Prefer `?.`, `?:`, early return, or `requireNotNull(x) { "why" }`. A database lookup by ID can return null if the row was just deleted. `!!` straight after a filter that guarantees non-null is a style point at most.
- `lateinit` only when a lifecycle guarantees initialisation before use; otherwise nullable or `lazy`.
- Java APIs return platform types that hide nulls. Declare results nullable unless documented otherwise (`openInputStream`, Jackson, PDFBox).
- Also check `first()`, `single()`, `maxOf`, `toInt()`, `valueOf` and `[0]` on input that can be empty or malformed. Notifications, receipts, spreadsheets, AI replies and backups are all untrusted input.

## Leaks and lifecycles

- Singletons, ViewModels and long-lived coroutines must not hold an `Activity`, `View` or activity `Context`. Holding `applicationContext` is fine.
- Pair every register with an unregister (listeners, receivers, callbacks).
- A custom `CoroutineScope` needs an owner that cancels it, such as a service in `onDestroy`. The application-wide `appScope` is the deliberate exception.
- Close streams, cursors, HTTP responses, `PdfRenderer` and PDFBox documents with `use { }`, on failure paths too.
- Decode large photos downsampled.

## ViewModel and repository

- Expose `StateFlow`, not `MutableStateFlow`, when anything outside could write to it. A public mutable flow is Low unless something misuses it.
- Rules about money, categories or dates belong in `core/` or a repository, where they can be tested. Presentation work such as filtering and grouping by day can stay in the ViewModel.
- Room is the single source of truth: observe it rather than keeping a copy in memory that can drift.
- Filter and sum in SQL when the table can grow large. Look for a query inside a loop.
- Date ranges: check inclusive/exclusive ends, time zone and month boundaries (use `Periods`).

## State and results

- Several nullable or boolean fields that can contradict each other (`isLoading` with `error`) are better as a sealed interface. Raise it when a contradictory state is reachable; independent fields in a data class with defaults are fine.
- `when` over a sealed type or enum should be exhaustive. An `else` branch hides cases added later.
- Smart casts don't work on delegated properties (`val s by ...`). Bind a local first: `when (val current = s) { ... }`.
- Don't turn failures into `null` or an empty list when the user needs to know what went wrong. Return a sealed result, like `AiReply`, and rethrow `CancellationException` when wrapping suspend calls.
- Enums stored by name (in Room, settings or backups) can't be renamed without a migration.
- Navigation arguments should be typed, or encoded when they contain user text.
