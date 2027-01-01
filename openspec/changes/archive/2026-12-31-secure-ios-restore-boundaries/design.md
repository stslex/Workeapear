# Design

## Context

The iOS host serializes transitions. A staged source already occupies space before
`IosRestoreFiles.captureUndo` checks the remaining budget. A call to
`beginAttempt` may persist Prepared even if the caller receives an exception.

## Goals / Non-Goals

Restore progress without relaxing ownership checks. Keep rejection reversible until
the claim becomes uncertain. Preserve existing journal formats and legacy replay.
No schema migration, user-facing backup flow or general domain audit is involved.

## Decisions

- After reading a valid same-install journal, reclaim abandoned staging files for
  registered owners only while no attempt or delivery is pending. Do this before
  `IosReplacementPreflight` copies the active undo or the host verifies live data.
  Directory scanning could delete unrelated evidence. The final sweep alone is too
  late. `PreferencesRestoreJournal.reclaimAbandonedStaging` rechecks the installation
  and journal snapshot. It visits only issued owners and leaves their records in
  place. Keep the issued-owner proof used by `verifyDamagedOriginalAdmission` until
  live verification succeeds, even when there is no previous undo. A failed
  sweep can leave several registered owners. Release each owner's staging and
  validation files, including private sidecars, before choosing a single owner
  to verify the live database. Otherwise an older owner can be selected while a
  different owner's abandoned copy still takes up the space needed for validation.
- An interruption during undo capture can leave an unpublished `.creating`
  file. Reclaim it with the staging files while leaving the published undo
  intact. Sync the directory even if those files are already absent. Deletion
  may have succeeded on a previous attempt whose sync failed.
- Check the complete training key in SQLite on the private migrated copy.
  Native text decoding can stop at NUL, so comparing only decoded text cannot
  prove equality. Require `instr(uuid, char(0))` to return zero in addition to
  checking the SQLite type and canonical spelling.
  Rewriting keys could merge distinct rows. Apply the stricter check only to new input.
- Separate a reversible rejection from an ambiguous claim. After draining, stop
  the old generation even if the claim reply is lost. Both restore and Undo use
  `IosReplacement.claimAndRetire` for this step. Preserve the journal and
  original failure. A teardown failure must keep admission closed and allow Retry.
  Retiring before a reversible rejection would discard the draft checked by
  `verifyHealthyOriginalAdmission`.

## Risks / Trade-offs

- Early deletion could destroy evidence → restrict removal to exact registered
  staging names and retain ownership on failure. Check startup and Retry with
  `IosRestoreTestSandbox` and injected storage faults.
- A lost reply can hide a durable claim → extend the coverage of
  `ambiguousPreparedClaimBlocksUntilRetryRestoresExactImage` to check the lifetime
  and draft owner before Retry, including the equivalent Undo path.
- Physical storage pressure varies → test ordering with deterministic write failures.
  The simulator tests do not establish device capacity or power-loss durability.

## Verification

On the original implementation, six of ten focused simulator tests failed.
Three exposed staging cleanup errors, two observed a live draft owner after a
lost claim reply and one admitted a UUID with an embedded NUL. The four controls
passed. The test for the key checks its stored bytes directly.

The first full run was interrupted during host sleep. A complete rerun passed
all 111 tests with the same assertions and timeouts. Independent review identified
one more case with two issued owners and no active undo. The additional test
failed when the live copy encountered stale validation files belonging to the
other owner. It checks the files at the copy boundary, then calls the production
SQLite copy and verifies that the original training remains readable.

Two strengthened cases then failed on the implementation that reclaimed
validation copies alone. An unfinished undo copy triggered the injected
out-of-space failure. After a failed sync, Retry made three writes before the
directory had been synced. The corrected test keeps the fault active for a
second attempt, checks that no validation starts and verifies recovery after
the fault clears.

The final simulator run passed all 112 tests across seven suites with no skips.
The identity check and Detekt reported `360 actionable tasks: 360 executed`.
The Ruby checks passed with 122 tests and 3,666 assertions.
The clean Android debug build, Detekt, Lint and unit tests reported
`3257 actionable tasks: 3257 executed`. The final independent review of the
implementation and regression tests found no remaining issues.
