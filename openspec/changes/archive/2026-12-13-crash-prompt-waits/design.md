# Design

## Context

Design D9 of in-app-bug-reporter checks for a crash once per start and stores the prompted time as soon as the prompt shows. The report sheet loads its draft from `ReportDraftStore` (DataStore) in a coroutine, and `edit()` saves each change in a coroutine after it returned. Neither the loads and saves nor the crash check and an opening sheet were ordered against each other.

## Decisions

### D1 The draft store orders its own accesses

`ReportDraftStore` holds a `Mutex`. `save`, `clear` and `load` take it; `load(keep)` reads the stored draft, turns it into the draft to go on with and stores that, all under the lock. Saves therefore land in the order of the edits, a reopening reads the last saved draft, and the clear after a sent report cannot run before a save still waiting. The lock sits in the store, not in the view model, so `ReportSender`'s clear is ordered too.

### D2 A load for a closed sheet opens nothing

The view model counts openings (`AtomicInteger`): each `start` and each `close` counts up. A load whose opening is no longer current neither stores a draft (its `keep` gives `null` when the opening was dropped before the read) nor sets the phase, so a sheet closed while it loads stays closed. A close during the load's single DataStore write still leaves that write; title and text are kept, only kind and the two switches of a crash report can change.

### D3 The crash prompt waits for the sheet

`checkCrash` shows the prompt only when the sheet is closed and no sheet the user opened is loading. Otherwise it sets `crashWaiting`, and `close()` checks again. This replaces two older behaviours: a loading sheet replacing a prompt whose time was already stored (so it never showed again), and a check that found the sheet open dropping the prompt for the session.

A report the user sends by hand does not clear the wait. Kombu cannot tell whether the crash reached GitHub: the issue text drops the oldest log entries to fit, and a crash from the last run is among the oldest. Asking once more is the safe choice. An earlier attempt to clear the wait after a send with the log was reverted for that reason and because the cleared state lived only in memory.

### D4 The shown crash is known at once

`shownCrash` (`AtomicLong`) holds the time of the crash the prompt showed for. `checkCrash` compares against it after its last suspension, right before it decides, and sets it in the same step as the phase. A second check, for example after a configuration change, therefore cannot show a dismissed prompt again while the prompted time is still being written. If that write fails with `IOException`, Kombu goes on; `shownCrash` keeps the prompt from returning in this session, and it may come back after a restart.

## Risks

- In the app every step runs on the main thread. The tests use an unconfined dispatcher, so continuations may resume on other threads; the counters are atomic, but check-then-act sequences in `checkCrash` are only safe on one thread.
- The order of a draft load and a crash check cannot be forced in a Robolectric test without a hook in DataStore, so holding the prompt back while a draft loads has no test. The open-sheet case has one.
