# Spec Delta

## ADDED Requirements

### Requirement: Adding planned meals
The plan SHALL offer to put the ingredients of the planned recipes of a period on a shopping list. The user SHALL choose the first and the last day within the synced period, with today and the last day of the shown week preset. The action SHALL open the sheet of this capability for the meals with a recipe on the device in that period. This SHALL work without network.

#### Scenario: Shopping for the rest of the week
- **WHEN** on a Wednesday the plan holds `Linsensuppe` on Thursday and `Pfannkuchen` on Saturday, and the user adds the planned meals
- **THEN** the sheet lists the ingredients of both recipes for the days from Wednesday to Sunday

#### Scenario: No planned recipe
- **WHEN** the chosen period holds only meals without recipe
- **THEN** Kombu says that the period has no planned recipe and opens no sheet

### Requirement: Rows for planned meals
For planned meals, the sheet SHALL scale each recipe's ingredients to its meal's servings, or leave them unscaled when the recipe or the meal states none, and then form its rows by the rules of the sheet over all those ingredients. It SHALL name the meals it includes and those it leaves out because they have no recipe or their recipe is not on the device.

#### Scenario: Two meals with flour
- **WHEN** `Pfannkuchen` for 2 servings with `200 g Mehl` is planned for 4 servings and `Brot` with `500 g Mehl` without servings is planned too
- **THEN** the sheet shows one row `Mehl` with 900 g

#### Scenario: Free text left out
- **WHEN** the period holds `Linsensuppe` and the free-text meal `Reste`
- **THEN** the sheet lists the ingredients of `Linsensuppe` and says that `Reste` has no recipe
