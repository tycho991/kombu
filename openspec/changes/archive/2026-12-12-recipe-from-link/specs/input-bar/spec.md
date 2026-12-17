## ADDED Requirements

### Requirement: Link symbol
Tapping the link symbol in the recipe field SHALL put a single `http` or `https` link from the clipboard into the field and focus it, so that the field offers to get the recipe from it. When the clipboard holds no such link, the tap SHALL focus the field and show a short hint to paste a recipe link, and SHALL NOT show the notice for a function that is not built yet.

#### Scenario: Link in the clipboard
- **WHEN** the clipboard holds `https://example.org/rezepte/linsensuppe` and the user taps the link symbol
- **THEN** the field holds that link and is focused, and the offer to get the recipe from it is shown

#### Scenario: No link in the clipboard
- **WHEN** the clipboard holds ordinary text or nothing, and the user taps the link symbol
- **THEN** the field is focused, stays empty, and a short hint says to paste a recipe link
