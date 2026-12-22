package me.ash.reader.ui.page.home.reading

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import me.ash.reader.ui.component.webview.LocalUnhandledPageKeyHandler
import me.ash.reader.ui.component.webview.LocalWebViewCreatedForTest
import me.ash.reader.ui.component.webview.RYWebView
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Shortcuts act on the open article, and never on a letter the reader meant to type. */
@RunWith(AndroidJUnit4::class)
class ReadingKeyboardShortcutsTest {

    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val pressed = CopyOnWriteArrayList<ReadingShortcut>()
    private var webView: WebView? = null

    /** An article just opened has not been clicked, so nothing holds the focus. */
    @Test
    fun Runs_every_shortcut_when_nothing_has_focus() {
        show {}

        ReadingShortcut.entries.forEach { press(it.keyCode) }

        awaitPressed(ReadingShortcut.entries)
    }

    /** Clicking into an article gives its WebView the focus, and with it the keys. */
    @Test
    fun Runs_every_shortcut_while_the_article_has_focus() {
        showArticle("<p>Article</p>")
        focusArticle()

        ReadingShortcut.entries.forEach { press(it.keyCode) }

        awaitPressed(ReadingShortcut.entries)
    }

    /** A search holding these letters must not move through articles. */
    @Test
    fun Ignores_letters_typed_into_a_text_field() {
        var text by mutableStateOf("")
        show { TextField(text, { text = it }, Modifier.testTag("search")) }
        composeRule.onNodeWithTag("search").performClick()

        press(KeyEvent.KEYCODE_J)
        press(KeyEvent.KEYCODE_M)

        composeRule.waitUntil(TIMEOUT_MS) { text == "jm" }
        assertNothingPressed()
    }

    /** An embedded page may hold a form of its own. */
    @Test
    fun Ignores_letters_typed_into_a_field_of_the_article() {
        showArticle("<input id='field'>")
        focusArticle()
        evaluate("document.getElementById('field').focus()")
        composeRule.waitUntil(TIMEOUT_MS) {
            evaluate("document.activeElement.id") == "\"field\""
        }

        press(KeyEvent.KEYCODE_J)
        press(KeyEvent.KEYCODE_M)

        composeRule.waitUntil(TIMEOUT_MS) {
            evaluate("document.getElementById('field').value") == "\"jm\""
        }
        assertNothingPressed()
    }

    /** Combinations such as Ctrl+S belong to the system or the page. */
    @Test
    fun Ignores_keys_pressed_with_a_modifier() {
        show {}

        press(KeyEvent.KEYCODE_S, metaState = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)

        assertNothingPressed()
    }

    /** Holding a key down must not run through the article list. */
    @Test
    fun Runs_once_while_a_key_is_held() {
        show {}

        press(KeyEvent.KEYCODE_J, repeats = 5)

        awaitPressed(listOf(ReadingShortcut.NextArticle))
        SystemClock.sleep(SETTLE_MS)
        assertEquals(listOf(ReadingShortcut.NextArticle), pressed.toList())
    }

    /** The image viewer and fullscreen video cover the article a shortcut would act on. */
    @Test
    fun Ignores_keys_while_disabled() {
        show(enabled = false) {}

        press(KeyEvent.KEYCODE_J)

        assertNothingPressed()
    }

    private fun show(enabled: Boolean = true, content: @Composable () -> Unit) {
        composeRule.setContent {
            MaterialTheme {
                val handler = rememberReadingShortcutHandler(enabled) { pressed.add(it) }
                CompositionLocalProvider(LocalUnhandledPageKeyHandler provides handler) {
                    Column { content() }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(TIMEOUT_MS) { composeRule.activity.hasWindowFocus() }
    }

    private fun showArticle(html: String) {
        show {
            CompositionLocalProvider(
                LocalWebViewCreatedForTest provides { webView = it }
            ) {
                RYWebView(content = html)
            }
        }
        composeRule.waitUntil(TIMEOUT_MS) {
            webView != null &&
                evaluate("document.readyState === 'complete' && document.body.innerHTML.length > 0") ==
                    "true"
        }
    }

    private fun focusArticle() {
        composeRule.runOnUiThread { webView!!.requestFocus() }
        composeRule.waitUntil(TIMEOUT_MS) {
            composeRule.runOnUiThread { webView!!.hasFocus() }
        }
    }

    private fun evaluate(script: String): String? {
        var result: String? = null
        val answered = CountDownLatch(1)
        composeRule.runOnUiThread {
            webView!!.evaluateJavascript(script) {
                result = it
                answered.countDown()
            }
        }
        answered.await(5, TimeUnit.SECONDS)
        return result
    }

    private fun press(keyCode: Int, metaState: Int = 0, repeats: Int = 0) {
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, repeat: Int) =
            InstrumentationRegistry.getInstrumentation()
                .sendKeySync(
                    KeyEvent(
                        downTime,
                        SystemClock.uptimeMillis(),
                        action,
                        keyCode,
                        repeat,
                        metaState,
                        KeyCharacterMap.VIRTUAL_KEYBOARD,
                        0,
                        0,
                        InputDevice.SOURCE_KEYBOARD,
                    )
                )
        for (repeat in 0..repeats) send(KeyEvent.ACTION_DOWN, repeat)
        send(KeyEvent.ACTION_UP, 0)
    }

    private fun awaitPressed(expected: List<ReadingShortcut>) {
        runCatching { composeRule.waitUntil(TIMEOUT_MS) { pressed.size >= expected.size } }
        assertEquals(expected, pressed.toList())
    }

    private fun assertNothingPressed() {
        SystemClock.sleep(SETTLE_MS)
        assertEquals(emptyList<ReadingShortcut>(), pressed.toList())
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val SETTLE_MS = 1_000L
    }
}
