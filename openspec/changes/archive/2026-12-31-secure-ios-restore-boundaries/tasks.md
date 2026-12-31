# Tasks

## 1. Recover staging space

- [x] 1.1 Reclaim abandoned registered staging files before validation. Cover startup and cleanup failure followed by Retry with a previous undo and unrelated files in simulator tests.
- [x] 1.2 Cover two issued owners without an active undo. Reclaim abandoned validation copies before checking the live database and preserve unrelated files.
- [x] 1.3 Reclaim unfinished undo copies. Test repeated directory sync failures after deletion and successful Retry when the fault clears.

## 2. Verify incoming training keys

- [x] 2.1 Reject a canonical prefix with a NUL suffix. Verify rejection preserves the live generation and canonical data still supports lookup by ID.

## 3. Retire on uncertain claims

- [x] 3.1 Stop the old lifetime and clear its draft owner after a lost Prepared reply. Test restore and Undo before Retry and check that reversible rejection still preserves the draft.

## 4. Integration

- [x] 4.1 Verify the iOS simulator identity inventory and Detekt, run the Android commit checks and obtain independent review of the integrated patch.
- [x] 4.2 Validate the delta with OpenSpec in strict mode and record observed verification in the design.

## Workflow follow-up

- Sync and archive the reviewed change, update openspec/coverage.md and openspec/verification/platforms.md, then run node --test .github/scripts/test_check_openspec.mjs and node .github/scripts/check_openspec.mjs.
- Verify CI and the installed XCTest checkpoints on the pushed revision. Leave the PR open.
