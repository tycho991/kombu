# app-icon Specification

## Purpose

Gives Kombu its own look on the home screen and at start: the launcher icon with its kelp motif, an animated start screen, and the slowly moving motif in places of the app where the user lingers.

## Requirements

### Requirement: Launcher icon
The launcher icon SHALL be an adaptive icon showing two kelp fronds, pointed at both ends, above two translucent waves, in light greens on deep green. The fronds SHALL lie within the safe zone of the adaptive icon, so that no launcher mask cuts them; the waves SHALL reach across the whole icon, like the surface of the sea, so that every mask cuts them alike. A monochrome layer SHALL show the same motif in one color for themed icons.

#### Scenario: Round mask
- **WHEN** a launcher shows Kombu's icon in a circle
- **THEN** both fronds are fully visible, with their tips inside the circle, and both waves run from edge to edge

#### Scenario: Themed icons
- **WHEN** the user turns on themed icons on Android 13 or later
- **THEN** the launcher shows the motif in the theme's color, with the waves still telling apart from the fronds

### Requirement: Start screen
When Kombu starts and its window is new, it SHALL show a start screen in the deep green of the icon with the motif. On Android 12 and later the motif SHALL be animated: the waves rise, the fronds grow out of them, the small one after the large one, and a bubble rises, all within one and a half seconds at Android's normal animation speed. On Android 10 and 11 the start screen SHALL show the still motif.

#### Scenario: Android 14
- **WHEN** the user starts Kombu on Android 14
- **THEN** a deep green screen shows the waves rising and the fronds growing out of them, and Kombu's first screen follows

#### Scenario: Android 10
- **WHEN** the user starts Kombu on Android 10
- **THEN** the same deep green screen shows the still motif

### Requirement: The animation on a cold start
On a cold start, when Kombu's process was not running, the start screen SHALL stay until its animation has finished, also when Kombu is ready earlier, and SHALL end as soon as Kombu is ready after that. On any other start, while Kombu's process is still running, the start screen SHALL end as soon as Kombu can show its first screen, also in the middle of the animation. Without an animation (Android 10 and 11, or animations turned off), no start SHALL wait for one.

#### Scenario: Cold start, ready early
- **WHEN** Kombu's process was not running, the user starts Kombu on Android 14, and Kombu is ready after 0.6 seconds
- **THEN** the animation plays to its end, and the first screen appears after it, about one and a half seconds after the start

#### Scenario: Cold start, ready late
- **WHEN** Kombu's process was not running and Kombu is ready only after 2 seconds
- **THEN** the first screen appears as soon as Kombu is ready, with no further wait

#### Scenario: Cold start at a slower animation speed
- **WHEN** the animator duration scale in Android's developer options is 2, Kombu's process was not running, and Kombu is ready after 0.6 seconds
- **THEN** the start screen stays until the animation, played at half speed, has finished, about three seconds after the start

#### Scenario: Process still running
- **WHEN** the user left Kombu with the back gesture, its process is still running, and the user starts it again
- **THEN** if Android shows the start screen at all, it ends as soon as Kombu is ready, without waiting for the animation

#### Scenario: Cold start on Android 10
- **WHEN** Kombu's process was not running and the user starts it on Android 10
- **THEN** the still start screen ends as soon as Kombu is ready

### Requirement: Starts after a start in the background
A start after a receiver or worker of Kombu started its process SHALL NOT count as a cold start. A start a few seconds after Android started the process for another reason MAY count as one; it SHALL then wait at most the rest of the one-second animation. A cold start in the same moment as a receiver or worker that runs before Kombu's first screen MAY count as a start in the background; its start screen then ends as soon as Kombu is ready.

#### Scenario: Timer notification
- **WHEN** a cooking timer ends while Kombu's process is not running, its alarm starts the process, and the user taps the timer's notification
- **THEN** the start screen ends as soon as Kombu is ready, without waiting for the animation

#### Scenario: After an update
- **WHEN** Kombu has just been updated, its update receiver ran, and the user opens it
- **THEN** the start screen ends as soon as Kombu is ready

### Requirement: Motif in motion
Kombu SHALL show the motif in a slow, seamless loop: the fronds sway as in a current, more at the tip than at the base, the small one behind the large one; the two waves move in opposite directions; air bubbles of different sizes rise at different speeds from the waves, leave the motif at its top and fade out above it. The loop SHALL have no visible start or end. The motif SHALL be decorative: screen readers SHALL skip it.

#### Scenario: Bubbles leave the motif
- **WHEN** the motif has been shown for ten seconds
- **THEN** several bubbles have risen past the top of the motif and faded out above it

#### Scenario: Screen reader
- **WHEN** a screen reader user moves through a screen with the motif
- **THEN** the motif is not announced

### Requirement: Where the motif moves
Kombu SHALL show the moving motif above the form of the login screen, above the text of an empty shopping list that the user may change, and at the top of the "App" section of the settings screen. It SHALL NOT show it on any other screen, nor on an empty list that can only be read. It SHALL move only while it is visible.

#### Scenario: Empty shopping list
- **WHEN** the user opens a shopping list with no open and no done items
- **THEN** the moving motif is shown above the text that the list is empty

#### Scenario: First item added
- **WHEN** the user adds the first item to that list
- **THEN** the motif is gone and the item is shown

#### Scenario: Read-only empty list
- **WHEN** the user opens an empty list shared read-only
- **THEN** the list shows its text without the motif

#### Scenario: Login
- **WHEN** the user opens Kombu for the first time
- **THEN** the login screen shows the moving motif above the server address field

### Requirement: Reduced motion
When the user has turned off animations in Android's settings, Kombu SHALL show the still motif on the start screen and in the app, and SHALL NOT move it.

#### Scenario: Animations removed
- **WHEN** "Remove animations" is on and the user opens an empty shopping list
- **THEN** the motif is shown still, with the fronds upright and no bubbles moving

### Requirement: Wordmark
Kombu SHALL show a wordmark below the motif: the name with its syllables, `kom·bu`, and below it the pronunciation `/ˈkɔm.bu/`, as one picture that is the same in every app language. It SHALL appear below the motif on the login screen and in the "App" section, and at the bottom of the start screen on Android 12 and later. It SHALL be deep green on light surfaces and light green on dark and deep green ones. Screen readers SHALL read it as the app name from the string resources.

#### Scenario: Login
- **WHEN** the user opens the login screen
- **THEN** `kom·bu` and `/ˈkɔm.bu/` stand below the moving motif

#### Scenario: Dark theme
- **WHEN** the device uses the dark theme and the user opens the "App" section
- **THEN** the wordmark is light green on the dark surface

#### Scenario: Start screen
- **WHEN** the user starts Kombu on Android 14
- **THEN** the wordmark stands at the bottom of the deep green start screen in light green

#### Scenario: Screen reader
- **WHEN** a screen reader reaches the wordmark
- **THEN** it reads "Kombu"
