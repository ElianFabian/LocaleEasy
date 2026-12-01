package com.elianfabian.localeeasy

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.os.ResultReceiver
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.elianfabian.locale_easy.LocaleEasy
import com.elianfabian.locale_easy.setAppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AutomaticActivityLocalizationTest {
	@Test
	fun initializesWhenTheFirstActivityAttachesInAnotherProcess() {
		assumeTrue(BuildConfig.LOCALE_COMPARISON.isEmpty())
		val target = InstrumentationRegistry.getInstrumentation().targetContext
		val done = CountDownLatch(1)
		var result: Bundle? = null
		var code = Activity.RESULT_CANCELED
		val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
			override fun onReceiveResult(resultCode: Int, resultData: Bundle) {
				code = resultCode
				result = resultData
				done.countDown()
			}
		}
		// Send the framework type because the remote process cannot load test APK classes.
		val parcel = Parcel.obtain()
		val remoteReceiver = try {
			receiver.writeToParcel(parcel, 0)
			parcel.setDataPosition(0)
			ResultReceiver.CREATOR.createFromParcel(parcel)
		}
		finally {
			parcel.recycle()
		}
		target.startActivity(Intent(target, AutomaticSecondaryProcessActivity::class.java).apply {
			addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			putExtra("receiver", remoteReceiver)
		})
		assertTrue("Secondary activity did not report its localized context", done.await(15, TimeUnit.SECONDS))
		assertEquals(Activity.RESULT_OK, code)
		val state = requireNotNull(result)
		assertNotEquals(Process.myPid(), state.getInt("pid"))
		val effectiveLocale = requireNotNull(state.getString("effectiveLocale"))
		assertEquals(effectiveLocale, state.getString("locale"))
	}

	@Test
	fun instrumentsPlainActivity() = verifyActivity(AutomaticPlainLocaleActivity::class.java)

	@Test
	fun preservesInheritedFinalAttachBaseContext() =
		verifyActivity(AutomaticAppCompatLocaleActivity::class.java)

	private fun <T : Activity> verifyActivity(activityClass: Class<T>) {
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		val api = LocaleEasy.getInstance()
		val originalPreference = api.preference.value
		try {
			instrumentation.runOnMainSync { api.setAppLocale(Locale.FRENCH) }
			ActivityScenario.launch(activityClass).use { scenario ->
				lateinit var firstActivity: T
				lateinit var firstView: TextView
				scenario.onActivity { activity ->
					firstActivity = activity
					firstView = activity.findViewById(R.id.locale_fixture_label)
					assertEquals("Chaîne Localisée: Vert", fixtureLabel(activity))
					assertHostConfiguration(activity)
					if (activity is AutomaticAppCompatLocaleActivity) assertEquals(1, activity.attachCalls)
					api.setAppLocale(Locale.forLanguageTag("es"))
				}
				val deadline = System.nanoTime() + 10_000_000_000L
				do {
					instrumentation.waitForIdleSync()
					var recreated = false
					scenario.onActivity { activity ->
						if (activity !== firstActivity) {
							assertNotSame(firstView, activity.findViewById<TextView>(R.id.locale_fixture_label))
							assertEquals("Cadena Localizada: Verde", fixtureLabel(activity))
							assertHostConfiguration(activity)
							if (activity is AutomaticAppCompatLocaleActivity) assertEquals(1, activity.attachCalls)
							recreated = true
						}
					}
					if (recreated) return
					Thread.sleep(50)
				}
				while (System.nanoTime() < deadline)
				throw AssertionError("LocaleEasy did not recreate ${activityClass.simpleName}")
			}
		}
		finally {
			instrumentation.runOnMainSync { api.setPreference(originalPreference) }
		}
	}

	private fun fixtureLabel(activity: Activity): String =
		activity.findViewById<TextView>(R.id.locale_fixture_label).text.toString()

	private fun assertHostConfiguration(activity: Activity) {
		if (activity is AutomaticPlainLocaleActivity) {
			val configuration = activity.resources.configuration
			assertEquals(1.75f, configuration.fontScale, 0f)
			assertEquals(Configuration.UI_MODE_NIGHT_YES, configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
		}
	}
}
