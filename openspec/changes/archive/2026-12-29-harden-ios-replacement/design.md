## Context

The staged file and live database coexist before the journal claim. Recovery must work with the same disk budget after a rename. A visible dialog and a pending journal terminal can belong to different attempts.

## Goals / Non-Goals

Protect the original generation until claim, reject unreadable training identifiers early, keep replay retryable and tie installed evidence to the exact operation. Keep the existing journal format, restore ordering, dialog priority and Android behavior. This does not add a backup provider or validate every domain invariant.

## Decisions

- In IosRestoreFiles, budget for undo plus its verification, undo plus the incoming copy, and a second incoming copy after replacing live. For live size L and staged size S the peak additional bytes are max(2L, L+S, 2S) plus the existing reserve. Summing L and S alone misses both extremes. Keep overflow checks and retain the journal on later I/O errors.
- IosReplacementPreflight derives the partial name from the prepared rollback source. Reclaim it with regular-file checks and durable directory sync. Scanning the directory could remove another owner's evidence.
- IosRuntime fences UI and database users before checkpoint. Defer clearing the generation until durable ownership. Reopen only a healthy original. A rebuilt graph loses drafts even if Room is reused.
- IosStagingValidation checks training identifiers on the migrated private copy. Structural SQLite checks alone cannot prove the picker can read these values.
- IosReplacement permits a non-destructive acknowledgement of a matching visible failure while leaving a different pending success untouched. Destructive reactions still require matching ownership.
- PhaseNineFixture uses the drain failure type and generation identity. Elapsed time alone is ambiguous. The Ruby trial brackets the execution with wall time for XCTest comparisons and retains monotonic timing for timeouts.

## Risks / Trade-offs

The capacity estimate may reject a restore previously admitted. Migration growth, concurrent storage use and filesystem errors still require retryable recovery. Wall-clock discontinuities can invalidate an otherwise good run. Exercise both success and failure controls with IosRuntimeTest, IosReplacementPreflightTest and the Ruby replacement trial tests. No format migration or rollout flag is required.

## Verification

On the original runtime the new checks failed for both size orderings, the interrupted rollback, the changed generation, the malformed template and the hidden success. With the changes applied, the app simulator gate verified all 95 identities without skips, including the separate database and UI timeout controls. The Ruby suite passed 122 tests with 3,666 assertions. Independent reviews covered storage and staging, runtime and dialog ownership, and XCTest evidence. The rollback regression also exercises directory sync failure.

The following Gradle checks used `--rerun-tasks --no-build-cache` after a clean build.

- `:app:ios:verifyIosSimulatorTestIdentities :app:ios:detekt` — `360 actionable tasks: 360 executed`
- `assembleDebug detekt lintDebug testDebugUnitTest` — `3257 actionable tasks: 3257 executed`
- `assembleDebugAndroidTest` — `2210 actionable tasks: 2210 executed`

Storage limits and sync errors are injected. The draft check observes the generation's ViewModel directly. These checks do not establish physical-device behavior.
