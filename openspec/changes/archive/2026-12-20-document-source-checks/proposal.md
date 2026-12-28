# Complete the source check inventory

## Why

The contract index mentions tracked-file checks without describing their decisions. The
inventory validator also accepts incomplete follow-up archives and missing route ownership.

## What Changes

- Document the existing personal-data and Wear source checks and link their negative tests.
- Require complete archived tasks and artifacts and validate the shared route table.
- Link the scenario matrix to the tests that exercise the failure paths.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `static-analysis` records tracked-file checks run by the Linux PR job.
- `change-management` covers archive completeness and shared entry points.

## Impact

The project check can reject incomplete documentation. Android, iOS and Wear application
behavior, stored data, wire formats and release artifacts remain unchanged.
