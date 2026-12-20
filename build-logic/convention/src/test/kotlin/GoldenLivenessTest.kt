import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GoldenLivenessTest {
    @Test
    fun skippedScreenshotCannotCoverACommittedImage(@TempDir fixture: File) {
        val repository = File(System.getProperty("workeeper.repository"))
        repository.resolve("gradle/golden-gate.gradle.kts").copyTo(fixture.resolve("golden-gate.gradle.kts"))
        fixture.resolve("settings.gradle.kts").writeText("""rootProject.name = "golden-fixture"""")
        fixture.resolve("build.gradle.kts").writeText("""apply(from = "golden-gate.gradle.kts")""")
        val images = fixture.resolve("src/test/snapshots/images").apply { mkdirs() }
        images.resolve("first.png").createNewFile()
        images.resolve("second.png").createNewFile()
        val report = fixture.resolve("build/test-results/testDebugUnitTest/TEST-Golden.xml")
        report.parentFile.mkdirs()
        val runner = GradleRunner.create().withProjectDir(fixture)
            .withGradleInstallation(File(System.getProperty("workeeper.gradleInstallation")))
            .withArguments(":assertGoldenLiveness", "--rerun-tasks", "--no-build-cache", "--no-configuration-cache")

        val xml = """<testsuite name="example.golden.Check"><testcase/><testcase><skipped/></testcase></testsuite>"""
        report.writeText(xml)
        val failed = runner.buildAndFail()
        assertEquals(TaskOutcome.FAILED, failed.task(":assertGoldenLiveness")?.outcome)
        assertTrue(failed.output.contains("1 golden test case(s) executed but 2 golden image(s)"), failed.output)
        report.writeText(xml.replace("<skipped/>", ""))
        assertEquals(TaskOutcome.SUCCESS, runner.build().task(":assertGoldenLiveness")?.outcome)
    }
}
