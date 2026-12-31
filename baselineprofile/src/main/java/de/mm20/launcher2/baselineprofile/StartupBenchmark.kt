package de.mm20.launcher2.baselineprofile

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test

/**
 * Cold/warm startup benchmark for the launcher home screen.
 * Run on a physical device, e.g.:
 * `./gradlew :baselineprofile:connectedDefaultBenchmarkAndroidTest`
 * (exact task name depends on the variant; see `./gradlew :baselineprofile:tasks`).
 */
class StartupBenchmark {
    @get:Rule val benchmarkRule = MacrobenchmarkRule()

    @Test fun startupColdNoCompilation() = startup(CompilationMode.None())

    @Test fun startupColdPartialCompilation() =
        startup(CompilationMode.Partial())

    private fun startup(compilationMode: CompilationMode) {
        benchmarkRule.measureRepeated(
            packageName = "com.dimitris.telos.release",
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 5,
        ) {
            pressHome()
            startActivityAndWait()
        }
    }
}
