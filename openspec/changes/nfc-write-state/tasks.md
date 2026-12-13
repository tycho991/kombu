## 1. Writing

- [x] 1.1 Merge the two NFC state readers in `TagWriting` into one `LifecycleResumeEffect` that starts and stops writing on changes and forgets the outcome when NFC turns off (design D1, D2)
- [x] 1.2 Test NFC turned off and on with the sheet open, and NFC turned on while Kombu was in the background; both fail without 1.1 (`ChoreTagMakeTest`)

- [x] 1.3 Review fixes: clear the outcome on every check that reads NFC not on, drop results that arrive after their writing stopped, and test both (NFC turned off while Kombu was away; a late result)

## 2. Spec

- [x] 2.1 Add the requirement "NFC turned on or off while writing" with its scenarios to chore-tags
