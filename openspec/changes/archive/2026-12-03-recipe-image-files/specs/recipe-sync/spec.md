# Spec Delta

## MODIFIED Requirements

### Requirement: Recipe images
Kombu SHALL store a recipe's image in full size and as a thumbnail. Whether a recipe has an image SHALL be decided by the server's answer to the image request, not by the recipe's `image` field. Kombu SHALL request the image again when the recipe changed on the server or the local image is missing, and SHALL remove it when the server no longer serves one. A failed image download SHALL NOT block the recipe and SHALL be retried on the next sync.

#### Scenario: Recipe without image
- **WHEN** a recipe has no image on the server
- **THEN** Kombu stores the recipe without an image and shows no placeholder from the server as image

#### Scenario: Image file without image field
- **WHEN** a recipe's `image` field is empty but the server serves an image for it
- **THEN** Kombu stores that image in full size and as a thumbnail

#### Scenario: One request for a recipe without image
- **WHEN** the server answers the full-size request of a recipe with "no image"
- **THEN** Kombu does not request the thumbnail

#### Scenario: Recipes stored without image before the update
- **WHEN** Kombu is updated from a version that decided by the `image` field
- **THEN** the next sync requests the image once for every synced recipe stored without one

#### Scenario: Image download fails
- **WHEN** a recipe downloads but its image request fails
- **THEN** the recipe is stored, and the next sync tries the image again
