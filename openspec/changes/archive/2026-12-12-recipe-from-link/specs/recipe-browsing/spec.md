## ADDED Requirements

### Requirement: Link in the search field
When the search field holds a single `http` or `https` link and nothing else, apart from blank space, Kombu SHALL offer to get the recipe from that link, in one row directly above the field and in place of the recipe suggestions. Tapping the offer SHALL empty the search field and start the link import for that link. Screen readers SHALL announce the row as getting a recipe from the link.

#### Scenario: Pasted link
- **WHEN** the user pastes `https://example.org/rezepte/linsensuppe` into the search field
- **THEN** a row above the field offers to get the recipe from this link, and no recipe suggestions are shown

#### Scenario: Starting the import
- **WHEN** the user taps the offer
- **THEN** the search field is emptied and the link import starts for `https://example.org/rezepte/linsensuppe`

#### Scenario: Link with more text
- **WHEN** the search field holds `linsen https://example.org/rezepte/linsensuppe`
- **THEN** no offer is shown, and the field searches as usual
