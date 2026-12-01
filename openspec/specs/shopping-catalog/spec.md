# shopping-catalog Specification

## Purpose

Kombu's own starter catalog of common shopping items per language: which group of a supermarket an item belongs to, and in which order a typical walk through a supermarket passes the groups. The shopping list uses it to sort new items into groups and to suggest items the household has not bought yet.

## Requirements

### Requirement: Catalog per language
Kombu SHALL bring a starter catalog in German and in English, each with at least 200 common items. Every item SHALL have one or more spellings, such as singular and plural, and belong to exactly one of the groups of the catalog. The app language SHALL choose the catalog: German for German, English for every other language. The catalog SHALL name no stores and no brands.

#### Scenario: German app language
- **WHEN** the app language is German
- **THEN** the catalog knows `Milch`, `Äpfel` and `Brötchen`, with the groups `Kühlregal`, `Obst & Gemüse` and `Brot & Backwaren`

#### Scenario: Another app language
- **WHEN** the app language is French
- **THEN** Kombu uses the English catalog, which knows `milk` in the group `Cold shelf`

### Requirement: Groups and their order
The catalog SHALL have thirteen groups in an order that follows a typical walk through a supermarket. Each group SHALL have an English and a German name. A category SHALL count as a group when it equals one of the two names, ignoring case.

#### Scenario: The groups
- **WHEN** the catalog lists its groups
- **THEN** they are, in this order, with their English and German names:

| English | German |
|---|---|
| Fruit & vegetables | Obst & Gemüse |
| Bread & pastries | Brot & Backwaren |
| Meat & fish | Fleisch & Fisch |
| Cold shelf | Kühlregal |
| Staples & baking | Vorrat & Backen |
| Cans & jars | Konserven & Gläser |
| Spices, oil & sauces | Gewürze, Öl & Saucen |
| Breakfast | Frühstück |
| Sweets & snacks | Süßes & Knabberei |
| Drinks | Getränke |
| Frozen | Tiefkühl |
| Personal care | Drogerie |
| Household | Haushalt |

#### Scenario: Order of the groups
- **WHEN** the groups `Tiefkühl`, `Obst & Gemüse` and `Kühlregal` are compared
- **THEN** their order is `Obst & Gemüse`, `Kühlregal`, `Tiefkühl`

#### Scenario: A group name in the other language
- **WHEN** the group `Frozen` is compared with `Kühlregal`
- **THEN** `Kühlregal` comes first, because a group name is recognized in both languages, ignoring case

### Requirement: Finding an item's group
Kombu SHALL find the group of a name in the catalog, ignoring case and punctuation between words. A name that equals a spelling of an item SHALL get its group. Otherwise, the longest end of the name that equals a spelling SHALL decide, and else the last word that equals one. In German, a word that ends with a spelling of at least four letters SHALL get that item's group as well. A name that matches nothing SHALL get no group.

#### Scenario: Exact spelling
- **WHEN** Kombu looks up `äpfel` in the German catalog
- **THEN** it finds the group `Obst & Gemüse`

#### Scenario: A word of the name
- **WHEN** Kombu looks up `frische Milch` and `Vollmilch` in the German catalog
- **THEN** both get the group `Kühlregal`

#### Scenario: The longest end
- **WHEN** Kombu looks up `organic peanut butter` in the English catalog
- **THEN** it finds the group of `peanut butter`, `Breakfast`, not the group of `butter`

#### Scenario: Unknown name
- **WHEN** Kombu looks up `Geburtstagskarte für Oma` and it matches no spelling
- **THEN** it finds no group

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
