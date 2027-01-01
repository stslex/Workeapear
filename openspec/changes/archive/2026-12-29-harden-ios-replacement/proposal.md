## Why

Seven reproduced gaps in iOS database replacement can leave recovery blocked, discard an active draft, accept unreadable data, or let invalid simulator evidence pass. They affect both the running application and the checks used to approve it.

## What Changes

- Budget for both unequal snapshot sizes and reclaim an interrupted rollback copy before replay.
- Preserve the serving generation on safe preclaim rejection and reject malformed training identifiers before switching.
- Allow a visible failure to be dismissed while protecting the next owner's result.
- Require specific lease timeout evidence and fresh, ordered XCTest intervals for each replacement trial.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `ios-replacement` — storage, generation continuity, training readability and owner-safe reactions.
- `ui-verification` — timeout attribution and freshness for installed replacement trials.

## Impact

Changes the iOS runtime, simulator fixture, regression tests and Ruby evidence checks. Existing journals, database formats and valid snapshots stay compatible. Some restores now require more free space. Android, public backup UI, release signing and physical device acceptance are outside this change.
