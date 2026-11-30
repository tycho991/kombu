# Tasks

## 1. Data (`data`)

- [x] 1.1 Add `ShoppingItem` and `TaskRepository.items(listId)`, mapped from the extracted columns without parsing (design D2). Verify with Robolectric that every state, the categories, `completed`, `completedAt` and the conflict and upload markers come through, and that deleted and unreadable rows stay out.
- [x] 1.2 Add `ShoppingPreferences` (DataStore file `shopping`) with `lastArea` and `lastListId` (design D1). Exclude the file from backups and device transfers, and extend `BackupRulesTest`. Verify the defaults, storing both values, and the fallback for an unreadable file.

## 2. Navigation (`app`)

- [x] 2.1 Add `Route.ShoppingList`, the navigation bar for the two area roots, and the start area from `ShoppingPreferences` read in `MainViewModel` (design D1). Extend `KombuDependencies` (design D8). Add the string resources in English and German. Verify "Back to the shopping list", "Cooking without the bar" and "Shopping used last" (recipe-browsing), and that app links still open their routes.

## 3. Shopping list screens (`app`)

- [x] 3.1 Implement "Manage lists" (design D4): choose, create, stop using with the confirmation dialog, shared and read-only labels, gone lists, offline notice. Verify "Choosing a shared list", "Creating a list", "Managing offline" and "List with pending changes" against a fake `TaskListsApi`.
- [x] 3.2 Implement the shopping list (design D2, D3, D7): title menu, remembered list, empty states, groups by category, the input field with the duplicate check, ticking off, the 24-hour "Done" section, and the status line with "Sync now". Every edit calls `afterLocalChange()`. Verify:
  - "Two lists", "No list yet", "Groups" and "Item added elsewhere";
  - "Several items in a row", "Already on the list", "In the supermarket", "Ticked off by mistake" and "Last week's shopping";
  - "Offline in the supermarket" and "Back online".
- [x] 3.3 Implement the item details (design D3): rename, category with the categories in use or a new one, delete with undo. Implement the read-only, gone and refused states (design D5). Verify "Giving a category", "Deleting with undo", "Shared read-only" and "List no longer shared", and the "Not uploaded" marker.
- [x] 3.4 Implement the item conflict view (design D6) for both-changed and deletion conflicts, including a resolution refused because the server moved. Verify "Renamed on both sides" and "Taking the server's".
- [x] 3.5 Check every new screen in German (`@Config(qualifiers = "de")`) and that lint finds no hard-coded text or unused resource. Update the README's feature list and `CONTRIBUTING.md` where commands or setup changed.

## 4. Verification

- [x] 4.1 Run `./gradlew check` and `openspec validate shopping-list --strict`, push, and confirm that CI is green.
- [x] 4.2 Emulator check against a throwaway Nextcloud 31 behind HTTPS (design Test strategy). Use a temporary, untracked network rule for the debug build, record the result without server details, and remove the rule, the certificate, the container and the emulator afterwards.
  - Result (emulator with Android 16; Nextcloud 31 with Cookbook and Tasks behind a local HTTPS proxy with its own CA; two throwaway accounts):
    - the login went through Login Flow v2, with the browser step completed on the host, and Kombu opened on the recipes with the navigation bar;
    - "Manage lists" showed the second account's list as shared, and left out the events-only calendar;
    - choosing it showed the three items grouped by category, with the status line;
    - in flight mode, ticking off and adding worked at once ("2 changes waiting"), and "Sync now" reported "Offline";
    - after the network returned, a sync ran without any action and the server had the completed item and the new one;
    - the other account renamed an item and added one while it was renamed here: the new item arrived, the rename became a conflict, and "Keep mine" uploaded the local name;
    - the Nextcloud Tasks web app of the other account showed the items written by Kombu with their categories.
  - Findings, both fixed in the test setup and not in Kombu: the proxy needed a default server name for clients that connect by IP address without SNI, and the emulator only started with its AVD in RAM, because the disk was too full.
  - Incident: while the emulator failed to start, `adb install -r` of the debug APK went to the user's phone, which was still connected over wireless debugging. The install was stopped; whether it completed could not be checked. From then on every command named the emulator explicitly.
  - The temporary network rule, the certificate, the containers, the image and the emulator were removed afterwards.
- [x] 4.4 First feedback from the phone: make the item rows compact (48 dp, the checkbox's touch target, instead of the 56 dp list item) and start the "Done" section expanded, with the spec changed to match. Verify "Ticked off by mistake" without opening "Done" first, and that "Done" can be collapsed and expanded again.
  - Follow-up to the incident in 4.2: the install had completed. The phone got a clean debug build of `main` on top, without the temporary network rule; its data stayed.
- [ ] 4.3 (deferred, by the user) A week of real shopping with the household on the phones before the old shopping-list app is retired.
