# Proposal

## Why

A staged file left by an interrupted iOS restore can prevent startup, and a lost journal reply can leave the old generation running in recovery. A training key containing a NUL can also pass validation even though the app cannot retrieve that training by ID.

## What Changes

- Reclaim abandoned staging space before recovery needs a validation copy. Protect the current undo, live data and any unresolved operation.
- Verify the entire incoming SQLite training key, including any bytes beyond a NUL.
- Retire the drained generation when the journal claim is uncertain. Preserve the existing draft on a reversible rejection.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `ios-replacement` — define startup after interrupted staging and retirement after a lost claim response. Extend the existing round-trip requirement with a regression scenario.

## Impact

The change affects the iOS host, simulator tests and their identity inventory. It keeps existing journal and Room formats and replay of previously committed data. Android, other domain tables, user-facing backup, hardware acceptance and release are outside this change.
