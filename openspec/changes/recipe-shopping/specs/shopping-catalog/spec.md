# Spec Delta

## ADDED Requirements

### Requirement: Pantry staples and items left out of recipes
Each catalog SHALL mark items as pantry staples, such as salt, pepper, oil, sugar and vinegar, and SHALL mark water as left out of recipes. A name SHALL take the mark of the catalog item it equals, ignoring case, or else of the item that one of its last words equals, the longest first, in any language's catalog. Words inside a compound and earlier words SHALL NOT count, and an item without a mark SHALL win over a shorter marked one.

#### Scenario: Staples
- **WHEN** the names `Salz`, `schwarzer Pfeffer` and `Olivenöl` are looked up
- **THEN** each is a pantry staple

#### Scenario: Water and mineral water
- **WHEN** the names `lauwarmes Wasser`, `Mineralwasser` and `sparkling water` are looked up
- **THEN** only `lauwarmes Wasser` is left out of recipes, and the other two have no mark

#### Scenario: Compound words
- **WHEN** the names `Zuckerschoten` and `Puderzucker` are looked up
- **THEN** neither has a mark

#### Scenario: Other language
- **WHEN** the app language is German and the name `salt` is looked up
- **THEN** it is a pantry staple
