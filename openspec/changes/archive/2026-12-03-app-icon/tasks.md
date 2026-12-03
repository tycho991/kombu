# Tasks

## 1. Geometry and launcher icon (`app`)

- [x] 1.1 Add `KelpGeometry` with the paths, colors and wave period of design D1. Replace `ic_launcher_foreground.xml` and `ic_launcher_monochrome.xml` with the new motif; the background color stays. Add `KelpGeometryTest`. Verify:
  - every `pathData` of the drawables equals the geometry;
  - every point of the fronds lies inside the 66 × 66 safe zone, and the waves cover the whole icon ("Round mask").
- [x] 1.2 Check the icon by hand on an emulator: round and square masks at launcher size, and the themed icon on Android 13+ ("Themed icons"). If the fronds read too thin at 48 dp, widen the curves and update the table in design D1 with them.

  Result (2026-12-03, Android 16 emulator with Launcher3, debug build): with the stock square mask and with a circular mask (a fabricated `config_icon_mask` overlay), both fronds lie inside the mask and the waves fill its lower edge. At launcher size the fronds are thin but read clearly, so D1 stays as it is. With themed icons on, the home screen shows the monochrome layer in the launcher's colors, in light and dark mode, with the two wave tones apart. On Android 10 the square mask looks the same.

## 2. Start screen (`app`)

- [x] 2.1 Add `androidx.core:core-splashscreen` to `libs.versions.toml` at its latest stable version, and confirm Apache-2.0 and that `checkForbiddenDependencies` passes. Name it in the README's or CONTRIBUTING.md's list of dependencies if there is one.
- [x] 2.2 Add `Theme.Kombu.Starting` with the still icon, its Android 12+ variant with `splash_icon_animated.xml` (design D2). Give the theme to `MainActivity` in the manifest, and call `installSplashScreen()` before `super.onCreate`, without a keep-on-screen condition. Verify that `MainActivity` starts with it, that the Android 12+ theme resolves its start-screen attributes in Robolectric (which runs SDK 36 here), and that the still theme for Android 10 and 11 names the launcher foreground in its resource file.
- [x] 2.3 Add the cold-start check in `ProcessStarts`, `startScreenWait` and the exit listener of design D8. Verify with a JVM test of `startScreenWait`:
  - no wait for a warm start, without animation, for an unknown start and for an animation already over;
  - the remaining time otherwise, at the animator duration scale, never more than 1500 ms times that scale, also when Android reports a duration of 0;
  - a cold start only for the first activity within 5 s of the process's start, with no receiver or worker before it.

  Verify with Robolectric that `MainActivity` uses the process's cold-start answer.

- [x] 2.4 Check by hand on Android 10, Android 14 and Android 15 or later emulators:
  - "Android 14" and "Android 10" (spec app-icon);
  - "Cold start, ready early" after `adb shell am force-stop`, and "Process still running" after leaving with back and after closing the activity from the recents screen;
  - "Cold start on Android 10";
  - "After an update": that the update broadcast reaches Kombu before the installer's "Open" creates the activity;
  - with "Remove animations" on, the full still motif. If Android 14 shows the first frame instead, change the AVD as design D5 describes.
  - that the animation of 1500 ms plays to its end, also at animator duration scale 0.5 and 2 (design D2 and D8).

  Result (2026-12-03, Android 10, 14 and 16 emulators with software rendering, debug build with a temporary log of the wait's inputs; frames captured about every 0.1 s):
  - "Android 14" and "Start screen" of "Wordmark": the deep green screen with the waves rising, the fronds growing and the bubble, and the wordmark at the bottom in light green; the same on Android 16.
  - "Android 10": the still motif on the deep green, without the wordmark (D9). The start screen cuts the motif to a circle, so the waves end in a bowl shape; on Android 12+ they end in a flat edge. Contrary to D2 the cut shows, because the light waves reach the edge; the maintainer accepted it (2026-12-03).
  - The animation plays to its end at scale 1 (about 1.6 s after the launch), 0.5 (about 0.85 s) and 2 (about 3.1 s) on Android 14 and 16. With "Remove animations" both show the full still motif from the first frame, so the AVD needs no change (D5).
  - Every cold start reported `cold=true`; on these emulators Kombu was ready only after the animation had ended, so the wait was always 0 and "Cold start, ready early" could not be reproduced. The wait itself is covered by `StartScreenWaitTest`. After the exit listener, the first frame takes up to 1.5 s on the software renderer, so the start screen without its icon stays that long; that is rendering time, not a wait.
  - "Process still running": after back, a warm start with `cold=false` and no wait on Android 10, 14 and 16. Closing the task from the recents screen ends the process on Android 14 and 16, so the next start is a real cold start and counts as one.
  - "After an update": when a running Kombu is replaced, the update broadcast starts its process about 0.3 s after the install, before any "Open"; the next start reported `cold=false` on all three. After `am force-stop` Android delivers no update broadcast at all, so that start counts as cold.
  - On Android 14 at scale 2 the app drew its first frame while the animation still ran; Kombu's loading screen then showed for about 0.6 s before the handed-over start screen, a gap from the slow renderer.

## 3. Motif in motion (`app`)

- [x] 3.1 Add `kelpFrame(timeMillis)` and `KelpFrame` with the periods of design D3. Verify with `KelpFrameTest`:
  - periodicity, and the fronds upright at time 0;
  - more sway at the tip than at the base, and the waves moving in opposite directions;
  - every bubble leaving the circle with alpha 0 before it restarts;
  - "Bubbles leave the motif".
- [x] 3.2 Add `KelpMotif`: a `Canvas` with the frame loop, the two-color bubbles and no semantics (design D3), and the still frame at animator scale 0 (design D5). Verify with Compose tests:
  - "Screen reader": no semantics node;
  - "Animations removed": no frames requested at scale 0.

## 4. Where the motif moves (`app`)

- [x] 4.1 Show `KelpMotif` on the login screen, above an empty shopping list that may be changed, and in `AppSection` (design D4), with the size rule for small screens. Verify with Robolectric:
  - "Login", "Empty shopping list", "First item added" and "Read-only empty list";
  - the motif in the app section;
  - no motif on a list with items.

  Lint finds no hard-coded text and no unused resource.
- [x] 4.2 Check the three screens in light and dark theme, in German and English, and on a small screen.

  Result (2026-12-03): the login screen, the empty shopping list and the app section, rendered with Robolectric's native graphics in English and German, light and dark, at 411 × 891 dp and 320 × 568 dp; the login screen also on the Android 16 emulator. The motif stands above the wordmark or the text, the wordmark is deep green on light and light green on dark surfaces, the German texts wrap cleanly, and on the small screen the login motif shrinks by the size rule without overlapping anything.

## 5. Wordmark (`app`)

- [x] 5.1 Convert `kom·bu` (Gentium Book Plus Bold) and `/ˈkɔm.bu/` (Regular) to outlines, and store them as `wordmark.xml` and `wordmark_start.xml` with the license comment of design D9. Name the font and its license in the README.
- [x] 5.2 Add `Wordmark`, show it below the motif on the login screen and in the app section, and set the branding image in `values-v31/themes.xml` (design D9). Verify with Robolectric:
  - "Login" and "Screen reader" of "Wordmark", and the wordmark in the app section;
  - "Dark theme": the light tint in dark theme;
  - on SDK 34, that the start-screen theme resolves the branding image.

  Check "Start screen" of "Wordmark" by hand with 2.4.

## 6. Verification

- [x] 6.1 Run `./gradlew build` and `openspec validate app-icon --strict`, push, and confirm that CI is green.
- [x] 6.2 Install the debug build on the maintainer's phone (only on their request) and check the icon on the home screen, the start screen and the wordmark.

  Result (2026-12-03, Pixel 8 with Android 16, release `0.2.0-dev.5` and then the debug build with the fix below, on the maintainer's request; recorded with `screenrecord`):
  - The launcher shows the icon in its round mask, both fronds inside and the waves filling the lower edge.
  - "Cold start, ready early": Kombu was ready after under 0.2 s (0.5 s for the debug build); the start screen played the whole animation with the wordmark at the bottom and faded out about 1.5 s after the launch, at animator scale 2 about 3 s after it, with no frame of Kombu's own screen in between.
  - The fade left the motif opaque over the first screen until the start screen was removed, about 0.1 s at scale 1 and 0.3 s at scale 2: Android draws the animated icon in a `SurfaceView`, whose surface takes only its own alpha. `fadeOut` now fades every `SurfaceView` of the start screen along (`StartScreenFadeTest`); on the phone the motif then faded with the background at both scales.

## Workflow follow-up

- Archive the change after the project's review requirements are satisfied.
