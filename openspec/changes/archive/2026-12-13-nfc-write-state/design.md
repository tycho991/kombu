# Design

## Context

Design D4 of tag-scan-keeps-screens made `TagWriting` check the NFC state each second, because the quick settings do not pause the activity. It used a `repeatOnLifecycle(RESUMED)` loop for the checks and a `LifecycleResumeEffect`, keyed on whether NFC is on, for writing. Both read the state on resume.

## Decisions

### D1 One effect owns the state and writing

`TagWriting` has a single `LifecycleResumeEffect(writer, link, activity)`. On resume it reads the state at once and starts writing when NFC is on. It then launches, in the composition's scope, a check each second that reads the state again and starts or stops writing only when whether NFC is on changes. On pause or disposal it cancels the checks and stops writing. Everything runs on the main thread, so the effect and its checks never race.

Reading the state synchronously on resume keeps what 47e899d fixed: the state changed in the background shows at once, not after the first check. `enableReaderMode` needs a resumed activity; the effect starts writing only from its resume callback or from a check that runs while resumed, because the checks are cancelled on pause.

### D2 NFC seen off forgets the outcome

Each check that reads NFC as not on sets `outcome` back to `null`, so the outcome is forgotten once the sheet has seen NFC off. NFC turned off and on again entirely while Kombu is in the background is not seen and keeps the outcome; a broadcast receiver could see it, but design D4 of tag-scan-keeps-screens rejected one. The check clears it also when writing was already stopped, as after a resume with NFC turned off in the background. Writing that starts again then shows the hint to hold a tag, not the result of a tag held before NFC went off.

The real writer posts each result to the main thread, so a tag that was being written when writing stopped can report after the outcome was cleared. A session number, remembered across pauses, counts up on each check that reads NFC not on. A start's callback sets `outcome` only while the number is still the one it started with. A pause does not count up: a tag written just before Kombu leaves the front still reports, since the sheet keeps its outcome over a pause; once NFC is seen off, also after a resume, such a result is dropped.

## Risks

- A check each second while the sheet is open stays, as in D4 of tag-scan-keeps-screens.
- Robolectric does not route `Instrumentation.callActivityOnResume` to the activity's lifecycle, so the test drives the activity's `LifecycleRegistry` directly to pause and resume it.
