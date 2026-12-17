# Proposal

## Why

The screen with the account, app updates and bug reporting can only be reached from the recipe list (issue #5). A user who lives in the shopping list or the household area has no way to sign out, check for updates or turn on reports without first switching to the recipes. Each area should lead there the same way.

## What Changes

- Every area (Recipes, Plan, Shopping, Household) gets an overflow menu (three dots) at the right of its top bar, with the entry "Settings" at the bottom.
- The account icon in the top bar of the recipe list goes away; the sort order of the recipes moves from its own icon into the overflow menu of the recipe list.
- "Manage lists" moves from the title menu of the shopping list into the overflow menu of the shopping area. The title menu then only switches between the chosen lists. The empty shopping list keeps its button to manage lists.
- The account screen is renamed "Settings" (German "Einstellungen"). The server address, the login name and the logout form its section "Account"; the section "App" with updates and bug reporting stays as it is.
- Out of scope: moving the per-area settings (plan calendar, slot times, chore list, categories) into the settings screen; new settings; changes to the navigation bar.

## Capabilities

### New Capabilities
- `app-settings`: the settings screen, how every area leads to it, and its sections.

### Modified Capabilities
- `shopping-list`: "Switching lists" no longer offers "Manage lists" in the title menu; the area menu does.
- `recipe-browsing`: "Sort order" is chosen in the overflow menu of the recipe list.
- `app-icon`: "Where the motif moves" names the settings screen instead of the account screen.
- `bug-reporting`: "Turning the reporter on" names the settings screen instead of the account screen.

## Impact

- App module only: the top bars of the four area screens, the recipe list, the shopping list title menu, the account screen and its strings (en + de). No data, sync or client changes.
- Navigation: the existing account route is reused; only its entry points change.
- No new dependency.
- Relies on R5 (all new texts as string resources) and on the thumb-reach layout: the menu stays at the top with the other actions of the top bar, as the sort order already does.
- The in-flight change `app-updates` still calls the screen "account screen"; its delta wording is aligned in this change's tasks.
