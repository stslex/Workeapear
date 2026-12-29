## 1. Runtime and regression tests

- [x] 1.1 Cover both size orderings and reserve peak space before publishing undo.
- [x] 1.2 Reclaim only the owned rollback partial and test retry after cleanup failure.
- [x] 1.3 Preserve the same generation and draft on safe preclaim rejection and test admission after rejection.
- [x] 1.4 Reject malformed training UUIDs before installation and verify original reads.
- [x] 1.5 Dismiss a visible older failure without acknowledging the newer pending success and test both owner actions.

## 2. Installed evidence and regressions

- [x] 2.1 Distinguish database lease timeout from other rejections and test positive and negative controls.
- [x] 2.2 Enforce per-trial XCTest timestamps and cover stale, invalid and valid intervals.

## 3. Verification

- [x] 3.1 Execute native simulator and Ruby regressions and repository build, lint and test gates.
- [x] 3.2 Obtain independent review and address confirmed findings.
- [x] 3.3 Update coverage and scenario evidence, validate the change and run the OpenSpec checker.
