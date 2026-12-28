# Source checks and catalog validation

## Context

The unified PR workflow runs the standalone Kotlin checks. Their source policies apply
across the repository. OpenSpec validates its inventory in a separate Node job.

## Goals / Non-Goals

Make these decisions discoverable and reproducible. Keep the existing source policy,
application behavior and original baseline archives intact.

## Decisions

- Record the policies in `static-analysis`. `PersonalDataGate.scanText` examines individual
  hits and `WearTransportGate.violations` distinguishes the permission to reference the API
  from permission to disable a check. `ProjectSourceChecksTest` exercises both, including
  constant names that overlap package segments and qualified suppression annotations.
- `checkArchives` checks the metadata, proposal and tracked tasks for every archive.
  Only baseline imports need a design link and the original capability bullet format.
  This keeps internal changes without spec deltas valid.
- `checkRoutes` compares concrete Screen declarations, the serialization registry and
  graph calls in `AppNavigationHost` with the index. Nested names distinguish sibling
  destinations. `graphName` maps routes to graph functions by convention with explicit
  exceptions for the training editor, image viewer and plan editor. A telemetry call can
  survive the removal of its graph.
  `test_check_openspec.mjs` supplies malformed and incomplete inventories.

## Risks / Trade-offs

The route check relies on the current Kotlin declaration and registration style.
A change to that style requires adapting the extractor and its fixtures. Human review
still determines whether each listed contract describes the correct screen.
