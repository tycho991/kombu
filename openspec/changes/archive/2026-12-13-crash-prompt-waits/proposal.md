# Proposal

## Why

Fixing a flaky test after v0.2.0-dev.23 showed a race in the reporter: reopening the report sheet at once could store an older draft over the one just typed. The fix and the high reviews that followed it changed when the crash prompt shows:

- A user who opened the report sheet just as Kombu started could make the crash prompt vanish, unanswered and never shown again, because the sheet replaced it after its time was already stored.
- A crash check that found the sheet open dropped the prompt for the session.

This change is written after the code: it is a bug fix that grew out of review findings on a test fix, one round at a time, not a planned feature, and it records the behaviour the rounds settled on. The maintainer approved it on 2026-12-13, asking to document it as a change and archive it at once; `design.md` was written for that documentation at archive time. The code now holds the prompt back while the sheet is open or loading, and shows it once the sheet closes. A report the user sends by hand does not stand in for the prompt: Kombu cannot tell whether the crash reached GitHub, because the issue text drops the oldest log entries to fit. The spec bug-reporting did not say any of this yet.

## What Changes

- "Crash prompt at the next start" in bug-reporting says that the prompt waits for an open report sheet, and gets two scenarios: the prompt waiting for the sheet, and the prompt after a report sent by hand.
- The view model tests cite these scenarios.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `bug-reporting`: "Crash prompt at the next start" covers an open report sheet.

## Impact

- `report/ReporterViewModel.kt` and `report/ReportDraftStore.kt` (already on dev): the draft store orders save, clear and load under one lock; the view model drops loads for closed sheets and holds the crash prompt back.
- `ReporterViewModelTest`: the two tests of the held-back prompt cite the new scenarios.
