# Design

## Context

See proposal.md for why. The state this design builds on:

- **Launcher icon:** `mipmap-anydpi/ic_launcher.xml` is an adaptive icon with a background color (`ic_launcher_background`, `#1F4D3A`), a foreground (`ic_launcher_foreground.xml`: two blunt fronds in `#E6F2EA` and `#9CCBB0`) and a monochrome layer (`ic_launcher_monochrome.xml`). All are vector drawables on the 108 × 108 adaptive-icon grid. With minSdk 29 there are no bitmap icons.
- **Start:** `Theme.Kombu` is a bare window theme (`android:Theme.Material.Light.NoActionBar`). `MainActivity.onCreate` calls `enableEdgeToEdge()` and `setContent`. Android 12+ shows its default start screen with the launcher icon; Android 10 and 11 show the window background.
- **Screens that get the motif:**
  - `LoginScreen`: a scrolling column with the title, then the address form;
  - the shopping list's `Items`: prints `shopping_empty` when there are no open and no done items;
  - `AppSection` in the account screen: channel and automatic-update settings.
- **Tests:** Robolectric and Compose UI tests in `app/src/test`. The app module has its own coverage threshold in the code-quality spec.
- **Sketches:** the motif and its motions were agreed on a design canvas. The path data in this design comes from those sketches.

## Goals / Non-Goals

**Goals:**

- One geometry for the motif, used by the launcher icon, the start screen and the moving motif, with a test that keeps them equal.
- The motion is a pure function of time, so it can be tested on the JVM without frames or a device.
- A start while Kombu's process is running is never slower than today; a cold start waits at most for the rest of the animation of one and a half seconds.

**Non-Goals:**

- A general animation framework, or Lottie and similar libraries.
- Using the motif as a loading indicator. It does not stand for progress.

## Decisions

### D1 One geometry, written once in Kotlin and once in XML

The motif on the 108 grid (the visible area of an adaptive icon is the middle 72 × 72, the safe zone the middle 66 × 66):

| Part | Path | Color |
|---|---|---|
| large frond | `M58,24 C66,32 70,44 65,55 C61,63 63,72 64,84 C58,74 54,65 57,56 C61,46 61,35 58,24 Z` | `#E6F2EA` |
| small frond | `M42,38 C49,45 51,54 47,61 C44,67 46,73 47,82 C42,74 39,67 42,61 C45,55 46,47 42,38 Z` | `#9CCBB0` |
| back wave | `M-18,70 C-6,64 4,76 18,70 C30,64 40,76 54,70 C68,64 78,76 90,70 C102,64 112,76 126,70 V108 H-18 Z` | `#9CCBB0` at 40 % |
| front wave | `M-18,77 C-6,72 4,82 18,77 C30,72 40,82 54,77 C68,72 78,82 90,77 C102,72 112,82 126,77 V108 H-18 Z` | `#9CCBB0` at 75 % |

The fronds lie inside the 66 × 66 safe zone. The waves run one wave period (36 units) beyond the 108 grid on each side and down to its bottom: the viewport cuts them, a launcher's parallax never shows their end, and the moving motif can shift them by a whole period without an edge showing.

The curves may be refined during implementation, for example to make the fronds a little wider at 48 dp. The table is then updated with them.

- **XML:** the paths live in the drawables (`ic_launcher_foreground`, `ic_launcher_monochrome`, `splash_icon_animated`).
- **Compose:** `KelpGeometry`, an internal Kotlin object in the app, holds the same strings, the colors and the wave period (36 units). The moving motif uses the same wave paths as the drawables.
- **Guard:** a JVM test (`KelpGeometryTest`) reads the drawable XML files and checks that every `pathData` equals the matching `KelpGeometry` string. The icon and the motif therefore cannot drift apart.
- **Monochrome layer:** it uses the same paths. The waves keep their alpha, so a themed icon still shows them lighter than the fronds.

Alternatives considered:

- Loading the vector drawable as an `ImageVector` and animating its groups. Compose cannot address the parts of a loaded `ImageVector` separately; parsing the paths ourselves is simpler.
- Generating the XML from Kotlin at build time. That is a build step for four files; the test is enough.

### D2 The start screen with `core-splashscreen`

`androidx.core:core-splashscreen` (Apache-2.0) gives Android 10 and 11 the start-screen API of Android 12. It needs these pieces:

- **Theme:** a new `Theme.Kombu.Starting` with parent `Theme.SplashScreen`. It sets `windowSplashScreenBackground` to `@color/ic_launcher_background`, `windowSplashScreenAnimatedIcon` to `@drawable/ic_launcher_foreground` (`@drawable/splash_icon_animated` from Android 12), `windowSplashScreenAnimationDuration` to 1500, and `postSplashScreenTheme` to `@style/Theme.Kombu`. The manifest gives it to `MainActivity`.
- **Activity:** `MainActivity.onCreate` calls `installSplashScreen()` before `super.onCreate`. How long the start screen stays is decided in D8.
- **Icon per Android version:** `values/themes.xml` gives the start screen the launcher foreground, the still motif. `values-v31/themes.xml` gives it `splash_icon_animated.xml`, an `animated-vector` with the start animation. Android 10 and 11 would otherwise draw the animation's first frame, in which the fronds have no height yet.
- **Size:** the start screen draws an icon without its own background at 288 dp and shows the middle 192 dp. That is the same two thirds as the adaptive icon, so the 108 viewport fits unchanged. Because the background is the icon's green, the round cut is invisible.

The start animation (design canvas "E4 animiert", variant 1, with one bubble of variant 5):

| Time | What moves |
|---|---|
| 0–825 ms | both waves rise by 14 units and fade in |
| 0–1200 ms | the large frond grows from its base (`scaleY` 0 → 1.05 → 1) |
| 195–1410 ms | the small frond does the same |
| 525–1500 ms | one bubble rises 30 units from the front wave and fades out |

The first version played all of this within 1000 ms. On the maintainer's wish it was stretched by 1.5 times, with every time and pause in the same proportion. Android recommends at most 1000 ms for an animated start-screen icon. That a device plays the longer animation to its end is checked by hand (task 2.4); the wait stays limited to cold starts (D8). `StartScreenThemeTest` checks that the theme's duration and the end of the last animator equal `START_ANIMATION_MILLIS`.

Alternatives considered:

- Only the Android 12 API, without the library. Android 10 and 11 would then show a white window before the first screen, which looks broken next to the green start screen.
- `setKeepOnScreenCondition` for every start, to let the animation finish. It would make a return to a running Kombu up to one and a half seconds slower; D8 waits on cold starts only.

### D3 `KelpMotif`: motion as a pure function of time

`kelpFrame(timeMillis: Long): KelpFrame` is an internal pure function. It returns:

- the sway of each frond (skew and rotation about its base);
- the offset of each wave (horizontal, plus a small vertical rise and fall);
- for each of five bubbles, its position, radius and alpha.

All motions are periodic. The bubbles use different periods, so the pattern rarely repeats:

| Motion | Period |
|---|---|
| large frond | 10.4 s (there and back) |
| small frond | 10.4 s, 1.3 s behind |
| back wave | 10 s per wave period, to the left |
| front wave | 7 s per wave period, to the right |
| waves up and down | 8 s and 6.4 s |
| bubbles | 6, 7.5, 5.2, 8 and 6.6 s from the bottom to above the top, with a side wobble of 3.2 and 4.2 s |

The frond sway uses an ease-in-out curve (a cosine), which makes it feel like a current rather than a pendulum. The bubbles rise slightly faster as they go up.

`KelpMotif(modifier)` is a Compose `Canvas`:

- it reads the time from `withInfiniteAnimationFrameMillis` inside a `LaunchedEffect`, so it only gets frames while it is composed and its window is shown. The effect also stops while the motif is scrolled out of view (`onGloballyPositioned` with empty bounds in the window), and the motion goes on where it stopped when it comes back; this is the spec's "moves only while visible". A dialog or sheet in its own window over the motif does not stop it: on the three screens these are short, and the motif costs one small drawing per frame;
- it draws the fronds and waves clipped to a circle in the icon's green;
- it draws each bubble twice: inside the circle in the light green, clipped to the circle, and outside it in the deep green, clipped to the outside. A bubble leaving the motif therefore stays visible on the light screen and fades above it, as the spec's "Bubbles leave the motif" asks;
- the composable reserves 45 % of its circle's height above the circle for the bubbles and draws nothing else there;
- it carries `Modifier.clearAndSetSemantics {}`, so screen readers skip it.

Alternatives considered:

- `rememberInfiniteTransition` with one animation per part. That is fourteen parallel animations, and their state is hard to test; one time value and a pure function are easy.
- An `AnimatedVectorDrawable` in the app as well. It cannot let bubbles leave the circle and change color, and it cannot loop seamlessly with different periods.

### D4 Where the motif goes

- **Login screen:** a 120 dp circle, centered, with the wordmark below it (D9), between the title and the address form. During the browser login, the waiting step keeps both.
- **Empty shopping list:** a 96 dp circle above the empty text, only when there are no open and no done items. With items the list is shown as today.
- **App section:** a 72 dp circle, centered at the top of the section, with the wordmark below it (D9), then the version and the update settings as today.

The motif is not shown on read-only empty lists. Their text says that nothing can be added, and the motif would suggest a welcome that does not fit.

### D5 Reduced motion

`KelpMotif` reads `Settings.Global.ANIMATOR_DURATION_SCALE`, and again whenever its screen is resumed, so a change in the settings takes effect on return. At 0 it draws `stillFrame()` and starts no frame loop: the still motif, fronds upright, no bubbles. On the start screen, the system runs the animated icon with the animator scale. At 0 it is expected to end the animation at once and show its end state, which is the full motif. The animated drawable's own state, before any animation runs, is the full motif: the fronds stand at scale 1 and the animation starts them from 0. A device that does not run it therefore shows the full motif as well. The check by hand (D6) confirms this on Android 14.

Alternatives considered:

- Relying on Compose's `MotionDurationScale`. With scale 0 a frame loop would still run; reading the setting is explicit and avoids drawing for nothing.

### D6 Test strategy

**On the JVM:**

- `KelpGeometryTest`: the XML paths equal the Kotlin geometry (D1); every point of the motif lies inside the 66 × 66 safe zone (spec "Round mask").
- `KelpFrameTest`:
  - the motion is periodic;
  - the fronds are upright at time 0;
  - the sway is larger at the tip than at the base;
  - the waves move in opposite directions;
  - every bubble reaches above the top of the circle and has an alpha of 0 there before it starts again;
  - after ten seconds at least three bubbles have left the circle (spec "Bubbles leave the motif").
- `StartScreenWaitTest`: the wait of D8 for cold and other starts, with and without animation, with a duration of 0, and the 5 s window of a cold start (spec "The animation on a cold start").

**With Robolectric and Compose UI tests:**

- the login screen, the empty shopping list and the app section contain the motif, found by a test tag;
- a list with items, and a read-only empty list, do not contain it;
- the motif has no semantics for screen readers;
- with an animator scale of 0 it requests no frames;
- the theme `Theme.Kombu.Starting` resolves its start-screen attributes on Android 12+ (Robolectric runs SDK 36 here), and its still variant for Android 10 and 11 names the launcher foreground;
- the wordmark is shown below the motif on the login screen and in the app section, and a screen reader reads it as "Kombu";

**By hand, on an emulator with Android 14 and Android 10** (the start screen is drawn by the system and cannot be checked in Robolectric):

- the start screen in both versions, and with "Remove animations";
- a cold start after a force stop against a start while the process runs, on Android 14;
- the wordmark at the bottom of the start screen on Android 14, and in light and dark theme in the app;
- the launcher icon in round and square masks;
- the themed icon on Android 13+.

The coverage threshold of the app module stays as it is. The pure `kelpFrame` and the geometry test carry most of the new lines.

### D7 Failure modes

Nothing here talks to a server; the change works offline as everything else.

- An animated drawable that a device cannot load would fail the start. The still launcher foreground is the start-screen icon below Android 12, and on Android 12+ the AVD uses only `scaleY`, `translateY`, `alpha` and path data, which every Android 12 device supports.
- A slow device that drops frames in `KelpMotif` only shows a less smooth motion. The motion depends on the time, not on a frame count, so it never runs too fast or falls behind.

### D8 The full animation on a cold start only

Android shows the start screen on a cold start (no process) and on a warm start (the process runs, the activity is created anew). It does not show it on a hot start (the activity still exists). The maintainer wants the animation to play fully on a cold start, and not to hold up a start while Kombu is still in memory.

- **Telling the starts apart:** `ProcessStarts` holds a process-wide flag and two signals. First, the time of the first activity against the process's start, on the elapsed-realtime clock, which also counts deep sleep (`SystemClock.elapsedRealtime()`, `Process.getStartElapsedRealtime()`): only an activity within 5 s of the start can be a cold start. Second, the three receivers call `ranInBackground()` first thing in `onReceive`, before any early return, and WorkManager's worker factory (`BackgroundStartWorkerFactory`, set in `workManagerConfiguration`) does so whenever it creates a worker, before the worker runs; if that happens before any activity exists, the process did not start to show one. One atomic state records who came first, so a receiver and the first activity at the same moment cannot both win. So a tap on a timer notification that the alarm receiver posted a moment ago, or "Open" right after an update, is no cold start, nor is a launch in the morning of a process a worker started at night. A process that Android killed and now restores to show Kombu again counts as cold, because the user sees the same long start. What remains is a process that Android starts for another reason within 5 s before a launch, a job whose worker WorkManager has not created yet, or an update broadcast that Android delivers only after the installer's "Open" started Kombu (the order is checked on a device, task 2.4); that start waits for the rest of the animation, at most one and a half seconds, as the spec allows. The other way round, a real cold start counts as a start in the background when a receiver or a due job's worker runs in the same moment as the launch, before the first activity; its animation then ends as soon as Kombu is ready, as the spec allows. This is accepted: such a start is not slower than without the feature. Two other signals were tried and dropped after review: the process's importance in `Application.onCreate` misses launches from the lock screen and on some devices, and the order of the first activity against a message posted in `Application.onCreate` is not guaranteed; Android 14 and later can hold the launch until the application has attached. The JVM tests check the rule with given times and calls; that real launches fall within the window is checked on devices with Android 10, 14 and 15 or later (task 2.4).
- **Cold start on Android 12+ with animations on:** `splashScreen.setOnExitAnimationListener` receives the `SplashScreenViewProvider`. Its `iconAnimationStartMillis`, wall-clock time (`Instant.toEpochMilli()` of the platform's start), and `iconAnimationDurationMillis` say when the animation ends; the wait compares them with `System.currentTimeMillis()`. The listener waits for the rest of that time, if any, with a coroutine on the activity's lifecycle scope, then fades the start screen out over 200 ms and removes it. The animated icon is drawn in a `SurfaceView`, whose surface takes only its own alpha and not that of its parents, so every `SurfaceView` of the start screen fades along; otherwise the motif would stay opaque over the first screen until the removal (found in task 6.2). Kombu's first screen is composed behind it meanwhile, so nothing else waits.
- **Any other start, Android 10 and 11, or animator scale 0:** the listener removes the start screen at once. With no animation, there is nothing to wait for.
- **Animation speed:** Android plays the animated icon at the animator duration scale of its settings (developer options), and `iconAnimationDurationMillis` reports the unscaled length. The wait therefore multiplies the duration by `Settings.Global.ANIMATOR_DURATION_SCALE`: at 0.5 the animation ends after 750 ms, at 2 after 3000 ms.
- **Upper bound:** the wait is never longer than the animation's own duration from its start (1500 ms at the normal speed, D2, times the scale), and a coroutine cancelled with the activity never leaves the start screen on top. Android 13 and later may report a duration of 0, as they no longer read `windowSplashScreenAnimationDuration`; the wait then takes the 1500 ms the animated icon is built for.

The decision is a small pure function, `startScreenWait(coldStart, animated, animationStartMillis, animationDurationMillis, nowMillis, durationScale): Long`, tested on the JVM: no wait for a warm start, for no animation or a scale of 0, for an unknown start and for an animation already over, and the remaining time otherwise at the given scale, never more than 1500 ms times the scale.

Alternatives considered:

- `setKeepOnScreenCondition` with a timer. It holds the start screen as a whole, so Kombu's first screen could not be composed behind it, and it cannot read when the icon's animation started.
- Comparing the time since the process started (`Process.getStartUptimeMillis()`). The animation starts when the start window appears, slightly after that; the provider's start time is exact.

### D9 The wordmark

The wordmark is `kom·bu` in Gentium Book Plus Bold, with `/ˈkɔm.bu/` in Gentium Book Plus Regular below it, centered. It comes from sketch E on the design canvas.

- **A picture, not text:** the two lines are converted to outlines once, with FontTools from the font files of Google Fonts (version 6.101), and stored as a vector drawable, `wordmark.xml`, in black that is tinted where it is used. A comment in the file names the font, its version and the SIL Open Font License 1.1. The README's list of third-party material names the font too. The app ships no font file, and the wordmark looks the same on every device, also where no font with IPA characters is installed.
- **Size and use:** `Wordmark(modifier, tint)` is a Compose `Image` of the drawable, with its height a third of the motif's diameter above it and 8 dp space between them. Its semantics are `contentDescription = stringResource(R.string.app_name)`. The tint is `#1F4D3A` on light surfaces and `#E6F2EA` on dark ones, decided by the luminance of the theme's surface colour (`wordmarkTint`), so that it also fits a dynamic theme.
- **Start screen:** on Android 12 and later, `values-v31/themes.xml` sets `android:windowSplashScreenBrandingImage` to `@drawable/wordmark_start`, the same paths in `#9CCBB0`, at 200 × 80 dp, the size Android allows for it. Android 10 and 11 have no branding image, and `core-splashscreen` does not add one there; the start screen stays without the wordmark (proposal).
- **One language:** the pronunciation is the German one. It is close to the English one (`/ˈkɒm.buː/`), and the maintainer wants one wordmark for every language.

Alternatives considered:

- Rendering the text at run time with a bundled font. It needs a font file in the APK and an IPA-capable font, and the start screen can only show a drawable.
- Drawing the wordmark into the launcher icon. Text at 48 dp cannot be read, and launchers show the app name below the icon anyway.

## Risks / Trade-offs

- [A cold start becomes up to about a second slower when Kombu is ready early] → The maintainer's decision. Warm and hot starts, the usual case while shopping, are not affected, and the wait is never longer than the animation.
- [The animation on a warm start is cut short] → Accepted: the large frond already stands after about 0.9 s, so even a cut-short animation reads as complete. The slow current lives in the app.
- [Thin pointed fronds read weakly at 48 dp] → The curves may be widened during implementation (D1); the check by hand includes the launcher at its real size.
- [The outlines of the wordmark are made by hand once and cannot follow a font update] → They do not need to: a logo stays as it is. The comment in `wordmark.xml` says how they were made, so they can be made again.
- [A new dependency for the start screen] → It is a small AndroidX library from the same source as the existing AndroidX dependencies, and it carries no Play Services.
- [The motif on the login screen pushes the form down on small screens] → The login column already scrolls; on a screen less than 600 dp high the motif shrinks to 80 dp.
- [Battery use of a frame loop] → It runs only while the motif is composed and visible, which on all three screens is a short stay; at animator scale 0 it does not run.

## Migration Plan

Nothing is stored or migrated. Installed copies get the new icon with the update; launchers may need a moment to refresh their icon cache. Going back is reverting the commits.

## Sketches

The motif, its motion and the wordmark were chosen from sketches on a design canvas outside the repository. In order:

1. **Five icon ideas** next to today's icon, all on the deep green: three fronds; one large frond with air bubbles; fronds growing from a bowl; a monogram K whose arms are leaves; and today's fronds above a wave ("E"). E was chosen. Three palettes were tried: deep green as today (kept), sea (`#0F4C5C`, `#E3F4F4`, `#8FC9C9`) and light (`#EAF3EC`, `#1F4D3A`, `#4F8A6B`).
2. **Five variants of E with pointed tips:** pointed, three fronds, leaning, two waves ("E4") and a wave line.
3. **The same five, pointed at both ends** ("·S"). E4·S was chosen: the motif of D1.
4. **Six start animations of E4:** growing; swaying; waves running; rising bubbles; growing and bubbles; and all of it together (1.6 s). The start animation of D2 is growing, with one bubble of the fifth.
5. **E4·S in the current:** the slow loop of D3, on a start screen in the icon's green and as an icon with its own area, in two tempos. "slow" gives the periods of D3; "calm" makes all of them 1.5 times as long and was not chosen.
6. **Six wordmarks:**
   - 昆布 in a Mincho type;
   - コンブ in a rounded type;
   - こんぶ handwritten;
   - "kombu" with a small seal, above the motif;
   - `kom·bu /ˈkɔm.bu/` like a dictionary entry;
   - `[kombɯ]`, the Japanese pronunciation in IPA.

   The dictionary entry was chosen: D9.

The sketches drew the motif with CSS and SVG in a browser. The app draws it with vector drawables and a Compose `Canvas` (D1–D3), so motion and curves may differ slightly.
