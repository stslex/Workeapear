# frozen_string_literal: true

require "json"
require_relative "workflow_expressions"

class StagedSelectionTest < DisposableRepoTest
  def setup
    super
    git("init", "--quiet")
    git("config", "diff.renames", "true")
    File.write("#{@repo}/Original.kt", "class Original\n")
    git("add", "Original.kt")
    git("commit", "-qm", "seed")
    File.write("#{@repo}/gradlew", "#!/bin/sh\necho \"$*\" >> calls\n")
    File.chmod(0o755, "#{@repo}/gradlew")
    FileUtils.touch("#{@repo}/calls")
  end

  def hook_calls
    command("sh", "#{ROOT}/.githooks/pre-commit")
    File.readlines("#{@repo}/calls", chomp: true)
  end

  def test_rename_only_runs_detekt_once
    git("mv", "Original.kt", "Moved.kt")
    assert_equal "R100\tOriginal.kt\tMoved.kt", git("diff", "--cached", "--name-status")
    assert_equal ["detekt --no-configuration-cache --quiet"], hook_calls
  end

  def test_documentation_only_skips_gradle_even_with_unstaged_kotlin
    File.write("#{@repo}/Original.kt", "class Changed\n")
    File.write("#{@repo}/guide.md", "# Guide\n")
    git("add", "guide.md")
    assert_empty hook_calls
  end
end

class ContributorWorkflowTest < WorkflowTest
  def setup
    @build = workflow("android_build_unified")
    @jobs = @build.fetch("jobs")
  end

  def unconditional_steps(job)
    unconditional(job)
    job.fetch("steps").reject { |step| step.key?("if") || step["continue-on-error"] }
  end

  def gradle_step(steps, task)
    commands = steps.flat_map do |step|
      step["run"].to_s.gsub("\\\n", " ").lines.grep(/^\s*\.\/gradlew /).map { |line| [step, Shellwords.split(line)] }
    end
    step, argv = only(commands) { |_, args| args.first(2) == ["./gradlew", task] }
    assert_empty argv.drop(2) - %w[-PciVerification=true --build-cache --no-build-cache --max-workers=2
                                    --no-configuration-cache --full-stacktrace --console=plain --continue]
    refute step["continue-on-error"]
    step
  end

  def test_pr_static_job_runs_both_analyzers_unconditionally
    assert_nil @build.fetch("on").fetch("pull_request")
    steps = unconditional_steps(@jobs.fetch("android-static-analysis"))
    %w[detekt lintDebug].each { |task| gradle_step(steps, task) }
  end

  def needs_ruby?(run)
    run.to_s.gsub("\\\n", " ").lines.any? do |line|
      next false if line.lstrip.start_with?("#")

      line.match?(/(?:^|[\s;&|(])(?:ruby|fastlane|bundle\s+(?:config|install|exec))\b/) ||
        line.match?(%r{\./gradlew\s+.*?(?<!\S)(?::app:wear:)?(?:testDebugUnitTest|verifyEmulatorAcceptanceRunner)\b})
    end
  end

  def test_ruby_command_detection
    ["ruby -e 'puts 1'", "ruby \\\n  helper.rb", "bundle exec fastlane deploy_wear",
     "./gradlew testDebugUnitTest", "./gradlew --continue :app:wear:verifyEmulatorAcceptanceRunner"].each do |run|
      assert needs_ruby?(run), run
    end
    refute needs_ruby?("# ruby helper.rb\n./gradlew :feature:home:testDebugUnitTest")
  end

  def test_workflow_helpers_run_after_ruby_setup
    Dir.glob("#{ROOT}/.github/workflows/*.{yml,yaml}").each do |file|
      YAML.safe_load_file(file).fetch("jobs").each do |name, job|
        steps = job.fetch("steps", [])
        first = steps.index { |step| needs_ruby?(step["run"]) }
        next unless first

        setup = steps.take(first).find { |step| step["uses"] == "ruby/setup-ruby@v1" }
        refute_nil setup, "#{file}/#{name} runs a helper without Ruby setup"
        unconditional(setup)
        assert_equal "3.3", setup.dig("with", "ruby-version"), "#{file}/#{name}"
      end
    end
  end

  def test_aggregate_rejects_missing_and_unsuccessful_producers
    aggregate = @jobs.fetch("build")
    producers = %w[android-unit-tests android-assembly-goldens android-static-analysis]
    assert_equal producers.sort, aggregate.fetch("needs").sort
    assert_equal "always()", aggregate.fetch("if")
    step = only(aggregate.fetch("steps")) { |s| s.dig("env", "NEEDS_JSON") == '${{ toJSON(needs) }}' }
    unconditional(step)
    passing = producers.to_h { |name| [name, { "result" => "success" }] }
    execute = lambda do |needs|
      Open3.capture2e({ "NEEDS_JSON" => JSON.generate(needs) }, "bash", "-eo", "pipefail", "-c", step.fetch("run"))
    end
    output, status = execute.call(passing)
    assert status.success?, output
    producers.each do |name|
      [passing.except(name), passing.merge(name => { "result" => "skipped" }),
       passing.merge(name => { "result" => "failure" })].each do |needs|
        output, status = execute.call(needs)
        refute status.success?, needs.inspect
        assert_includes output, "a Linux producer did not succeed"
      end
    end
  end

  def test_master_guard_rejects_direct_feature_branches
    guard = workflow("pr_guard")
    assert_equal ["master"], guard.dig("on", "pull_request", "branches")
    step = only(unconditional_steps(guard.dig("jobs", "pr_guard"))) { |s| s.dig("env", "HEAD_REF") == '${{ github.head_ref }}' }
    { "feature/example" => false, "release/release-v.1.2.3" => true }.each do |branch, expected|
      output, status = Open3.capture2e({ "HEAD_REF" => branch }, "bash", "-e", "-c", step.fetch("run"))
      assert_equal expected, status.success?, output
      assert_includes output, "Only release/" unless expected
    end
  end

  def test_native_miss_builds_on_pr_without_publishing
    expected = { "android-assembly-goldens" => "assembleDebug", "kmp-ios-kit-smoke" => ":compileKmpIosPrChecks" }
    writers = []
    @jobs.each do |name, job|
      job.fetch("steps", []).each do |step|
        action = step["uses"].to_s.split("@").first
        refute_equal "actions/cache", action
        if action == "actions/cache/save"
          assert_equal "~/.konan", step.dig("with", "path")
          writers << name
        elsif action != "gradle/actions/setup-gradle"
          next
        end
        [%w[pull_request refs/pull/42/merge], %w[pull_request refs/heads/dev false],
         %w[workflow_dispatch refs/heads/dev], %w[workflow_call refs/heads/dev],
         %w[push refs/heads/dev], %w[push refs/heads/master], %w[push refs/heads/master true]].each do |event, ref, hit|
          context = { "github.event_name" => event, "github.ref" => ref, "steps.konan.outputs.cache-hit" => hit.to_s }
          producer = event == "push" && expected.key?(name)
          if action == "actions/cache/save"
            assert_equal producer && hit != "true", evaluate(step["if"], context)
          else
            flag = step.fetch("with").fetch("cache-read-only")
            assert_equal !producer, flag.is_a?(String) ? evaluate(flag, context) : flag
          end
        end
      end
    end
    assert_equal expected.keys.sort, writers.sort
    expected.each do |name, task|
      steps = @jobs.dig(name, "steps")
      restore = only(steps) { |s| s["id"] == "konan" }
      assert restore.fetch("uses").start_with?("actions/cache/restore@")
      refute restore.dig("with", "fail-on-cache-miss")
      build = gradle_step(steps, task)
      assert_operator steps.index(restore), :<, steps.index(build)
      assert evaluate(build.fetch("if", "true"), { "steps.konan.outputs.cache-hit" => "",
                                                 "steps.selector.outputs.mode" => "compile-only" })
    end
  end

  def test_master_push_proposes_sync_into_dev
    sync = workflow("sync_master_to_dev")
    assert_equal({ "branches" => ["master"] }, sync.dig("on", "push"))
    job = sync.dig("jobs", "sync")
    steps = unconditional_steps(job)
    start = checkout(job)
    create = only(steps) { |s| s["uses"].to_s.start_with?("peter-evans/create-pull-request@") }
    assert_equal "dev", start.dig("with", "ref")
    between = steps[(steps.index(start) + 1)...steps.index(create)]
    commands = between.flat_map { |s| s["run"].to_s.lines.map(&:strip).reject(&:empty?) }
    assert_equal ["git fetch origin master", "git reset --hard origin/master"], commands
    assert_equal "dev", create.dig("with", "base")
    assert_equal "chore/sync-master-to-dev", create.dig("with", "branch")
    refute_empty create.dig("with", "token")
  end

  def test_copilot_installs_the_contract_workflows_pinned_openspec
    pins = [["copilot-setup-steps", "copilot-setup-steps"], %w[openspec contracts]].map do |file, name|
      steps = unconditional_steps(workflow(file).dig("jobs", name))
      command = only(steps) { |s| s["run"].to_s.include?("@fission-ai/openspec") }.fetch("run").strip
      assert_match(/\Anpm install -g @fission-ai\/openspec@\d+\.\d+\.\d+\z/, command)
      command
    end
    assert_equal(*pins)
  end
end
