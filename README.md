# Kombu

Kombu is an Android household app built around [Nextcloud Cookbook](https://github.com/nextcloud/cookbook). It keeps your recipes where they already live, in your own Nextcloud, and adds what a household needs around them:

- **Recipes and cooking mode** – browse and edit your Cookbook recipes, fully offline, with a step-by-step cooking mode, timers, ingredient check-off and serving scaling.
- **Recipe import** – share a recipe as text from another app (for example an AI assistant) and review it in the editor before saving.
- **Shopping lists** – the Nextcloud task lists you choose, shared with your household, sorted by category in the order of a typical walk through a supermarket with each item marked by its category's symbol, with a quantity per item set by a tap or typed with the name, suggestions from what the household bought before and from a built-in catalog of common items in German and English, a recipe's ingredients added in one go for the servings you cook, and usable offline.
- **Meal plan** – plan breakfast, lunch and dinner for each day in a week view, with a recipe and its servings or as free text, stored in a Nextcloud calendar your household shares, readable in Nextcloud Calendar, and usable offline. The planned recipes of some days go on a shopping list in one go.
- **Household** – chores per room that come due again after their interval, ticked off by whoever did them, with urgency bars, room progress, a starter catalog in German and English, and a view of who did what, stored in a Nextcloud task list your household shares and usable offline.

Kombu has no server of its own. Everything is stored in your Nextcloud and shared with the people in your household through Nextcloud's own sharing, so other apps can keep reading the same data.

## Status

Early development. Kombu signs in to a Nextcloud, keeps a complete offline copy of your Cookbook recipes, and lets you find, read, scale, create, edit and delete them, with a conflict view for changes made in two places. You can cook them step by step with timers, and import recipes shared as text from other apps. These complete the first milestone. The shopping list uses Nextcloud task lists you choose: add and tick off items offline, pick them from suggestions as you type, let them find their aisle by themselves, give them quantities with a tap, see what was bought today, and decide when two people changed the same item. Adding something bought before reopens it instead of filling the list with copies. From a recipe, you put its ingredients on a list in one go, scaled to your servings, with the pantry staples left for you to pick and water left out. The meal plan keeps breakfast, lunch and dinner in a shared Nextcloud calendar: plan a recipe or a free text, move it, change its servings, open the recipe at those servings, plan from the recipe view, and shop for the planned recipes of some days. The household area keeps chores per room in a shared task list: each comes due again after its interval, and ticking it off records who did it. Releases are published on GitHub, and installed copies update themselves from a stable or a dev channel.

Development is spec-driven with [OpenSpec](https://github.com/Fission-AI/OpenSpec). The project context lives in [`openspec/config.yaml`](openspec/config.yaml), and changes appear under [`openspec/changes/`](openspec/changes/).

The first milestone (v1) covers recipes and the cooking mode. The shopping list, the meal plan and the household area are in progress.

## Requirements

- Android 10 (API level 29) or later. Google Play Services are not needed.
- A Nextcloud reachable over HTTPS with a certificate your device trusts. Plain HTTP and self-signed certificates are not supported.
- The Cookbook app installed and enabled in that Nextcloud. Shopping lists are the Nextcloud's task lists (CalDAV), which the Tasks app shows as well. The meal plan is a calendar (CalDAV), which the Calendar app shows as well. The chores are a task list as well.
- A web browser on the device for the login.

## Installing and updates

Kombu is not in an app store yet. Install it from the [releases page](https://github.com/tycho991/kombu/releases): download `kombu-<version>.apk` from the latest release on the phone and open it. Android asks once whether your browser may install apps. Google Play Protect may warn that the app is unknown or even harmful, as it can do for apps from outside Google Play that install their own updates. To install it anyway, open the warning's details and choose to install anyway; the exact labels depend on your phone's language. Play Protect may also offer to send the app to Google for a scan; that is optional. The warning can come back when Kombu installs an update, even though Android itself no longer asks; Kombu cannot prevent it.

After that, Kombu keeps itself up to date. On the account screen, under "App":

- **Channel.** *Stable* gets only approved releases. *Dev* also gets pre-releases with every reviewed state, earlier and with a higher risk of errors. Switching from Dev back to Stable never installs an older version; Kombu waits until a stable release is newer than the one you have.
- **Automatic updates.** On by default. About twice a day, and when the app starts, Kombu looks for a newer release of its channel over Wi‑Fi. It downloads the APK, checks it against the SHA-256 digest GitHub publishes, and installs it while Kombu is not in use: never while one of its screens is open or a cooking timer exists. Your recipes, shopping lists and changes not yet uploaded stay as they are.
- **Check for updates** looks at once, also over mobile data. A ready update can be installed right away with **Install now**.
- **Allow.** Kombu has to be allowed to install apps once. If it is not, the account screen says so and opens the setting.

The first update asks for a confirmation, through a notification. From Android 12 on, later updates install without asking, because Kombu installed the previous one itself. On Android 10 and 11, Android always asks.

**What Kombu sends to GitHub:** to look for an update, Kombu asks GitHub's public API for the latest release of [tycho991/kombu](https://github.com/tycho991/kombu), without any account, and downloads the APK from GitHub when there is one. GitHub sees your IP address, as for any download. Nothing about your Nextcloud, your account or your data is sent. Turn off automatic updates to stop these requests.

## Signing in

1. Enter the address of your Nextcloud, for example `cloud.example.com` or `example.com/nextcloud`. Kombu adds `https://` itself.
2. Kombu checks the server and opens the Nextcloud login page in your browser. Sign in there, including two-factor authentication if your account uses it, and allow access.
3. Return to Kombu. It continues on its own once access is granted.

Kombu never sees your Nextcloud password. Nextcloud creates an app password for Kombu instead, which you find under the name "Kombu" in the security settings of your Nextcloud. Kombu stores it encrypted on the device and leaves it out of backups. Signing out in Kombu removes the app password from your Nextcloud again; if the server cannot be reached at that moment, you can remove it in the security settings yourself.

## Recipes on the device

After signing in, Kombu downloads every recipe of your Cookbook, including its image (full size and thumbnail), and keeps the copy up to date: when the app starts, shortly after a change in Kombu, when you pull a list down or tap "Sync now", and about every hour while a network is available. Reading a recipe never needs the network.

- **What syncs:** every recipe with all its fields, also the ones Kombu does not show yet. Kombu changes only the fields you edit and keeps every other field as it is.
- **Offline changes:** recipes created, changed or deleted in Kombu are stored at once and uploaded on the next sync.
- **Conflicts:** before Kombu uploads a change, it checks whether the recipe changed in your Nextcloud since the last sync. If it did, Kombu uploads nothing and keeps both versions until you decide. Kombu never overwrites a change silently.
- **Images are download-only.** The Cookbook API cannot receive image files, so an image you want for a recipe must be set in the Cookbook web interface (or as an image URL in the recipe).
- **Images follow recipe changes.** Kombu asks the server for a recipe's image when the recipe is new or has changed. An image file placed in a recipe folder without any change to the recipe arrives with its next change.
- **Not synced:** categories and keywords as separate objects (renaming a category), and anything outside the Cookbook app.
- **Signing out** deletes the recipes, shopping lists, chores and meal plan on the device, after telling you how many changes are not uploaded yet. Everything stays in your Nextcloud.

If Nextcloud stops accepting Kombu's app password (for example because you removed it in the security settings), the status light in the title bar turns red, and tapping it offers to sign in again. Signing in again to the same account keeps all recipes and changes on the device.

Kombu supports Cookbook 0.10.3 or newer. The recipe copy is stored in the app's private storage and is left out of backups and device transfers; after a restore, Kombu downloads the recipes again.

## Finding and reading recipes

Kombu opens on the recipe list. A status light in its title bar shows the state of the sync: green when everything is synced, yellow when changes wait or the server cannot be reached, red when something needs you, with turning arrows while a sync runs. Tapping it shows the last sync, the current problem, the waiting changes and the number of recipes, with "Sync now" and, when recipes need attention, a way to them. Pulling the list down syncs as well. The shopping list has the same light.

- **Search** looks at the name, category, keywords and ingredient lines, ignoring case and accents: `creme brulee` finds `Crème brûlée`.
- **Filters** narrow the list to one category or to recipes with all chosen keywords. "Needs attention" shows recipes in conflict and recipes the server refused.
- **Sorting** is by name or by last change; Kombu remembers your choice.
- **Markers** show recipes with changes that are not uploaded yet, conflicts and refused uploads.

The recipe view shows the image and every field the recipe has, with times in your language. If the recipe states its servings, you can change them and the ingredient quantities follow: `200 g Mehl` for 4 servings becomes `300 g Mehl` for 6. Lines without a quantity at their start, such as `Saft von 3 Orangen`, stay as written and are marked "not scaled" while you scale. Quantities with a measuring unit in the steps scale too and are shown in bold: `200 g Mehl unterrühren` becomes `300 g Mehl unterrühren`. Pieces, slices, temperatures and times in a step stay as written. Scaling never changes the stored recipe.

Everything on these screens works without network; only the link to the original recipe opens a browser.

## Editing recipes

The editor changes the name, description, category, keywords, servings, preparation, cooking and total time, ingredient lines and steps. The category comes from the categories your recipes already use, or you type a new one. A comma in the keyword field starts the next keyword, and duplicates are merged.

- **What the editor changes:** only the fields you edited. Everything else stays exactly as stored, including the image, nutrition, tools, the source link and fields Kombu does not know. Saving without changes writes nothing.
- **What it checks:** a name is required and must differ from your other recipes; servings are a whole number of at least 1; times are hours and minutes. A time stored in a form Kombu cannot read stays as it is unless you replace or remove it.
- **Unsaved changes:** leaving the editor with changes asks first. What you typed survives a screen rotation and the system stopping the app.
- **Sync while editing:** if a sync changed a field you also edited, Kombu names the field and lets you keep your value or take the one from Nextcloud. Changes to other fields are kept either way. If the recipe was deleted in Nextcloud meanwhile, you can save your entries as a new recipe.
- **Deleting** asks for confirmation; the next sync deletes the recipe in Nextcloud too.

## Importing recipes

Share a recipe as text from another app, for example an AI assistant, and pick Kombu. The editor opens for a new recipe with the fields filled in from the text, and a note above them asks you to check it. Nothing is stored until you tap "Save"; leaving asks first, as for any new recipe. A recipe shared while you are signed out opens after you sign in.

Kombu reads a **recipe card** in this form, with German or English keys and headings:

```
Lemon Barley Salad

[Servings: 4 · Category: Salad · Keywords: vegetarian, barley · Prep: 15 Min. · Cook: 25 Min. · Total: 40 Min.] A bright salad with chewy barley.

INGREDIENTS
• 200 g pearl barley
• 1000 g water, for cooking

STEPS
1. Cook 200 g pearl barley in 1000 g water, for cooking until tender. ⏱ 25 Min.
2. Drain and let cool.

NOTES
Keeps for two days.
```

- **Metadata line:** the bracket at the start of the description fills servings, category, keywords and the three times. The German keys are `Portionen`, `Kategorie`, `Stichwörter`, `Vorbereitung`, `Zubereitung` and `Gesamt`. Times are written like timers (`45 Sek.`, `30 Min.`, `1h, 30 Min.`) and stored in whole minutes.
- **Ingredients** lose their bullet and are kept as written otherwise.
- **Steps** lose their number. A timer mark such as `⏱ 25 Min.` becomes `(25 Min.)`, so the step reads naturally in the Cookbook web interface and cooking mode offers its timer.
- **Notes** (`NOTES`, `NOTIZEN`) are left out; the editor says so.

To get such cards, tell your assistant to answer with this layout, for example in a project instruction. Kombu does not depend on it, though: from **other text** it takes the first line as the name, bulleted lines or lines starting with a quantity as ingredients, numbered lines as steps, and the servings from phrases such as `für 4 Personen` or `serves 4`. The editor tells you when it found no servings or little at all.

## Cooking mode

Tap "Cook" in the recipe view to cook step by step. Cooking mode keeps the screen on and starts on an overview with the servings you chose, the ingredients to tick off and the list of steps. Each step then has its own page in large type:

- **Moving around:** swipe sideways or use "Next step" and "Back". The bar at the top has one segment per step; tap a segment to jump there. Swipe down on a step to return to the overview, which offers to continue where you were.
- **Ticking off:** ingredients you tick stay ticked while you cook, also when you change the servings or rotate the phone. Leaving cooking mode starts the next session fresh.
- **Timers:** every duration in a step's text gets a timer button, such as `5 Minuten`, `1,5 Std.`, `1 Std. 30 Min.` or `eine halbe Stunde`. A range such as `10–15 Min.` starts with 10 minutes and offers the remaining 5 when it ends. Several timers can run at once; a bar on every page shows them with pause, +1 min and cancel.
- **Timers outside the app:** a running timer keeps going when you leave Kombu or lock the phone, with its remaining time in a notification that opens the step. When it ends, the phone rings with the alarm tone until you dismiss it. Kombu asks for the notification permission when you start the first timer; without it, timers ring only while cooking mode is open.
- **Limits:** timers do not survive a restart of the phone. Some vendors' battery savers delay alarms or hide notifications; if a timer rings late, exempt Kombu from battery optimisation.

## Meal plan

The area "Plan" shows one week at a time, starting on the first day of the week of your language, with today marked. Each day has its all-day events, then breakfast, lunch and dinner with their meals. Arrows, a sideways swipe and "Today" change the week, from eight weeks back to half a year ahead. The plan has the same status light as the recipes and pulls down to sync.

- **The plan calendar.** On first opening, Kombu explains the plan and lets you choose one of your Nextcloud calendars or create a new one. Share that calendar with your household in Nextcloud, and everyone sees and changes the same plan, in Kombu and in Nextcloud Calendar. A calendar shared read-only can be viewed but not changed. A separate calendar for the plan works best: every event of the chosen calendar shows as a meal.
- **Planning.** Tap a meal slot to plan a recipe found by name, with its servings preset and adjustable, or any free text. Tap a meal to change its servings, rename a free-text meal, move it to another day or slot, open its recipe at the meal's servings, or remove it with undo. All of this works offline and is uploaded with the next sync.
- **From the recipe view.** "Plan this recipe" asks for a day and a slot and plans the recipe with the servings the view shows.
- **Shopping.** "Add to shopping list" in the plan's menu asks for the days, from today to the end of the shown week by default. The sheet lists the ingredients of the planned recipes, each scaled to its meal's servings and added up by name, and names the meals left out because they have no recipe on the device.
- **Meal times.** New meals are planned at 08:00, 12:30 and 18:30 for 30 minutes. The owner of the plan calendar can change these times in "Meal times"; Kombu writes them as one line into the calendar's description, such as `Kombu meal times: 08:00, 12:30, 18:30`, so that everyone in the household uses the same times. The rest of the description stays as it is. Events with other times, for example from another app, show in the nearest slot and keep their times until you move them.
- **In the calendar.** Each meal is an event titled with its meal. A recipe meal links to the recipe in the Cookbook web interface. The servings are a readable line in the description, such as `4 servings` or `4 Portionen`, and the property `X-KOMBU-SERVINGS`; when the two disagree, for example after editing the line by hand, the property wins. Repeating events show on each of their days, marked as repeating, but Kombu does not change them.
- **Conflicts.** A meal changed in Kombu and elsewhere in different ways is marked in the week. Tapping it shows both versions of the title, day and slot, servings and recipe, with "Keep mine" and "Take the server's".

## Household

The area "Household" shows the rooms of your chore list by name, each with its number of due chores and a progress bar. A room opens to its chores, the most urgent first, each with a bar that fills until the chore is due again and its level: fine, soon, due or overdue. The area has the same status light as the other areas and pulls down to sync.

- **The chore list.** On first opening, Kombu explains the chores and lets you choose one of your Nextcloud task lists or create one. Share it with your household in Nextcloud. A list used for shopping cannot be the chore list, and the chore list does not appear among the shopping lists. A list shared read-only shows the chores but cannot be changed. "Choose chore list" in the area's menu changes the list.
- **Chores.** Type a name in the field at the bottom: Kombu suggests chores from its starter catalog. The chore sheet sets the name, the room, how often (days, weeks or months), the effort (light, medium or heavy) and when it is next due. Tap a chore to change or delete it, and the pencil in a room to rename the room. An empty list offers to start with the catalog chores of the rooms you choose; they start due half an interval from today, so that not all of them come due at once.
- **Ticking off.** The tick records that you did the chore now and makes it due again one interval from today. For a few seconds you can undo it. A task without an interval, for example from another app, is a one-off task: ticking it off completes it.
- **Who did what.** The person icon in the top bar shows how the chores of the last 28 days were shared: each person's completions and their share of the effort, light counting once, medium twice and heavy three times. Chores ticked off in other apps count together as "Other apps".
- **In the task list.** Each chore is an open task with its room as the category and its next due date, so Nextcloud Tasks shows when it is due. Each completion is a completed task named like the chore. Kombu deletes completions older than a year. A chore ticked off in another app is opened again by Kombu, due one interval later, and its completion counts for "Other apps".
- **Conflicts.** A chore changed in Kombu and elsewhere in different ways is marked in its room. Tapping it shows both versions with their room, interval, effort and due date, with "Keep mine" and "Take the server's".

## Conflicts

A recipe changed in Kombu and in Nextcloud before they synced is a conflict; so is a recipe changed on one side and deleted on the other. Kombu overwrites neither version. Open the recipe and tap "Resolve" to see the conflict view: it lists each differing field with the value in Kombu and in Nextcloud, or shows the version that still exists. You keep one whole version, and Kombu says what the choice discards before applying it. To combine both, keep one version and edit it afterwards. A recipe in conflict cannot be edited or deleted until it is resolved.

## Reporting bugs and wishes

Kombu can send a bug or a wish from the app straight to the [issues of its repository](https://github.com/tycho991/kombu/issues). The reporter is **off by default**. Turn on "Report bugs and wishes" on the account screen, under "App"; a small button then appears at the right edge of every screen.

- **Writing a report.** The button opens a sheet with the kind (bug or wish), a title and a description of up to 10 000 characters. Two checkboxes add the app state and the error log; both are on for a bug and off for a wish, and you can change them. The draft stays on the phone while you write, also when you close the sheet or Kombu, until you send or discard it.
- **Preview.** Before anything is sent, Kombu shows the complete text of the issue exactly as it will appear on GitHub. Issues on GitHub are public: anyone can read them.
- **GitHub account.** Sending needs a GitHub account. The first time, Kombu shows a short code, copies it and opens GitHub, where you enter it and allow Kombu. Kombu never sees your GitHub password. Its access is limited to creating issues in this one repository, and the issue is created under your name. Kombu keeps the sign-in encrypted on the phone and leaves it out of backups. "Sign out of GitHub" on the account screen removes it from the phone; to revoke Kombu's access on GitHub as well, open [your authorized GitHub Apps](https://github.com/settings/apps/authorizations).
- **After a crash.** When the reporter is on and Kombu ended unexpectedly, the next start asks once whether you want to report it. You still see the report before it is sent.
- **When sending fails,** Kombu says why and keeps the draft. It never retries in the background; you choose when to try again.

**What a report contains:** your title and description, and, if you include them,

- the app state: Kombu's version, channel and build type, the Android version and API level, the device's manufacturer and model as the system names them, the app language, the screen you started the report on, whether a Nextcloud account is signed in, and for recipes, shopping, meal plan and household how the last sync ended, when, and how many changes and conflicts are waiting;
- the error log: the last errors on the phone (at most 50), each with its time, its area, the kind of problem or the class names of the exception, and the places in Kombu's own code it passed through.

**What a report never contains:** the address of your Nextcloud, account or user names, passwords or tokens, the names of recipes, lists, items, meals, rooms or chores, error messages or any text from a server. The app state and the error log have no field that could hold them. Only what you write yourself in the title and the description is up to you.

The error log is kept on the phone only, outside backups, and is sent nowhere unless you include it in a report. Builds without a configured GitHub App, such as forks, have no reporter at all; see [CONTRIBUTING.md](CONTRIBUTING.md) to set one up.

## Building

You need a JDK 21 and the Android SDK. No IDE is required.

1. **JDK.** With [mise](https://mise.jdx.dev/), run `mise install` in the repository; it installs the pinned Temurin JDK 21 and the OpenSpec CLI from [`mise.toml`](mise.toml). Any other JDK 21 works as well.
2. **Android SDK.** Install the [command-line tools](https://developer.android.com/studio#command-line-tools-only) outside the repository, then accept the licenses and install the platform tools:

   ```sh
   sdkmanager --licenses
   sdkmanager "platform-tools" "platforms;android-37.0"
   ```

   Point the build to the SDK with the `ANDROID_HOME` environment variable or a `local.properties` file containing `sdk.dir=/path/to/sdk`. `local.properties` is git-ignored.
3. **Build and check.**

   ```sh
   ./gradlew build
   ```

   This compiles everything, runs all tests and all quality gates, and produces a debug APK under `app/build/outputs/apk/debug/`. [`CONTRIBUTING.md`](CONTRIBUTING.md) explains the gates and the other commands.

### Signed release APK

Published releases are built and signed by GitHub Actions (see [Releases](CONTRIBUTING.md#releases) in CONTRIBUTING.md). For a signed build on your own machine, the release build is signed only if a `keystore.properties` file exists in the repository root. Without it, `./gradlew :app:assembleRelease` produces an unsigned APK and says so.

Create a keystore once and keep it **outside** the repository, together with a backup somewhere other than this machine. An app can only be updated with the key it was first signed with: if the key is lost, no installed copy can be updated any more.

```sh
keytool -genkeypair -keystore ~/keys/kombu-release.jks -storetype PKCS12 \
  -alias kombu -keyalg RSA -keysize 4096 -validity 10000
```

Then create `keystore.properties` in the repository root:

```properties
storeFile=/home/you/keys/kombu-release.jks
storePassword=...
keyAlias=kombu
keyPassword=...
```

`keystore.properties`, `*.jks` and `*.keystore` are git-ignored. Never commit them. The signed APK is written to `app/build/outputs/apk/release/app-release.apk`.

The version comes from the Gradle property `kombu.version`, for example `./gradlew :app:assembleRelease -Pkombu.version=1.2.3` or `-Pkombu.version=1.3.0-dev.2`. Without it, the build is the development version `0.0.0-dev`, which every release replaces.

## Language

The app is developed in English with German as the first translation. Further translations are welcome later on.

## License

Kombu is free software, licensed under the [GNU General Public License v3.0 or later](LICENSE).

The ingredient parser contains a Kotlin port of [parse-ingredients](https://github.com/magrinj/parse-ingredients) by Jérémy Magrin, used under the MIT License; see [ingredient-parser/NOTICE](ingredient-parser/NOTICE).

The wordmark is set in [Gentium Book Plus](https://software.sil.org/gentium/) by SIL International, used under the SIL Open Font License 1.1 and stored as outlines; the app contains no font file.

Kombu is an independent project and is not affiliated with or endorsed by Nextcloud GmbH. Nextcloud is a registered trademark of Nextcloud GmbH.
