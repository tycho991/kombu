# Proposal

## Why

The fifth high review before v0.2.0-dev.22 left three follow-ups on the sheet that writes NFC tags:

- The sheet read the NFC state in two places: a check each second, and a read when Kombu comes back to the front. When NFC was turned on while Kombu was in the background, both acted, so writing started and then restarted once.
- After NFC was turned off and on again, the sheet still showed the outcome of the last tag, such as "Tag written", instead of asking for the next one.
- The spec chore-tags said nothing about NFC turned on or off while the sheet is open, and no test covered the read on resume.

## What Changes

- One effect owns writing. It reads the NFC state when Kombu comes to the front and each second after that. It starts writing when NFC turns on and stops when NFC turns off or Kombu leaves the front.
- Turning NFC off forgets the last outcome, so the sheet asks for a tag again once NFC is back.
- chore-tags gets a requirement "NFC turned on or off while writing" with two scenarios.

Out of scope: listening for `ACTION_ADAPTER_STATE_CHANGED` instead of checking each second (rejected in design D4 of tag-scan-keeps-screens).

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `chore-tags`: new requirement "NFC turned on or off while writing".

## Impact

- `ui/household/TagSheet.kt`: `TagWriting` keeps one `LifecycleResumeEffect` with its own checks each second, in place of a `repeatOnLifecycle` loop next to it.
- Tests: `ChoreTagMakeTest` gets a test for NFC turned off and on with the sheet open, and one for NFC turned on while Kombu was in the background.
