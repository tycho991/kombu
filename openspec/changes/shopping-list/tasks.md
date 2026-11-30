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

- [ ] 4.1 Run `./gradlew check` and `openspec validate shopping-list --strict`, push, and confirm that CI is green.
- [ ] 4.2 Emulator check against a throwaway Nextcloud 31 behind HTTPS (design Test strategy). Use a temporary, untracked network rule for the debug build, record the result without server details, and remove the rule, the certificate, the container and the emulator afterwards.
- [ ] 4.3 (deferred, by the user) A week of real shopping with the household on the phones before the old shopping-list app is retired.
