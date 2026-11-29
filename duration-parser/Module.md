# Module duration-parser

Parses durations from timer markers and free text, for example `⏱ 1h, 30 Min.`, and converts them to and from ISO 8601 durations such as `PT1H30M`.

`IsoDuration.parse` reads the ISO 8601 durations of recipe times (`PT1H5M`, `PT01H05M00S`, `P1DT2H`) and returns `null` for anything else; `IsoDuration.format` writes the shortest form in hours and minutes. `StepDurations.find` finds the durations in the free text of recipe steps, in German and English, for the timers of cooking mode: seconds, minutes and hours with decimals, fractions and ranges (`10–15 Min.`), hours joined with minutes (`1 Std. 30 Min.`) and a few word forms (`eine halbe Stunde`, `half an hour`). Each finding carries its position in the text and, for a range, its upper bound.

This module is pure Kotlin/JVM and has no Android dependency.
