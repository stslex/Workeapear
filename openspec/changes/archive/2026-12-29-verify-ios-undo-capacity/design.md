## Context

IosReplacementPreflight verifies the installed live image after recording a rollback commit. The verification copy can be as large as the incoming undo.

## Goals / Non-Goals

Extend peak accounting to rollback without changing the owner protocol or spending two copies unconditionally.

## Decisions

For undo size U and reclaimable live size L, IosRestoreFiles.hasRollbackCapacity checks U plus max(U − L, 0) and the existing reserve by subtraction. A 128 MiB undo over an 8 MiB live database needs 264 MiB including the 16 MiB reserve. At the old 144 MiB limit, only 24 MiB would remain after rename. If L covers U the one-copy limit still applies. This refines the single-copy guidance in the Phase 9 design under **Capture the exact pre-image**. IosStagingValidation.canClaimUndo and prepared replay use the same check.

## Risks / Trade-offs

The file-size estimate assumes ordinary allocation and release on rename. IosRestoreFiles publishes each image by writing its full contents sequentially. A sparse or externally cloned live file could release fewer bytes than its logical size. Concurrent disk use and migration growth can also exhaust the volume. These failures still require retryable recovery. IosReplacementPreflightTest exercises the boundary with injected capacity and real SQLite files.

## Verification

The simulator verified all 96 app test identities without skips, including `largerUndoNeedsPostRenameValidationSpace`. Independent review checked the two size orderings, unsafe files and the no-credit case for missing data. The test exercises ordinary files. The sparse-file limitation above remains.

- `:app:ios:verifyIosSimulatorTestIdentities :app:ios:detekt` — `360 actionable tasks: 360 executed`
- `assembleDebug detekt lintDebug testDebugUnitTest` — `3257 actionable tasks: 3257 executed`
