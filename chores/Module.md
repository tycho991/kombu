# Module chores

The logic of Kombu's household chores (change household-chores): intervals and due dates, the urgency of a chore and the progress of a room, the shares of the fairness view, and Kombu's own starter catalog of rooms and chores in German and English.

`ChoreInterval` reads and writes the interval of `X-KOMBU-INTERVAL` (`P3D`, `P1W`, `P1M`) and moves dates by it. `Urgency.of` divides the days since a chore was last done, one interval before its due date, by the days of its interval, and names its level. `RoomProgress.of` averages a room's chores. `Fairness.of` adds up the completions of the last 28 days per person, weighted by `Effort`. `ChoreCatalog.load` reads the catalog of a `ChoreLanguage` from a text file per language, and `find` suggests catalog chores for typed words.

This module is pure Kotlin/JVM and has no Android dependency.
