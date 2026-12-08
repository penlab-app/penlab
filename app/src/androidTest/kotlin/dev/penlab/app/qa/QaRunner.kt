package dev.penlab.app.qa

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner

/**
 * The QA suite's runner. Its only job beyond the standard runner: refuse to run against anything but the side-by-side
 * copy `dev.penlab.app.qa`. A debug build without the id suffix is `dev.penlab.app`, signed like the real app; running
 * the suite there would write into the real library. Gradle and tools/qa.sh check this too; this is the last line.
 */
class QaRunner : AndroidJUnitRunner() {
  override fun onCreate(arguments: Bundle?) {
    val target = targetContext.packageName
    if (target != QA_PACKAGE) {
      throw IllegalStateException("The QA suite runs only against $QA_PACKAGE, not $target. Build with -Ppenlab.idSuffix=.qa (tools/qa.sh).")
    }
    super.onCreate(arguments)
  }

  /**
   * Isolation checks, the wipe of the copy's own library and the preferences (plugins switched off) happen here, before
   * any test or activity starts, so nothing in the copy can scan or bind a plugin app first. If a check fails, the run
   * stops here and the report shows every area NOT RUN.
   */
  override fun onStart() {
    Qa.prepare()
    super.onStart()
  }

  companion object {
    const val QA_PACKAGE = "dev.penlab.app.qa"
  }
}
