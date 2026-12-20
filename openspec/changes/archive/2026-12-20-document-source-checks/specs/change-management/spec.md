# Spec Delta

## ADDED Requirements

### Requirement: Archive and route inventory

The project check SHALL require metadata, a proposal and a nonempty completed task list
for every archived change. The entry point table SHALL map each registered shared route
exactly once to one or more current contract IDs in code spans.

#### Scenario: Incomplete follow-up

- **WHEN** an archived change outside the baseline has a missing required artifact or unfinished task
- **THEN** the project check fails even if the change has no spec deltas

#### Scenario: Unmapped route

- **WHEN** a registered route is missing from the index or has no valid contract IDs
- **THEN** the project check rejects the route inventory
