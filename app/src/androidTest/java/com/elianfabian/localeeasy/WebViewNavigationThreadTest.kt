package com.elianfabian.localeeasy

import android.os.Handler
import android.os.HandlerThread
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 24)
class WebViewNavigationThreadTest {
	@Test
	fun instrumentedNavigationWorksOnTheWebViewsOwnLooper() {
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		// Run by itself so the provider's first WebView is created on this Looper.
		assumeTrue(InstrumentationRegistry.getArguments().getString("webViewNavigationThread") == "true")
		assumeTrue(BuildConfig.WEB_VIEW_FALLBACKS)
		val thread = HandlerThread("webview-navigation-test").apply { start() }
		val handler = Handler(thread.looper)
		val completion = CountDownLatch(1)
		var failure: Throwable? = null
		var view: WebView? = null

		try {
			handler.post {
				try {
					view = WebView(instrumentation.targetContext.applicationContext).apply {
						webViewClient = object : WebViewClient() {
							override fun onPageFinished(view: WebView, url: String) {
								completion.countDown()
							}
						}
						// Only calls compiled into the app go through the plugin's load hook.
						ComposeWebViewFixtureActivity.loadFixtureData(this)
					}
				}
				catch (error: Throwable) {
					failure = error
					completion.countDown()
				}
			}
			assertTrue("WebView navigation never completed", completion.await(20, TimeUnit.SECONDS))
			failure?.let { throw it }
		}
		finally {
			handler.post { view?.destroy() }
			thread.quitSafely()
		}
	}
}
