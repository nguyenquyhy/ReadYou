package me.ash.reader.ui.page.home.reading

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat

/** An action on the open article that a hardware keyboard can trigger. */
enum class ReadingShortcut(val keyCode: Int) {
    NextArticle(KeyEvent.KEYCODE_J),
    PreviousArticle(KeyEvent.KEYCODE_K),
    ToggleRead(KeyEvent.KEYCODE_M),
    ToggleStarred(KeyEvent.KEYCODE_S),
    OpenInBrowser(KeyEvent.KEYCODE_V);

    companion object {
        fun findByKeyCode(keyCode: Int): ReadingShortcut? = entries.find { it.keyCode == keyCode }
    }
}

/**
 * Reports the [ReadingShortcut] pressed on a hardware keyboard, and returns the key handler to
 * provide as `LocalUnhandledPageKeyHandler` to the article.
 *
 * Only keys that nothing else used are considered, so a letter typed into a text field, whether the
 * app's or a web page's, is never taken for a shortcut.
 */
@Composable
fun rememberReadingShortcutHandler(
    enabled: Boolean,
    onShortcut: (ReadingShortcut) -> Unit,
): (KeyEvent) -> Boolean {
    val view = LocalView.current
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnShortcut by rememberUpdatedState(onShortcut)

    val handler = remember {
        { event: KeyEvent ->
            val shortcut = ReadingShortcut.findByKeyCode(event.keyCode)
            if (!currentEnabled || shortcut == null || !event.hasNoModifiers()) {
                false
            } else {
                // A held key repeats, which would skip articles or flip a toggle back.
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    currentOnShortcut(shortcut)
                }
                true
            }
        }
    }

    DisposableEffect(view, handler) {
        val listener =
            ViewCompat.OnUnhandledKeyEventListenerCompat { _, event -> handler(event) }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
    return handler
}
