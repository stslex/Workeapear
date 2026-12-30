# Tasks

## 1. Replay and admission

- [x] 1.1 Cover the pre-rename interruption in IosReplacementPreflightTest. Reclaim the exact partial before validation and verify safe rejection, sync failure, retained ownership and successful Retry.
- [x] 1.2 Include the earlier undo in the admission budget. Exercise one byte below the limit and equality for both size orderings, preserving the previous pointer on rejection.
- [x] 1.3 Reject noncanonical training keys on the private copy. Verify the original remains readable and canonical replacements round-trip through the list and lookup in IosRuntimeTest.

## 2. Integration

- [x] 2.1 Update the native identity inventory. Run the iOS simulator identity gate, Detekt and Android build, lint and unit checks with output reuse disabled.
- [x] 2.2 Review the integrated changes independently and validate the OpenSpec delta in strict mode.

## Workflow follow-up

- Sync and archive the change, update openspec/coverage.md and openspec/verification/platforms.md, then run node .github/scripts/check_openspec.mjs and its tests.
- Push to the existing PR and check the final GitHub review, CI and installed XCTest results.
