# Spec Delta

## ADDED Requirements

### Requirement: Shopping form of an ingredient line
The parser SHALL give an ingredient line, scaled by a factor, as a name and a quantity to buy, or none. The name SHALL be the line's name without notes, for a line without quantity the line without notes. Headings and lines with an empty name SHALL give no result.

#### Scenario: Name without notes
- **WHEN** the line `50 g Mehl, zum Bestäuben` is taken
- **THEN** the result is `Mehl` with 50 g

#### Scenario: Line without quantity
- **WHEN** the line `Salz und Pfeffer, nach Geschmack` is taken
- **THEN** the result is `Salz und Pfeffer` without quantity

#### Scenario: Heading and empty name
- **WHEN** the lines `Für die Füllung:` and `1 Prise(n)` are taken
- **THEN** neither gives a result

### Requirement: Quantities to buy
Grams, kilograms, millilitres, litres, packages, cans, bunches and counts SHALL keep their unit in the shopping form, scaled by the factor, and centilitres SHALL become millilitres. Counts, packages, cans, bunches, grams and millilitres SHALL be rounded up to whole numbers, kilograms and litres to three decimals. A range SHALL take its upper bound. Every other unit SHALL give no quantity.

#### Scenario: Metric quantity, scaled
- **WHEN** the line `200 g Mehl` is taken at the factor 3/2
- **THEN** the result is `Mehl` with 300 g

#### Scenario: Half a lime
- **WHEN** the line `1/2 Limette (Saft und Abrieb)` is taken at the factor 1
- **THEN** the result is `Limette` with the count 1

#### Scenario: Kitchen measure
- **WHEN** the line `2 EL Olivenöl` is taken
- **THEN** the result is `Olivenöl` without quantity

#### Scenario: Range and centilitres
- **WHEN** the lines `2-3 Zwiebeln` and `4 cl Rum` are taken at the factor 1
- **THEN** the results are `Zwiebeln` with the count 3 and `Rum` with 40 ml
