# Module bug-report

What a bug report from Kombu is (change in-app-bug-reporter): the report, the app state it may carry, the error log, and the issue text made from them.

`AppState` holds only enums, numbers and strings from the system, so no name from the household's data fits into it. `ErrorEntry.of` reduces an exception to its class names and the places in Kombu's own code it passed through, without ever reading its message; `ErrorLog` keeps the 50 most recent entries and reads and writes its JSON form. `IssueText.of` renders a `Report` as the English title and Markdown text of a GitHub issue, with the state and the log folded and a marker naming the kind on the last line.

This module is pure Kotlin/JVM and has no Android dependency.
