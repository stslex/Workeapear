# Proposal

## Why

A crash before live rename can strand the exact copy that blocks recovery. Validating a
larger, earlier undo can also run out of space after admission. A training key that parses
as a UUID can still disappear on lookup through Room.

## What Changes

- Reclaim the interrupted restore's temporary install file before verifying compensation.
- Include the active undo's validation copy in the space required before publishing a new undo.
- Refuse incoming training keys that do not round-trip through the Room text converter.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `ios-replacement` — prepared replay, capacity for compensation and training key lookup.

## Impact

The iOS runtime and its simulator tests change. Some low-space restores and snapshots with
noncanonical keys will be rejected earlier. Existing journal formats, database schema, Android,
backup UI and release workflows stay unchanged.
