package dev.plane

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhoneTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()
    @Test fun typeAndReviewWithoutSending() {
        screen.onNodeWithText("How can I help?").assertIsDisplayed()
        screen.onNodeWithText("Draft a message").performClick()
        screen.onAllNodes(hasSetTextAction())[0].performTextInput("Ready at five")
        screen.onNodeWithText("Review message").performScrollTo().performClick()
        screen.onNodeWithText("Ready at five").assertExists()
        screen.onNodeWithText("Edit").performClick()
        screen.onNodeWithText("Stop").performClick()
        screen.onNodeWithText("How can I help?").assertExists()
    }
    @Test fun calendarRequiresConsent() {
        screen.onNodeWithText("Find a free hour tomorrow").performClick()
        screen.onNodeWithText("Allow calendar access").assertExists()
        screen.onNodeWithText("Stop").performClick()
    }
    @Test fun loadOfflineEngine() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        Transcriber(context.assets).use { decoder ->
            var callbacks=0
            repeat(70) { decoder.ingest(ShortArray(320),320) { text,_ ->
                assertTrue(text.isBlank())
                callbacks++
            } }
            assertTrue("No streaming decode", callbacks>0)
        }
    }
    @Test fun stopwatchToDraft() {
        screen.onNodeWithContentDescription("Show commands").performClick()
        screen.onNodeWithText("Show stopwatch").performScrollTo().performClick()
        screen.onNodeWithText("Start").performClick()
        screen.onNodeWithText("Lap").performClick()
        screen.onNodeWithText("Draft last lap").performScrollTo().performClick()
        screen.onNodeWithText("Message draft").assertExists()
        screen.onNodeWithText("Lap 1 ·",substring=true).assertExists()
    }

    @Test fun labClockHandoff() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        screen.onNodeWithContentDescription("Show commands").performClick()
        screen.onNodeWithText("Open Clock").performScrollTo().performClick()
        val external = device.wait(Until.hasObject(By.pkg(java.util.regex.Pattern.compile(".*deskclock"))),5000)
        if (external) {
            println("External Clock is visible")
            device.pressBack()
        } else {
            println("Checking in-app stopwatch fallback. Current app: ${device.currentPackageName}")
            screen.onNodeWithText("Stopwatch").assertExists()
            screen.onNodeWithText("Start").assertExists()
        }
    }

    @Test fun openSystemSettings() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        screen.onNode(hasSetTextAction()).performTextInput("Open Settings")
        screen.onNodeWithContentDescription("Send request").performClick()
        try {
            assertTrue("Settings handoff failed",device.wait(Until.hasObject(By.pkg("com.android.settings")),8000))
        } finally { device.pressBack() }
    }
}
