package com.infesto.raindrop.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Records the code paths of Raindrop's common interactions so they're compiled ahead of time
 * instead of being slow the first times they run. Run with:
 * `./gradlew :app:generateBaselineProfile`
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = "com.infesto.raindrop") {
        pressHome()
        startActivityAndWait()
        device.dismissDefaultLauncherDialog()

        val w = device.displayWidth
        val h = device.displayHeight
        // The alphabet strip on the right (clear of the edge gap)
        val scrubX = (w * 0.917).toInt()

        // Open the A-Z list by scrubbing, then scrub across the letters
        device.swipe(scrubX, (h * 0.54).toInt(), scrubX, (h * 0.79).toInt(), 40)
        device.waitForIdle()
        device.swipe(scrubX, (h * 0.52).toInt(), scrubX, (h * 0.9).toInt(), 120)
        device.waitForIdle()

        // Fling the list both ways
        repeat(2) {
            device.swipe(w / 2, (h * 0.75).toInt(), w / 2, (h * 0.25).toInt(), 5)
            device.waitForIdle()
        }
        repeat(2) {
            device.swipe(w / 2, (h * 0.25).toInt(), w / 2, (h * 0.75).toInt(), 5)
            device.waitForIdle()
        }

        // Back to the favorites
        device.pressBack()
        device.waitForIdle()

        // Long-press the home screen: a favorite's app menu, or the home menu on empty space.
        // Both offer the launcher settings.
        device.swipe(w / 2, (h * 0.33).toInt(), w / 2, (h * 0.33).toInt(), 200)
        val settings = device.wait(Until.findObject(By.text(RAINDROP_SETTINGS)), 3_000)
        if (settings != null) {
            settings.click()
            device.waitForIdle()
            // A couple of settings screens, then back to the launcher
            for (screen in listOf("Theme", "Apps")) {
                device.wait(Until.findObject(By.text(screen)), 2_000)?.let {
                    it.click()
                    device.waitForIdle()
                    device.pressBack()
                    device.waitForIdle()
                }
            }
            device.pressBack()
        } else {
            device.pressBack()
        }
        device.waitForIdle()
    }

    private fun UiDevice.dismissDefaultLauncherDialog() {
        if (wait(Until.hasObject(By.text("Set as Default Launcher")), 2_000)) {
            pressBack()
            waitForIdle()
        }
    }

    private companion object {
        val RAINDROP_SETTINGS: Pattern = Pattern.compile("Raindrop settings", Pattern.CASE_INSENSITIVE)
    }
}
