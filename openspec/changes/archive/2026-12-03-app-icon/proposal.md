# Proposal

## Why

Kombu's launcher icon shows two blunt kelp fronds and nothing else, and the app starts on a plain system start screen. The maintainer chose a refined motif from a set of sketches: two fronds that are pointed at both ends, above two waves ("E4·S"). It should also come alive. On start, the fronds grow out of the waves. Where the user lingers, the motif moves slowly, as if in a sea current: the fronds sway, the waves move, and air bubbles rise out of the motif.

## What Changes

- **New launcher icon:** the adaptive icon shows the new motif, two fronds pointed at both ends above two translucent waves, on the existing deep green. The monochrome layer for themed icons (Android 13+) shows the same motif in one color.
- **Start screen:** Kombu gets its own start screen in the icon's green with the motif.
  - On Android 12 and later it is animated and finishes within one and a half seconds: the waves rise, the fronds grow out of them, the small one slightly after the large one, and a first bubble rises.
  - On Android 10 and 11 the start screen shows the motif without motion.
  - On a cold start, when Kombu's process was not running, the animation plays to its end, even if Kombu is ready earlier. That adds at most the rest of one and a half seconds to a cold start; many cold starts take about a second anyway.
  - When the process is still running, the start screen ends as soon as Kombu is ready, so returning to Kombu is never slower.
- **The moving motif in the app:** a slow, seamless loop in which the fronds sway in a current (more at the tip than at the base, the small one slightly behind), the two waves move against each other, and air bubbles of different sizes rise at different speeds, out of the motif and above it, where they fade. It is shown in three places where the user lingers:
  - above the form on the login screen;
  - above the text of an empty shopping list that the user may change (not on a read-only one);
  - at the top of the "App" section of the account screen.
- **A wordmark below the motif:** the name as in a dictionary entry, `kom·bu`, with its pronunciation `/ˈkɔm.bu/` below it, in Gentium Book Plus (the maintainer's choice from six sketches). It is one picture for every app language. It stands below the motif on the login screen and in the "App" section, and at the bottom of the start screen on Android 12 and later; Android has no place for it on the start screen of Android 10 and 11.
- **Less motion when asked for:** with Android's "Remove animations" turned on, the start screen and the motif in the app show the still motif.

Out of scope:

- An intro screen of its own after the start screen; it would delay every start (the maintainer's decision).
- Moving the launcher icon on the home screen. Android does not allow it; any parallax comes from the launcher.
- A new app name, new colors in the app's theme, or a store listing graphic. The F-Droid and Google Play graphics come with the store choice.
- The empty recipe list, which keeps its text and progress as they are.

Fixed decisions and design rules this relies on:

- Android only, Kotlin and Jetpack Compose, minSdk 29; no Google Play Services.
- R5, No user-visible text in code: the motif is decorative and has no text; screen readers skip it. The wordmark is a picture of the name, not text, and is the same in every language; screen readers read it as the app name from the existing string resource `app_name`.
- R6, Own identity: the motif is Kombu's own drawing. It uses no symbol, graphic or color set of another app.

## Capabilities

### New Capabilities

- `app-icon`: the launcher icon, the start screen, the animated motif in the app and the wordmark, including how they respect reduced motion.

### Modified Capabilities

None. The login screen, the shopping list and the account screen only gain a decorative element; none of their requirements change.

## Impact

- **`app`:**
  - new vector drawables for the launcher icon and its monochrome layer, and for the still start-screen icon;
  - an animated vector drawable for the start screen on Android 12+;
  - the window theme (`Theme.Kombu`) gets a start-screen theme, and `MainActivity` installs it;
  - a new Compose element `KelpMotif` with its motion as a pure function of time;
  - the login screen, the empty shopping list and `AppSection` show the motif;
  - tests for the motion, the drawables and the three screens.
- **Font:** the wordmark is set in Gentium Book Plus (SIL Open Font License 1.1, compatible with GPL-3.0-or-later) and converted to vector paths, so the app ships no font file. The license is named next to the drawable and in the README.
- **New dependency:** `androidx.core:core-splashscreen`, the AndroidX start-screen library, to give Android 10 and 11 the same start screen as Android 12+. It is licensed Apache-2.0, which is compatible with GPL-3.0-or-later. It comes from Google's Maven repository and does not use Google Play Services; `checkForbiddenDependencies` keeps checking that.
- The quality gates stay as they are.
- **Overlap with `shopping-list-layout`:** both changes touch the empty shopping list. They do not conflict: this change adds the motif above the text, that change moves the input field. Whichever lands second keeps both.
