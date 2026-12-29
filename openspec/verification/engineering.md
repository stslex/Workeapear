# Engineering and delivery

[How to read the evidence](README.md) · [Contract index](../coverage.md)

## [feature-boundaries](../specs/feature-boundaries/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Composite operation | Automated | [ExerciseInteractorImplTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/domain/ExerciseInteractorImplTest.kt) `conflictDelegatesToTheUseCaseAndPreservesBothDomainResults` | The interactor delegates fresh and active cases. IosAppGraphTest runs the production path from exercise through session and training reads to the conflict UI. |
| Data import | Automated | [UiLayerNoDataRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/UiLayerNoDataRuleTest.kt) `rejectsDataModelsInNestedUiMappers` | The rule reports the imported data model in a common UI mapper. |
| Domain import | Automated | [DomainLayerPurityRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/DomainLayerPurityRuleTest.kt) `rejectsPlatformResourcesInDomainMappers` | The rule reports android.content.res.Resources in a domain mapper. |
| Provider contracts | Automated | [DomainLayerPurityRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/DomainLayerPurityRuleTest.kt) `allows api submodule import from feature domain interactor` | The backup API model is accepted with zero findings. |

## [navigation-ownership](../specs/navigation-ownership/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Destination request | Automated | [NavigationHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/NavigationHandlerTest.kt) `OpenImageViewer carries the model arg and the caller's own capability` | Checks the typed viewer command and arguments. ExerciseExtensionIdentityTest verifies that the resolved navigation handler retains only Navigator. |
| Recreation | Automated | [ScreenSerializationTest.kt](../../core/ui/navigation/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/navigation/ScreenSerializationTest.kt) `every concrete Screen leaf round-trips through the production registry` | Polymorphic decoding must reproduce every sampled route and its arguments. |
| Typed return | Automated | [CommonHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/CommonHandlerTest.kt) `a REPLACE request reopens the image source picker` | The handler maps a received replacement verb to one edit action. |

## [mvi-lifecycle](../specs/mvi-lifecycle/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| After disposal | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `actionsAfterDisposalAreRejected` | The handled action count stays unchanged when an action arrives after disposal. |
| Repeated disposal | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `ownerClearAfterExplicitDisposalRunsCleanupOnce` | Explicit disposal handles one cleanup action. Clearing the owner leaves the count unchanged and the generation active. |
| Generation retirement | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `aStoreJobStartedViaLaunchDefaultIsJoinedByTheGenerationLifetime` | A delayed finalizer must finish before the generation join returns. |
| Local jobs | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `ordinaryDisposalCancelsStoreJobsWithoutEndingTheGeneration` | Checks both the retired Store and live generation. |

## [screen-state](../specs/screen-state/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Switch dialogs | Automated | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnPermanentDeleteMenuClick swaps the sheet for the confirm dialog` | Records both update paths and checks exactly one write from the menu to a hidden sheet and visible confirmation. |
| New collector | Automated | [StoreEventPressureTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreEventPressureTest.kt) `newCollectorReceivesOnlyEventsSentAfterSubscription` | Emits before and after subscription and asserts the exact sequence delivered to the collector. |
| Full buffer | Automated | [StoreEventPressureTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreEventPressureTest.kt) `everyEventSubmittedUnderBufferPressureIsObservedExactlyOnce` | After a stalled collector resumes it must observe every submitted event once. |

## [dependency-injection](../specs/dependency-injection/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Separate destinations | Automated | [ExerciseExtensionIdentityTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/di/ExerciseExtensionIdentityTest.kt) `each extension carries its own route arg into the store state` | Checks separate click and navigation handlers in two real Metro extensions alongside their different route arguments. |
| Accidental singleton | Automated | [MetroScopeRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/MetroScopeRuleTest.kt) `Metro Handler scoped to AppScope is flagged (soundness guard reads the scope arg)` | An injected click handler with application scope must generate a finding. |
| Recomposition | Automated | [StoreProcessorSceneIosTest.kt](../../core/ui/mvi/src/iosTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreProcessorSceneIosTest.kt) `productionProcessorRetainsOneStoreAndDrivesTheRenderSeam` | Repeated recompositions reuse the identical Store and invoke its factory once. |
| Entry disposal | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `onClearedDisposesTheStoreExactlyOnce` | Clearing the ViewModel cancels Store jobs and leaves the generation active. |
| Second graph | Automated | [AppGraphIdentityTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/di/AppGraphIdentityTest.kt) `separate graphs own separate instances - ownership is per-graph not global` | Compares identity across independently built graphs. |

## [kmp-targets](../specs/kmp-targets/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing target | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `missingConfiguredTargetFailsThePolicyCheck` | TestKit removes a required Native target and expects the policy check to fail. |
| Platform seam | Automated | [StoreProcessorSceneIosTest.kt](../../core/ui/mvi/src/iosTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreProcessorSceneIosTest.kt) `platformUsesTheIosPerformanceBackend` | Checks iOS actual backend identity. AndroidPerformanceProviderTest exercises the Android implementation of the same common seam. |
| Default method | Automated | [ScreenSerializationTest.kt](../../core/ui/navigation/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/navigation/ScreenSerializationTest.kt) `every concrete Screen leaf round-trips through the production registry` | Reflection requires Java default methods and rejects generated DefaultImpls classes. |
| Detached alias | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `existingAliasWithoutItsTestDependencyFails` | Removing the host dependency fails verification with the expected alias diagnostic. |
| Screenshot alias | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `composeWithoutPaparazziNeedsOnlyTheStandardAliases` | The Compose fixture verifies normal task dependencies without Paparazzi or either screenshot alias. |
| Unexpected target | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `extraConfiguredTargetFailsThePolicyCheck` | The convention fixture adds an unapproved target. |

## [kmp-ownership](../specs/kmp-ownership/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Orphan file | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `orphanedTrackedKotlinFailsSourceOwnership` | A tracked file under a misspelled source root fails the ownership task. |
| Narrowed dependency | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `requiredApiEdgeDoesNotAcceptAnImplementationDeclaration` | The fixture requires an API edge and fails when given only an implementation edge. |
| Resource moved | Automated | [KmpResourceContractsTest.kt](../../build-logic/convention/src/test/kotlin/KmpResourceContractsTest.kt) `movingRequiredStringToAnotherModuleFails` | Moving a required string to an unrelated module leaves the declared owner's catalog incomplete. TestKit checks the diagnostic. |
| Changed placeholder | Automated | [KmpResourceContractsTest.kt](../../build-logic/convention/src/test/kotlin/KmpResourceContractsTest.kt) `changedCopyOrPlaceholderFailsAndRestorationPasses` | Verifies failure on edited content and success after restoration. |
| Changed protected image | Automated | [KmpResourceContractsTest.kt](../../build-logic/convention/src/test/kotlin/KmpResourceContractsTest.kt) `protectedPngBytesAndMembershipFailOnEachChange` | Exercises byte edits and changes in file membership. |

## [design-system](../specs/design-system/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Theme change | Automated | [ContrastGateTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/contrast/ContrastGateTest.kt) `every_declared_pair_meets_its_threshold` | Each declared pair is composited and measured in both palettes. |
| Transparent endpoint | Automated | [FadeOutTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/FadeOutTest.kt) `fadedOut keeps the colour and drops the alpha` | The test compares all three original channels and requires zero alpha. |
| Transition | Automated | [ContinuityMotionTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/ContinuityMotionTest.kt) `neither curve leaves the unit interval, so no mid-frame lies outside the endpoints` | Both curves stay bounded and a companion test in this class checks zero delay for each. |
| Exercise thumbnail | Automated | [AccessibilitySemanticsTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/components/AccessibilitySemanticsTest.kt) `accessibilityPropertiesTheRebuildsCouldDrop` | The exercise thumbnail exposes its add-photo click label and Role.Button in the same composition. |

## [android-build](../specs/android-build/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Matched pair | Automated | [AndroidApks.kt](../../lint-rules/project-checks/src/main/kotlin/AndroidApks.kt) `fun main(args: Array<String>)` | Checks both development debug APKs for the expected development package and distinct phone and watch roles. |
| Store release | Automated | [assert_play_bundle.rb](../../.github/scripts/assert_play_bundle.rb) `def check_manifest(` | The bundle verifier checks the production package and distinct phone and watch manifest properties. |
| Boundary | Automated | [WearVersionCodeTest.kt](../../build-logic/convention/src/test/kotlin/WearVersionCodeTest.kt) `rejectsPhoneCodesAtTheWearOffset` | The last phone code below the offset maps to 1,999,999. A phone code of 1,000,000 fails configuration. |
| Shipping measurement | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Shipping measurement` | Inspect the installed variant, dataset and trace. Shipping claims still need human review of release measurements. |
| Standalone watch | Automated | [assert_play_bundle.rb](../../.github/scripts/assert_play_bundle.rb) `standalone == ["false"]` | The manifest check requires exactly one false value. |
| Advertising collection | Automated | [assert_play_bundle.rb](../../.github/scripts/assert_play_bundle.rb) `ads.empty? && collection == ["false"]` | The privacy assertion evaluates both conditions for each role. |

## [static-analysis](../specs/static-analysis/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Rename only | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_rename_only_runs_detekt_once` | An isolated staged Kotlin rename invokes the real hook and records only one Gradle call for Detekt. |
| Documentation only | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_documentation_only_skips_gradle_even_with_unstaged_kotlin` | The hook succeeds without Gradle when only Markdown is staged and Kotlin edits are unstaged. |
| Correction | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `detektRequiresExplicitCorrectionToRewriteSources` | TestKit disables the configuration cache, verifies a report leaves input unchanged and only explicit correction rewrites it. A final report passes. |
| CI | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_pr_static_job_runs_both_analyzers_unconditionally` | Checks that the unified PR workflow requires separate unconditional Detekt and Android Lint steps. |
| Constructor exception | Automated | [MviHandlerConstructorRuleNavigationTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/MviHandlerConstructorRuleNavigationTest.kt) `Variant NavigationHandler name does NOT inherit the exemption` | A SettingsNavigationHandler without injection must yield a finding. |
| Wrong layer | Automated | [WearDataLayerApiRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/WearDataLayerApiRuleTest.kt) `flags the fully qualified call that ForbiddenImport cannot see` | A fully qualified Data Layer call from a tile produces one finding. |
| Wrapped collection | Automated | [PagingCollectionRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/PagingCollectionRuleTest.kt) `flagsTheWrappedShapeToo` | The rule still flags direct paging collection when remember wraps its input. |
| Localized label | Automated | [NumericFontFamilyOnLocalizedTextRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/NumericFontFamilyOnLocalizedTextRuleTest.kt) `stringResource rendered in a numeric style is flagged` | The localized text fixture must produce a numeric typography violation. |
| Substituted preview | Automated | [KmpPreviewContractsTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/KmpPreviewContractsTest.kt) `subject substitution missing subject and wrong theme fail the expected contract` | Compares the extracted preview subject with the expected subject. |
| Local theme substitute | Automated | [KmpPreviewContractsTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/KmpPreviewContractsTest.kt) `fake local AppTheme cannot satisfy real theme scope` | A same-name declaration cannot bypass the check. |
| Mixed email addresses | Automated | [ProjectSourceChecksTest.kt](../../lint-rules/project-checks/src/test/kotlin/ProjectSourceChecksTest.kt) `reservedDomainsApplyToOneAddressAtATime` | The scan flags the real address next to a reserved placeholder in both orders. |
| Copied exception | Automated | [ProjectSourceChecksTest.kt](../../lint-rules/project-checks/src/test/kotlin/ProjectSourceChecksTest.kt) `ownLiteralIsExcusedOnlyForItsExactFileAndValue` | A permitted detector literal fails in a different path and an unexpected address fails in the permitted path. |
| Tracked Java | Automated | [ProjectSourceChecksTest.kt](../../lint-rules/project-checks/src/test/kotlin/ProjectSourceChecksTest.kt) `javaIsForbiddenEvenWhereKotlinRulesAreDefined` | Both root and lint-rule Java sources fail the transport check. |
| Suppressed transport rule | Automated | [ProjectSourceChecksTest.kt](../../lint-rules/project-checks/src/test/kotlin/ProjectSourceChecksTest.kt) `suppressionsAreRejectedEvenOnTheFourTransportPaths` | The four approved owners cannot suppress the Wear rule directly or through a rule set. |

## [test-evidence](../specs/test-evidence/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Cached result | Automated | [test_local_gates.rb](../../.github/scripts/test_local_gates.rb) `test_reuse_in_any_actionable_task_invalidates_the_run` | Both nonzero cache counts and up-to-date counts invalidate a mutation run, regardless of exit code. Fully executed controls retain their verdicts. |
| Stale report | Automated | [JUnitIdentityVerifierTest.kt](../../build-logic/convention/src/test/kotlin/JUnitIdentityVerifierTest.kt) `floorModeIgnoresStaleFilesAndEnforcesFloorOnFreshOnly` | Stale XML is excluded and cannot fill a shortage of fresh cases. |
| Below floor | Automated | [JUnitIdentityVerifierTest.kt](../../build-logic/convention/src/test/kotlin/JUnitIdentityVerifierTest.kt) `floorModeIgnoresStaleFilesAndEnforcesFloorOnFreshOnly` | Stale results cannot make up a shortfall in either fresh suites or test cases. |
| Missing identity | Automated | [JUnitIdentityVerifierTest.kt](../../build-logic/convention/src/test/kotlin/JUnitIdentityVerifierTest.kt) `rejectsMissingExpectedIdentity` | A successful case with the wrong identity cannot satisfy a named requirement. |
| Compilation failure | Automated | [test_local_gates.rb](../../.github/scripts/test_local_gates.rb) `test_compiler_error_restores_exact_input_and_invalidates_the_control` | Exercises case on a CRLF fixture with compiler and test failures. Compilation takes priority and the original bytes are restored. |

## [platform-verification](../specs/platform-verification/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Aliased files | Automated | [KmpDeviceBinariesTest.kt](../../build-logic/convention/src/test/kotlin/KmpDeviceBinariesTest.kt) `rejectsRepeatedPathsAndAliasesIncludingHardLinks` | The verifier rejects aliases and hard links to an already counted executable. |
| Simulator pass | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Simulator and hardware` | Compare run destinations and device receipts. Only a hardware run can qualify physical behavior. |
| Inherited marker | Automated | [InstrumentedSuiteSelectorRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/InstrumentedSuiteSelectorRuleTest.kt) `flags a test whose only suite annotation sits on an abstract base class` | The selector rejects a test relying on its abstract class marker. |
| Open test class | Automated | [InstrumentedSuiteSelectorRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/InstrumentedSuiteSelectorRuleTest.kt) `flags a test declared in an open class even when the class is annotated` | An open test class with a Smoke annotation still generates one finding. |
| Missing screenshot execution | Automated | [GoldenLivenessTest.kt](../../build-logic/convention/src/test/kotlin/GoldenLivenessTest.kt) `skippedScreenshotCannotCoverACommittedImage` | TestKit runs the golden gate with two images and one skipped test. It accepts both executions after the skip is removed. |

## [pr-verification](../specs/pr-verification/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing producer | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_aggregate_rejects_missing_and_unsuccessful_producers` | The aggregate step rejects each missing, failed or skipped Linux producer and accepts the complete successful set. |
| Swapped artifacts | Automated | [android_build_unified.yml](../../.github/workflows/android_build_unified.yml) `grep -q '^G5 FAIL' swap-control.txt` | The negative control requires the Wear bundle checked as a phone to fail with the watch feature error. |
| PR | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_native_miss_builds_on_pr_without_publishing` | Evaluates the cache decisions for PR misses, verifies the build paths and checks push controls for authorized writers. |
| Direct dev PR | Automated | [test_ios_workflow.rb](../../.github/scripts/test_ios_workflow.rb) `test_runtime_steps_and_upload_are_full_only` | The compile-only selection includes compilation and build-for-testing while excluding simulator execution. |
| Ambiguous call | Automated | [test_ios_workflow.rb](../../.github/scripts/test_ios_workflow.rb) `test_only_direct_dev_pr_selects_compile_only` | Overrides, different base branches and reusable callers must select full mode. |
| Stacked PR | Automated | [test_local_gates.rb](../../.github/scripts/test_local_gates.rb) `test_stacked_branch_and_undeclared_change` | Checks the base_ref to merge-base wiring and runs the root check against a changed token with and without a declaration. |
| Broken control | Automated | [test_local_gates.rb](../../.github/scripts/test_local_gates.rb) `test_workflow_accepts_only_the_measured_zero_width_failure` | The workflow rejects exit zero even when the probe prints the expected failure text. |
| Unrelated failure | Automated | [test_local_gates.rb](../../.github/scripts/test_local_gates.rb) `test_workflow_accepts_only_the_measured_zero_width_failure` | A failing probe must report both the check 7 failure and the zero-width measurement. |

## [ui-verification](../specs/ui-verification/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Manual all | Automated | [test_ios_workflow.rb](../../.github/scripts/test_ios_workflow.rb) `test_manual_all_selects_only_android_suites` | Evaluates the three real dispatch conditions with all and requires both Android suites and no installed iOS suite. |
| Interrupted replacement | Automated | [test_kmp_native_replacement_trial.rb](../../.github/scripts/test_kmp_native_replacement_trial.rb) `test_missing_evidence_cannot_be_rebuilt_from_the_case` | Missing deployment evidence or an absent relaunch checkpoint invalidates the crash trial. |
| Device links | Automated | [VerifyKmpIosDeviceLinksTask.kt](../../build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/VerifyKmpIosDeviceLinksTask.kt) `fun verify()` | The verifier inspects fresh device executables and reports only the number of verified binaries. |
| Lease timeout attribution | Automated | [IosRuntimeTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/IosRuntimeTest.kt) `onlyAStagedReplacementBlockedByDatabaseUsersProvesLeaseTimeout` | Exercises the warm fixture predicate with missing input, UI timeout, a held lease and a subsequent restore. Installed Warm also checks successor admission. |
| Invocation interval | Automated | [test_kmp_native_replacement_trial.rb](../../.github/scripts/test_kmp_native_replacement_trial.rb) `test_xctest_interval_must_be_ordered_and_inside_this_launch` | Synthetic XCTest results cover boundaries, stale and reversed intervals. Companion tests reject missing or nonfinite fields and overlap with a previous trial. |

## [release-branches](../specs/release-branches/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Dry run | Automated | [test_release_workflows.rb](../../.github/scripts/test_release_workflows.rb) `test_cut_proves_both_branches_and_only_opens_the_verified_release` | Executes dry branch selection and evaluates the PR condition as false. Checks the bump, branch and proof steps remain unconditional. |
| Normal cut | Automated | [test_release_workflows.rb](../../.github/scripts/test_release_workflows.rb) `test_cut_proves_both_branches_and_only_opens_the_verified_release` | Checks normal branch selection, parent proof ordering and the master PR head. A failed proof suppresses the PR step. |
| Direct feature branch | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_master_guard_rejects_direct_feature_branches` | The master guard rejects a feature branch and accepts a correctly named release. |
| Release integrated | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_master_push_proposes_sync_into_dev` | Checks the master push trigger, checkout, synchronization commands and PR action inputs without contacting GitHub. |

## [production-delivery](../specs/production-delivery/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Moved branch | Automated | [test_deploy_retry.rb](../../.github/scripts/test_deploy_retry.rb) `test_guard_pins_dispatch_commit_and_rejects_moved_release_pr` | A changed PR head fails the guard and both guard calls must pass the dispatch pin. |
| Listing drift | Automated | [release_self_test.rb](../../.github/scripts/release_self_test.rb) `def self.listing_drift(` | A remote title different from both baseline and local values blocks publication unless overwrite is approved. |
| Build-only bypass | Automated | [test_deploy_retry.rb](../../.github/scripts/test_deploy_retry.rb) `test_deploy_eligibility_for_all_256_combinations` | With only the build bypassed, the sole accepted result requires both UI jobs to succeed. |
| UI bypass | Automated | [test_deploy_retry.rb](../../.github/scripts/test_deploy_retry.rb) `test_deploy_eligibility_for_all_256_combinations` | With only UI bypassed, deployment requires a successful build and both suites skipped. |
| Failed Wear upload | Automated | [test_release_workflows.rb](../../.github/scripts/test_release_workflows.rb) `test_wear_retry_resolves_the_tag_even_after_head_advances_and_uploads_only_wear` | Resolves a local release tag behind HEAD, checks the pinned checkout and the sole Wear lane and bundle. No Play upload runs. |
| Already present | Automated | [release_self_test.rb](../../.github/scripts/release_self_test.rb) `def self.wear_track_decision(` | Duplicate Wear codes yield SKIP both for a listed track and one found by direct probe. |
| Invalid track | Automated | [release_self_test.rb](../../.github/scripts/release_self_test.rb) `def self.wear_track_decision(` | Phone tracks and both public Wear tracks are rejected while a closed Wear track is accepted. |
| Tagged release | Automated | [test_release_workflows.rb](../../.github/scripts/test_release_workflows.rb) `test_release_tag_attaches_the_built_store_apk_to_the_same_tag` | Checks store assembly before collection, evaluates tag and fixture APK selection and follows both outputs to the release action. |

## [change-management](../specs/change-management/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Conflicting prose | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Conflicting descriptions` | Reconcile the historical tag example with current requirements and DAO fixtures. Intent requires review. |
| Future behavior | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Proposed behavior` | Compare proposal and main-spec revisions with implementation and review dates. Approval and timing require review. |
| New capability | Automated | [test_check_openspec.mjs](../../.github/scripts/test_check_openspec.mjs) `a new capability needs an index entry and a discoverable archive` | A new capability needs both an index link and archived spec evidence. |
| No inventory | Automated | [test_check_openspec.mjs](../../.github/scripts/test_check_openspec.mjs) `rejects an empty capability inventory even when the index is empty` | An empty index and empty CLI inventory fail the capability comparison. |
| Missing evidence row | Automated | [test_check_openspec.mjs](../../.github/scripts/test_check_openspec.mjs) `rejects a missing row` | Removes a scenario entry from a temporary matrix. |
| Duplicate evidence row | Automated | [test_check_openspec.mjs](../../.github/scripts/test_check_openspec.mjs) `rejects a duplicate row` | Inserts a second entry for the same key. |
| Stale check reference | Automated | [test_check_openspec.mjs](../../.github/scripts/test_check_openspec.mjs) `rejects a missing anchor` | Changes the referenced test source without changing the table. |
| Incomplete follow-up | Automated | [test_check_openspec.mjs](../../.github/scripts/test_check_openspec.mjs) `non-baseline archives require artifacts and completed tasks even without spec deltas` | Missing or empty artifacts, no tasks and unfinished tasks all fail. |
| Unmapped route | Automated | [test_check_openspec.mjs](../../.github/scripts/test_check_openspec.mjs) `entry points require complete contract lists and match registered screens` | Checks missing, duplicate and stale entries, invalid IDs and drift in the registry and host. |

## [contributor-workflow](../specs/contributor-workflow/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Review feedback | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Review feedback` | Match a reproduced observation to the classification and disposition at the reviewed SHA. A reviewer checks the reasoning. |
| Stack changes | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Changed stack base` | Inspect parent revisions and run records after a stack moves. The rebase and evidence match require review. |
| Stale graph | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Stale repository graph` | Trace a stale reference to a live caller and inspect the graph diff. A reviewer checks the factual decision. |
| Copilot setup | Automated | [test_contributor_workflow.rb](../../.github/scripts/test_contributor_workflow.rb) `test_copilot_installs_the_contract_workflows_pinned_openspec` | Compares the exact CLI package versions in the two unconditional installation steps. |
| Automated checks | Partial | [openspec-acceptance.md](../../documentation/openspec-acceptance.md) `## Green checks without review` | Inspect checks and reviews on the same head. Review status and approval cannot be established by passing CI alone. |
