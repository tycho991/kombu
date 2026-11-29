# Spec Delta

## ADDED Requirements

### Requirement: Quantities in step text
In a free text such as a recipe step, the parser SHALL find every quantity followed by a measuring unit, with the notations and units of ingredient lines, and SHALL report the position of each. For a given factor it SHALL produce the text with only those quantities scaled, in the form of their unit. Other numbers SHALL stay as written. The search SHALL NOT fail for any text.

#### Scenario: Scaled step
- **WHEN** `200 g Mehl und 1/2 TL Salz unterrühren` is shown with factor 2 for the German locale
- **THEN** the text is `400 g Mehl und 1 TL Salz unterrühren`, with two found quantities

#### Scenario: Not a measuring unit
- **WHEN** `3 Eier bei 180 °C 20 Minuten backen, 2 cm dick` is shown with factor 2
- **THEN** the text is unchanged and no quantity is found

#### Scenario: Glued unit and range
- **WHEN** `250ml Milch, dann 2–3 EL Zucker` is shown with factor 2 for the German locale
- **THEN** the text is `500ml Milch, dann 4–6 EL Zucker`

#### Scenario: Factor one
- **WHEN** `1/2 TL Salz` in a step is shown with factor 1 for the German locale
- **THEN** the text is `½ TL Salz`, in the same form as a scaled quantity
