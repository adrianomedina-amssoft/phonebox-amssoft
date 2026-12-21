package net.oxog.phonebox.deskpanel

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArticleDialogTest {
    private val gone = object : RenderProcessGoneDetail() {
        override fun didCrash() = true
        override fun rendererPriorityAtExit() = 0
    }

    @Test
    fun browserFailureKeepsArticleVisibleAndRetryHidesOldAddress() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val release = java.util.concurrent.CountDownLatch(1)
        val first = java.util.concurrent.atomic.AtomicBoolean(true)
        val dialog = ArticleDialog(activity, {
            if (first.getAndSet(false)) "https://tecnoblog.net/post" else {
                release.await()
                null
            }
        }, {})
        dialog.show()
        try {
            val container = dialog.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LinearLayout
            val header = container.getChildAt(0) as LinearLayout
            val browser = header.getChildAt(2)
            val clock = shadowOf(Looper.getMainLooper())
            val deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos()
            while (browser.visibility != View.VISIBLE && System.nanoTime() < deadline) {
                Thread.sleep(10)
                clock.idle()
            }
            assertEquals(View.VISIBLE, browser.visibility)
            val page = container.getChildAt(2) as WebView
            page.webViewClient.onPageCommitVisible(page, "https://tecnoblog.net/post")
            shadowOf(activity.application).checkActivities(true)
            browser.performClick()
            assertEquals("Nenhum navegador disponível.", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
            assertEquals(View.VISIBLE, page.visibility)
            page.webViewClient.onRenderProcessGone(page, gone)
            header.getChildAt(1).performClick()
            assertEquals(View.GONE, browser.visibility)
        } finally {
            dialog.dismiss()
            release.countDown()
        }
    }

    @Test
    fun deadRendererIsRemovedAndRetryBuildsAFreshView() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialog = ArticleDialog(activity, { "https://tecnoblog.net/" }, {})
        dialog.show()
        try {
            val container = dialog.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LinearLayout
            val original = container.getChildAt(2) as WebView
            assertTrue(original.webViewClient.onRenderProcessGone(original, gone))
            assertNull(original.parent)
            assertEquals("Não foi possível abrir a matéria.", (container.getChildAt(1) as TextView).text.toString())
            assertTrue(dialog.isShowing)
            val retry = (container.getChildAt(0) as LinearLayout).getChildAt(1)
            assertEquals(View.VISIBLE, retry.visibility)
            retry.performClick()
            assertNotSame(original, container.getChildAt(2) as WebView)
        } finally {
            dialog.dismiss()
        }
    }

    @Test
    fun visiblePageStaysReadableDuringLaterNavigationEvents() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val release = java.util.concurrent.CountDownLatch(1)
        val dialog = ArticleDialog(activity, { release.await(); null }, {})
        dialog.show()
        try {
            val container = dialog.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LinearLayout
            val page = container.getChildAt(2) as WebView
            val url = "https://tecnoblog.net/"
            val clock = shadowOf(Looper.getMainLooper())
            page.webViewClient.onPageCommitVisible(page, url)
            page.webViewClient.onPageFinished(page, url)
            page.webViewClient.onPageStarted(page, url, null)
            clock.idleFor(Duration.ofSeconds(45))
            assertEquals(View.VISIBLE, page.visibility)
            assertEquals(View.GONE, container.getChildAt(1).visibility)
            assertEquals(View.GONE, (container.getChildAt(0) as LinearLayout).getChildAt(1).visibility)
        } finally {
            dialog.dismiss()
            release.countDown()
        }
    }

    @Test
    fun stalledLookupShowsRetry() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val release = java.util.concurrent.CountDownLatch(1)
        val dialog = ArticleDialog(activity, { release.await(); null }, {})
        dialog.show()
        try {
            val container = dialog.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as LinearLayout
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(21))
            assertEquals(View.VISIBLE, (container.getChildAt(0) as LinearLayout).getChildAt(1).visibility)
            val original = container.getChildAt(2)
            assertEquals("O site ainda está carregando.", (container.getChildAt(1) as TextView).text.toString())
            assertEquals(View.VISIBLE, original.visibility)
            (container.getChildAt(0) as LinearLayout).getChildAt(1).performClick()
            assertNotSame(original, container.getChildAt(2))
            assertEquals("Carregando matéria…", (container.getChildAt(1) as TextView).text.toString())
            assertEquals(View.GONE, (container.getChildAt(0) as LinearLayout).getChildAt(1).visibility)
        } finally {
            dialog.dismiss()
            release.countDown()
        }
    }
}
