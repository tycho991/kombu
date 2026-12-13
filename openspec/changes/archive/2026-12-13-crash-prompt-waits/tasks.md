## 1. Reporter

- [x] 1.1 Order saving, clearing and loading the stored draft under one lock in `ReportDraftStore`, and drop a load whose sheet was closed meanwhile (tests: reopening at once keeps the last edit; a sheet closed while loading stays closed)
- [x] 1.2 Hold the crash prompt back while the report sheet is open or loading, and check again when it closes; a report sent by hand does not clear it (tests cite the scenarios of 2.1)
- [x] 1.3 Remember the crash the prompt showed for in memory at once, checked after the last suspension, so that a second check cannot show it again before its time is stored; a failed write of that time does not crash Kombu

## 2. Spec

- [x] 2.1 Add to "Crash prompt at the next start" in bug-reporting that the prompt waits for an open report sheet, with the scenarios "Sheet open" and "Reported by hand"
