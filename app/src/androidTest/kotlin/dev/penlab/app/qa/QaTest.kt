package dev.penlab.app.qa

import android.os.SystemClock
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import java.io.File
import org.junit.AssumptionViolatedException
import org.junit.Rule
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** The release-QA area a test belongs to; `tools/qa.sh` groups results by it (one PASS/FAIL line per area). */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Area(val name: String)

/**
 * Base for the suite's tests: records each result in `results.tsv` (area, test, status, time, message), takes a
 * screenshot when a test fails, and gives the test a running app ([app]) that is closed afterwards.
 */
abstract class QaTest {
  @get:Rule(order = 0)
  val evidence = Evidence()

  @get:Rule(order = 1)
  val compose: ComposeTestRule = createEmptyComposeRule()

  @get:Rule(order = 2)
  val appRule = AppRule { compose }

  val app: QaApp get() = checkNotNull(appRule.app) { "the app is not running" }

  /** Starts the app again (for tests that closed it on purpose); the rule closes the new one at the end. */
  fun relaunch(): QaApp = appRule.relaunch(compose)
}

/** Launches the app before the test, screenshots it if the test fails, and closes it after. */
class AppRule(private val compose: () -> ComposeTestRule) : TestRule {
  var app: QaApp? = null
    private set

  fun relaunch(rule: ComposeTestRule): QaApp {
    app?.let { runCatching { it.close() } }
    return QaApp.launch(rule).also { app = it }
  }

  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        app = QaApp.launch(compose())
        try {
          base.evaluate()
        } catch (t: Throwable) {
          if (t !is AssumptionViolatedException) runCatching { app?.shot("FAIL-${description.testClass.simpleName}-${description.methodName}") }
          throw t
        } finally {
          runCatching { app?.close() }
          app = null
        }
      }
    }
}

/** Writes one line per test to `<outDir>/results.tsv`. */
class Evidence : TestRule {
  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        val area = description.getAnnotation(Area::class.java)?.name ?: description.testClass.getAnnotation(Area::class.java)?.name ?: "Other"
        val started = SystemClock.uptimeMillis()
        var status = "PASS"
        var message = ""
        try {
          base.evaluate()
        } catch (e: AssumptionViolatedException) {
          status = "SKIP"
          message = e.message.orEmpty()
          throw e
        } catch (t: Throwable) {
          status = "FAIL"
          message = "${t.javaClass.simpleName}: ${t.message}"
          throw t
        } finally {
          val ms = SystemClock.uptimeMillis() - started
          val clean = message.replace('\t', ' ').replace('\n', ' ').take(400)
          synchronized(Evidence::class.java) {
            File(Qa.outDir, "results.tsv").appendText("$area\t${description.testClass.simpleName}.${description.methodName}\t$status\t$ms\t$clean\n")
          }
        }
      }
    }
}
