# Proposal

## Why

In the supermarket the list is read at a glance, while walking. Today every group of the shopping list starts with a text header, the checkbox sits at the start of the row and the quantity in front of the name, so the eye has to find the name in the middle of each row. The maintainer compared it with the list of the proprietary app the household used before and chose four changes that make the list quicker to scan: a symbol per category, the name first with the quantity and the checkbox at the end, the input field at the top, and no group headers.

The sync status also takes a full row above both the shopping list and the recipe list, for information that matters only when something is wrong. The maintainer wants it to be unobtrusive: a status light to tap, and pulling the list down to sync.

## What Changes

- **A category symbol on every item:** each row starts with a colored circle that shows its category. Each of the thirteen catalog groups has its own symbol and color, recognized in every catalog language, so a household with mixed app languages sees the same symbol. Another category shows its first letter on a color that stays the same for that category on every device. An item without category shows a neutral symbol. Screen readers announce the category with the item.
- **New order in the row:** symbol, name, the quantity at the end of the row, then the checkbox at the far end. Markers for conflicts and refused changes stay below the name.
- **No group headers:** the groups keep their order (catalog groups in store order, other categories alphabetically, items without category last), but they are recognized only by their symbol and color. **BREAKING** for the look: group names are no longer shown as text in the list.
- **The input field at the top:** the field to add items moves from the bottom of the screen to the top, below the title, as a search-style field. The suggestions appear below it instead of above it. Read-only lists still have no field.
- **A status light instead of the sync bar, in both lists:** the status line above the shopping list and the sync status bar above the recipe list are removed. A light in the title bar shows green (all synced), yellow (changes waiting, or offline) or red (conflict, refused change, failure, or sign in again), each with its own sign, and turning arrows while a sync runs. Tapping it opens a sheet with the full status and "Sync now" or "Sign in again". On the recipe list, the sheet also shows the recipe count and offers the recipes that need attention. The full-screen sync status of the recipes becomes this sheet. **BREAKING** for the look: the last sync time is no longer visible without a tap.
- **Pull to sync:** pulling either list down from the top starts a sync.
- The "Done" section, the item details, the conflict view and the notices for read-only and gone lists stay as they are. Done items keep their symbol, dimmed.

Out of scope:

- Filtering or searching the list with the input field. The field adds items and suggests names, as today.
- A floating "add" button, a share button in the title bar, and other elements of the reference app the maintainer did not choose.
- Larger rows or type. Rows stay at the compact 48 dp.
- Choosing a symbol or color per category by hand, and symbols for categories outside the catalog.
- When and how often Kombu syncs by itself (spec recipe-sync, "Sync triggers"), and what a sync does.
- The recipe list beyond its sync status, the recipe shopping sheet, and every other screen.

Fixed decisions and design rules this relies on:

- Android with Kotlin and Jetpack Compose; no Google Play Services.
- R1, Standard formats stay readable: nothing new is stored. Symbol and color follow from the category the item already has, so other clients see no difference.
- R2, No change is lost silently: pending changes and conflicts stay visible at a glance as a yellow or red light, and their counts are one tap away.
- R5, No user-visible text in code: the category names come from the items and the catalogs; the screen-reader text for an item without category is the existing string resource. The status light and its sheet need new text (the states for screen readers, the sheet's title and the attention action), in English and German resources; the sheet reuses the existing sync texts.
- R6, Own identity: the other app is a functional reference only. The symbols are Material Icons (Apache-2.0), the colors are Kombu's own, and no text, graphic or color set of the reference app is copied.

## Capabilities

### New Capabilities

- `sync-indicator`: the status light, its states, the full status on tap, and pulling a list down to sync, shared by the recipe list and the shopping list.

### Modified Capabilities

- `shopping-list`: the groups lose their headers and each item shows a category symbol; the row puts the quantity and the checkbox at the end; the input field moves to the top with the suggestions below it; the status line gives way to the status light and pulling down.
- `recipe-browsing`: the sync status bar is replaced by the status light and pulling down; the attention filter is reached from the full status.

## Impact

- **`shopping-catalog`** (pure Kotlin): `GroupOrder` also answers which catalog group a category names, so the app can choose the symbol. This implements the existing requirement "Groups and their order" (a category counts as a group when it equals one of its names) and needs no spec change.
- **`app`, shopping list:** `ShoppingItems.kt` (row, no headers, index of the highlighted item), a new category badge, `AddItemBar.kt` (field and suggestions at the top), `ShoppingListScreen.kt` (layout of the top bar and content), `ShoppingStatus.kt` (the status line goes), new vector drawables, and the Robolectric tests of the shopping list.
- **`app`, sync status:** a new status light and status sheet shared by both lists; the recipe list loses `SyncStatusBar.kt` and gains the light and pulling down; `StartScreen` (the full-screen sync status) and its route are replaced by the sheet; new string resources in English and German; the Robolectric tests of the recipe list and the sync status.
- **No new dependency.** The symbols are copied as vector paths from Material Icons (Apache-2.0, compatible with GPL-3.0-or-later), as the existing icons are. Pulling down uses `PullToRefreshBox`, part of the Material 3 library the app already uses through the Compose BOM. The quality gates stay as they are.
