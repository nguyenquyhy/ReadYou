package me.ash.reader.ui.component.webview

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.DisplayMetrics
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import me.ash.reader.infrastructure.preference.ReadingFontsPreference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An article is scaled for the display it is shown on, whichever display the retained WebView was
 * created for.
 */
@RunWith(AndroidJUnit4::class)
class WebViewLayoutDisplayTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val appContext: Context = instrumentation.targetContext
    private lateinit var desktopDisplay: VirtualDisplay
    private lateinit var desktop: Presentation

    @Before
    fun setUp() {
        assertNotEquals(
            "The default display must differ in density from the desktop one",
            DisplayMetrics.DENSITY_MEDIUM,
            appContext.resources.displayMetrics.densityDpi,
        )
        desktopDisplay =
            appContext
                .getSystemService(DisplayManager::class.java)
                .createVirtualDisplay("desktop", 1920, 1080, DisplayMetrics.DENSITY_MEDIUM, null, 0)
        instrumentation.runOnMainSync {
            desktop = Presentation(appContext, desktopDisplay.display)
        }
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { desktop.dismiss() }
        desktopDisplay.release()
    }

    /** A WebView prewarmed for the phone's screen must not carry its density to a desktop one. */
    @Test
    fun Scales_an_article_for_the_desktop_after_prewarming_on_the_phone() {
        instrumentation.runOnMainSync { WebViewLayout.prewarm(appContext, FONT) }

        assertEquals(1f, readPixelRatio(showOnDesktop()), 0.01f)
    }

    /** Leaving an article on the phone and opening one on a desktop is a change of display too. */
    @Test
    fun Scales_an_article_for_the_desktop_after_reading_on_the_phone() {
        instrumentation.runOnMainSync { WebViewLayout.recycle(obtain(appContext)) }

        assertEquals(1f, readPixelRatio(showOnDesktop()), 0.01f)
    }

    /** Prewarming is only worth its cost if the WebView is reused where it fits. */
    @Test
    fun Reuses_the_prewarmed_WebView_on_the_display_it_was_made_for() {
        instrumentation.runOnMainSync {
            WebViewLayout.prewarm(desktop.context, FONT)
            val first = obtain(desktop.context)
            val second = obtain(desktop.context)
            WebViewLayout.recycle(first)

            assertNotSame(first, second)
            assertSame(first, obtain(desktop.context))
        }
    }

    private fun obtain(context: Context): HorizontalScrollAwareWebView =
        WebViewLayout.obtain(context, FONT, WebViewClient(context, onOpenLink = {}))

    private fun showOnDesktop(): WebView {
        lateinit var webView: WebView
        instrumentation.runOnMainSync {
            webView = obtain(desktop.context)
            desktop.setContentView(webView)
            desktop.show()
            webView.loadDataWithBaseURL("about:blank", "<p>Article</p>", "text/html", "UTF-8", null)
        }
        instrumentation.waitForIdleSync()
        return webView
    }

    private fun readPixelRatio(webView: WebView): Float {
        val answered = CountDownLatch(1)
        var ratio = Float.NaN
        instrumentation.runOnMainSync {
            webView.postDelayed(
                {
                    webView.evaluateJavascript("window.devicePixelRatio") {
                        ratio = it.toFloat()
                        answered.countDown()
                    }
                },
                1_000,
            )
        }
        check(answered.await(15, TimeUnit.SECONDS)) { "The page never reported its pixel ratio" }
        return ratio
    }

    private companion object {
        val FONT = ReadingFontsPreference.System
    }
}
