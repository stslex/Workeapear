# Design

## Context

The active pointer can survive multiple restores. Recovery checks it before using the current
attempt's undo. The live rename separates two different space budgets, and abrupt process
termination can leave a temporary copy outside the installation directory.

## Goals / Non-Goals

Preserve the previous undo and current immutable images until reconciliation. Keep admission
reversible on insufficient space or an unusable incoming key. Keep the existing journal format,
database schema and iOS-only scope.

## Decisions

- After checking the prepared restore's owner, IosReplacementPreflight.recoverRestore asks
  IosRestoreFiles to remove the exact live temporary derived from the staged reference. Reuse
  the regular-file checks and directory sync used for rollback. A directory scan risks deleting
  other owners' files. Waiting for the final sweep leaves compensation blocked.
- IosReplacement.restore passes the journal's active undo to IosRestoreFiles.captureUndo while
  the runtime holds the transition mutex. Let L, S and P be the live, staged and previous undo
  sizes, with zero for an absent pointer. The validation copy of P can coexist with L bytes
  of new undo before rename, or S net bytes after rename. Combine these peaks with the existing
  two-image bound. Check max(L, S) and max(L, S, P) separately against free space after staging,
  then require the existing reserve. Addition can overflow. The bound assumes that validation
  copies do not coexist. If a second interruption leaves one behind, reclaim that scratch
  before allocating another. With L = 18 MiB, S = 10 MiB and P = 20 MiB, admission allows
  54 MiB free. Capturing L and stranding another L leaves only 18 MiB to validate P.
- Before claiming a restore, place validation copies in the active undo owner's scratch slot
  when it exists. That owner is still known after a crash. Keep the staged and undo sources
  bound to their own owner. During replay, finish any open validation probe before removing
  scratch for the journal's attempt, source and previous pointer. Never infer ownership from
  a filename scan. A copy left by an older build whose owner is no longer referenced can
  still require the normal sweep after recovery.
- IosStagingValidation checks the storage class and text that UuidConverter would bind for
  each training key on the private migrated copy. Reading a BLOB as text can produce a valid
  UUID even though SQLite cannot match that BLOB to a bound text key.
  Reject inconsistent spellings without rewriting any key or its foreign references. Automatic
  normalization could collapse distinct rows. Limit the round-trip check to incoming snapshots.
  Existing live data, undo images and an already committed restore still use the parse check
  so that an update cannot strand an earlier restore during recovery.

## Risks / Trade-offs

- Allocation, migration growth and concurrent storage changes can still exhaust space. Preserve
  journal ownership on later failures. IosReplacementPreflightTest exercises interrupted copies,
  sync failures and unrelated evidence. IosRuntimeTest injects the available space for both
  orderings of the live and incoming images when the previous undo exceeds both.
- A noncanonical key in an incoming backup cannot be restored automatically. IosRuntimeTest
  checks continuity and round-trip lookup for a canonical replacement. No on-disk migration or
  change to the shared Room converter is needed.

## Verification

- The first four new simulator tests failed against the earlier implementation. The interrupted
  restore reached validation with the partial still present. Both one-byte-short restores
  and a snapshot with a noncanonical key were accepted. The run reported
  `354 actionable tasks: 354 executed`.
- Independent review identified a second interruption during validation and UUID bytes
  stored as a BLOB. Three of six follow-up tests reproduced the issues before correction.
  The three controls covered committed replay and a smaller previous undo in each ordering.
  The targeted run reported `354 actionable tasks: 354 executed`. Independent review of
  the integrated fixes reported no further findings.
- Earlier full runs hit intermittent timeouts in the archive and dialog rendering tests.
  A timed-out dialog test left a database that affected four later tests. The final clean
  simulator run with two Gradle workers passed all 106 exact test identities across seven
  suites without skips or timeout changes. The iOS identity gate and Detekt reported
  `360 actionable tasks: 360 executed`.
- The Ruby workflow tests passed with 122 tests and 3,666 assertions.
- The clean debug build, Detekt, Android Lint and unit tests reported
  `3257 actionable tasks: 3257 executed`. Capacity limits were injected. Physical-device
  acceptance remains a separate step.
