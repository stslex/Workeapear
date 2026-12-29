## Why

Undo can replace a small live database with a much larger image. The single-copy check can pass even though the next live verification will exhaust storage after the rollback is committed.

## What Changes

- Include the outstanding cost of live verification when admitting and replaying rollback.
- Preserve the existing one-copy threshold when the outgoing live image covers the second copy.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `ios-replacement` — reserve peak space in the reverse direction as well as restore.

## Impact

iOS may decline an undo earlier on a nearly full volume. The existing journal, data format, Android behavior and UI are unchanged.
