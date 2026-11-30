package com.elianfabian.localeeasy

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.webkit.WebView
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.elianfabian.locale_easy.LocaleEasy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 24)
class LocaleBackendComparisonTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()
	private val output = File(instrumentation.targetContext.filesDir, "locale-comparison")

	@Test
	fun compareLocaleBackend() {
		val phase = InstrumentationRegistry.getArguments().getString("comparisonPhase")
		assumeTrue(phase == "change" || phase == "cold")
		assertTrue("Use the sampleLocaleComparison build option", BuildConfig.LOCALE_COMPARISON.isNotEmpty())
		if (BuildConfig.LOCALE_COMPARISON == "appcompat") {
			assertTrue(runCatching { LocaleEasy.getInstance() }.isFailure)
		}
		output.mkdirs()
		val result = JSONObject().put("backend", BuildConfig.LOCALE_COMPARISON).put("pid", Process.myPid())
		try {
			ActivityScenario.launch(LocaleComparisonActivity::class.java).use { scenario ->
				if (phase == "change") changeLanguage(scenario, result)
				else checkColdStartAndWebView(scenario, result)
			}
		}
		finally {
			File(output, "$phase.json").writeText(result.toString(2))
			instrumentation.sendStatus(0, Bundle().apply { putString("localeComparison", result.toString()) })
		}
	}

	private fun changeLanguage(scenario: ActivityScenario<LocaleComparisonActivity>, result: JSONObject) {
		lateinit var original: LocaleComparisonActivity
		scenario.onActivity {
			assertEquals("Localized String: Green", it.label)
			original = it
			it.findViewById<EditText>(R.id.locale_fixture_input).setText("activity draft")
			val dialog = LocaleComparisonDialog()
			dialog.showNow(it.supportFragmentManager, DIALOG)
			dialog.input.setText("dialog draft")
		}
		instrumentation.waitForIdleSync()
		val capture = FrameCapture()
		val trigger = SystemClock.elapsedRealtimeNanos()
		var translated = trigger
		try {
			scenario.onActivity { it.selectLanguage(Locale.FRENCH) }
			val deadline = SystemClock.elapsedRealtime() + 10_000
			var found = false
			while (!found && SystemClock.elapsedRealtime() < deadline) {
				scenario.onActivity { found = it.label == FRENCH }
				if (!found) SystemClock.sleep(30)
			}
			translated = SystemClock.elapsedRealtimeNanos()
			SystemClock.sleep(400) // Sample the settled window as well.
			scenario.onActivity {
				val dialogs = it.supportFragmentManager.fragments.filterIsInstance<LocaleComparisonDialog>()
				val dialog = dialogs.singleOrNull()
				val activityInput = it.findViewById<EditText>(R.id.locale_fixture_input).text.toString()
				val dialogInput = dialog?.dialog?.findViewById<EditText>(R.id.locale_fixture_input)?.text?.toString()
				val dialogLabel = dialog?.dialog?.findViewById<TextView>(R.id.locale_fixture_label)?.text?.toString()
				result.put("recreated", it !== original)
					.put("activityText", it.label)
					.put("dialogText", dialogLabel ?: JSONObject.NULL)
					.put("activityInput", activityInput)
					.put("dialogInput", dialogInput ?: JSONObject.NULL)
					.put("dialogCount", dialogs.size)
					.put("applicationText", it.application.getString(R.string.string_resource_example))
					.put("localizedApplicationText", it.localizedApplicationText())
				assertNotSame(original, it)
				assertEquals(FRENCH, it.label)
				assertEquals(FRENCH, it.localizedApplicationText())
				assertEquals("activity draft", activityInput)
				assertEquals(1, dialogs.size)
				assertEquals("dialog draft", dialogInput)
				assertEquals(FRENCH, dialogLabel)
			}
		}
		finally {
			result.put("translatedObservedMs", (translated - trigger) / 1_000_000.0)
			capture.finish(trigger, translated, result)
		}
	}

	private fun checkColdStartAndWebView(scenario: ActivityScenario<LocaleComparisonActivity>, result: JSONObject) {
		scenario.onActivity { activity ->
			result.put("firstScreen", activity.label)
			assertEquals(FRENCH, activity.label)
			assertEquals(FRENCH, activity.localizedApplicationText())
			result.put("beforeWebView", readResources(activity))
			val view = WebView(activity)
			try {
				val provider = if (android.os.Build.VERSION.SDK_INT >= 26) WebView.getCurrentWebViewPackage()
				else null
				result.put("provider", provider?.versionName)
					.put("afterWebView", readResources(activity))
				if (BuildConfig.LOCALE_COMPARISON != "appcompat") {
					LocaleEasy.fixWebViewLocale()
					result.put("afterLocaleEasyRepair", readResources(activity))
				}
			}
			finally {
				view.destroy()
			}
			assertEquals(FRENCH, activity.localizedApplicationText())
		}
	}

	private fun readResources(activity: LocaleComparisonActivity) = JSONObject()
		.put("activity", activity.getString(R.string.string_resource_example))
		.put("application", activity.application.getString(R.string.string_resource_example))
		.put("localizedApplication", activity.localizedApplicationText())

	private inner class FrameCapture {
		private val running = AtomicBoolean(true)
		private val ready = CountDownLatch(1)
		private val samples = mutableListOf<Frame>()
		private val worker = Thread {
			while (running.get()) {
				val start = SystemClock.elapsedRealtimeNanos()
				val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: continue
				val end = SystemClock.elapsedRealtimeNanos()
				val small = Bitmap.createScaledBitmap(bitmap, 180, 400, false)
				bitmap.recycle()
				samples.add(Frame(start, end, small))
				ready.countDown()
				SystemClock.sleep(20)
			}
		}.apply { start() }

		init {
			if (!ready.await(5, TimeUnit.SECONDS)) {
				running.set(false)
				error("Screenshot sampler did not start")
			}
		}

		fun finish(trigger: Long, translated: Long, report: JSONObject) {
			running.set(false)
			worker.join(5_000)
			assertTrue("Screenshot sampler did not stop", !worker.isAlive)
			val metrics = JSONArray()
			var blackCount = 0
			var transitionCount = 0
			val frames = File(output, "frames").apply { mkdirs() }
			for ((index, frame) in samples.withIndex()) {
				val duringTransition = frame.end >= trigger && frame.start <= translated
				val dark = darkFraction(frame.bitmap)
				if (duringTransition) {
					transitionCount++
					if (dark > 0.9) blackCount++
				}
				val name = "frame-%03d.png".format(index)
				File(frames, name).outputStream().use { frame.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
				frame.bitmap.recycle()
				metrics.put(JSONObject().put("file", name)
					.put("startMs", (frame.start - trigger) / 1_000_000.0)
					.put("endMs", (frame.end - trigger) / 1_000_000.0)
					.put("darkFraction", dark))
			}
			report.put("samples", samples.size).put("transitionSamples", transitionCount)
				.put("mostlyBlackTransitionSamples", blackCount)
			File(output, "frames.json").writeText(metrics.toString(2))
		}

		private fun darkFraction(bitmap: Bitmap): Double {
			// Exclude system bars and the screen edges. All variants use the same light theme.
			var dark = 0
			for (y in 40 until 370) {
				for (x in 10 until 170) {
					val color = bitmap.getPixel(x, y)
					if (android.graphics.Color.red(color) < 24 && android.graphics.Color.green(color) < 24 &&
						android.graphics.Color.blue(color) < 24) dark++
				}
			}
			return dark / (330.0 * 160)
		}
	}

	private data class Frame(val start: Long, val end: Long, val bitmap: Bitmap)

	private companion object {
		const val DIALOG = "locale-comparison-dialog"
		const val FRENCH = "Chaîne Localisée: Vert"
	}
}
