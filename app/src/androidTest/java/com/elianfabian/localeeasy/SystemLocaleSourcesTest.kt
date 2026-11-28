package com.elianfabian.localeeasy

import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.os.SystemClock
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.elianfabian.locale_easy.AndroidSupportedLocales
import com.elianfabian.locale_easy.LocaleEasy
import com.elianfabian.locale_easy.LocalePreference
import com.elianfabian.locale_easy.followSystem
import com.elianfabian.locale_easy.setAppLocaleList
import com.elianfabian.locale_easy.setSelectedAndroidAppLocale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class SystemLocaleSourcesTest {
	@Test
	fun compareSystemLocaleSourcesWithAndroidAppOverride() {
		assumeFalse(BuildConfig.ANDROID_LOCALE_SYNC)
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		val app = instrumentation.targetContext.applicationContext
		val manager = app.getSystemService(LocaleManager::class.java)
		val api = LocaleEasy.getInstance()
		val preference = api.preference.value
		val effectiveLocales = api.effectiveLocaleList.value
		val originalOverride = manager.applicationLocales
		val systemLocales = manager.systemLocales
		val overrideLocale = listOf(Locale.FRENCH, Locale.ITALIAN, Locale.JAPANESE, Locale.GERMAN)
			.first { it != systemLocales[0] && it != originalOverride[0] }
		val baselineResources = Resources.getSystem().configuration.locales
		val overrideApplied = CountDownLatch(1)
		val callback = object : ComponentCallbacks {
			override fun onConfigurationChanged(newConfig: Configuration) {
				if (newConfig.locales[0] == overrideLocale) overrideApplied.countDown()
			}

			@Deprecated("Deprecated in Android")
			override fun onLowMemory() = Unit
		}
		app.registerComponentCallbacks(callback)
		try {
			manager.applicationLocales = LocaleList(overrideLocale)
			assertTrue(
				"The app override did not reach the process configuration",
				overrideApplied.await(10, TimeUnit.SECONDS),
			)
			instrumentation.waitForIdleSync()

			val updatedResources = Resources.getSystem().configuration.locales
			val updatedSystem = manager.systemLocales
			val observedSystem = api.systemLocaleList.value
			instrumentation.sendStatus(0, Bundle().apply {
				putString("androidApi", Build.VERSION.SDK_INT.toString())
				putString("appOverride", manager.applicationLocales.toLanguageTags())
				putString("resourcesBefore", baselineResources.toLanguageTags())
				putString("resourcesAfter", updatedResources.toLanguageTags())
				putString("managerBefore", systemLocales.toLanguageTags())
				putString("managerAfter", updatedSystem.toLanguageTags())
				putString("localeEasy", observedSystem.joinToString(",") { it.toLanguageTag() })
			})
			assertEquals(LocaleList(overrideLocale), manager.applicationLocales)
			assertEquals(systemLocales, updatedSystem)
			assertEquals(List(updatedSystem.size()) { updatedSystem[it] }, observedSystem)
			runBlocking {
				withTimeout(10_000) { api.selectedAndroidAppLocale.first { it == overrideLocale } }
				manager.applicationLocales = LocaleList.getEmptyLocaleList()
				withTimeout(10_000) { api.selectedAndroidAppLocale.first { it == null } }
			}
			assertEquals(preference, api.preference.value)
			assertEquals(effectiveLocales, api.effectiveLocaleList.value)
		}
		finally {
			app.unregisterComponentCallbacks(callback)
			manager.applicationLocales = originalOverride
			instrumentation.waitForIdleSync()
		}
	}

	@Test
	fun writesAndObservesOrderedAndroidAppLocales() {
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		val app = instrumentation.targetContext.applicationContext
		val manager = app.getSystemService(LocaleManager::class.java)
		val api = LocaleEasy.getInstance()
		val originalOverride = manager.applicationLocales
		val originalPreference = api.preference.value
		val ordered = listOf(Locale.ITALIAN, Locale.FRENCH)
		try {
			instrumentation.runOnMainSync {
				api.setSelectedAndroidAppLocaleList(ordered + ordered.first())
				assertEquals(LocaleList(*ordered.toTypedArray()), manager.applicationLocales)
				assertEquals(ordered, api.selectedAndroidAppLocaleList.value)
				assertEquals(ordered.first(), api.selectedAndroidAppLocale.value)
				val expected = if (BuildConfig.ANDROID_LOCALE_SYNC) LocalePreference.AppLocales(ordered)
				else originalPreference
				assertEquals(expected, api.preference.value)

				api.setSelectedAndroidAppLocale(Locale.FRENCH)
				assertEquals(listOf(Locale.FRENCH), api.selectedAndroidAppLocaleList.value)
				api.setSelectedAndroidAppLocaleList(emptyList())
				assertEquals(LocaleList.getEmptyLocaleList(), manager.applicationLocales)
				assertEquals(emptyList<Locale>(), api.selectedAndroidAppLocaleList.value)
			}
		}
		finally {
			instrumentation.runOnMainSync {
				api.setSelectedAndroidAppLocaleList(List(originalOverride.size()) { originalOverride[it] })
			}
		}
	}

	@Test
	fun syncedActivityUsesAndroidChoiceAndInAppChangesWriteBack() {
		assumeTrue(BuildConfig.ANDROID_LOCALE_SYNC)
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		val app = instrumentation.targetContext.applicationContext
		val manager = app.getSystemService(LocaleManager::class.java)
		val api = LocaleEasy.getInstance()
		val originalOverride = manager.applicationLocales
		try {
			instrumentation.runOnMainSync { api.setAppLocaleList(listOf(Locale.FRENCH)) }
			ActivityScenario.launch(AutomaticPlainLocaleActivity::class.java).use { scenario ->
				scenario.onActivity {
					assertEquals("Chaîne Localisée: Vert", it.findViewById<TextView>(R.id.locale_fixture_label).text)
				}

				val selectedInAndroid = listOf(Locale.ITALIAN, Locale.FRENCH)
				manager.applicationLocales = LocaleList(*selectedInAndroid.toTypedArray())
				runBlocking {
					withTimeout(10_000) { api.preference.first { it == LocalePreference.AppLocales(selectedInAndroid) } }
				}
				instrumentation.waitForIdleSync()
				scenario.onActivity {
					assertEquals("Stringa Localizzata: Verde", it.findViewById<TextView>(R.id.locale_fixture_label).text)
				}
				assertEquals((selectedInAndroid + api.systemLocaleList.value).distinct(), api.effectiveLocaleList.value)

				instrumentation.runOnMainSync {
					api.setAppLocaleList(listOf(Locale.FRENCH, Locale.ITALIAN))
					assertEquals(LocaleList(Locale.FRENCH, Locale.ITALIAN), manager.applicationLocales)
					api.followSystem()
					assertEquals(LocaleList.getEmptyLocaleList(), manager.applicationLocales)
					assertEquals(LocalePreference.FollowSystem, api.preference.value)
				}
			}
		}
		finally {
			instrumentation.runOnMainSync {
				api.setSelectedAndroidAppLocaleList(List(originalOverride.size()) { originalOverride[it] })
			}
		}
	}

	@Test
	fun syncedCatalogRefreshesWhenAndroidKeepsTheSameMergedLocales() {
		assumeTrue(BuildConfig.ANDROID_LOCALE_SYNC)
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		val app = instrumentation.targetContext.applicationContext
		val manager = app.getSystemService(LocaleManager::class.java)
		val api = LocaleEasy.getInstance()
		val catalog = api.localeCatalog
		val system = api.systemLocaleList.value
		val defaultLocale = requireNotNull(catalog.defaultLocale)
		// Run with a single unsupported device locale such as de-DE.
		assumeTrue(system.size == 1 && system.single().language == "de")
		val deviceLocale = system.single()
		val originalOverride = manager.applicationLocales

		try {
			instrumentation.runOnMainSync { api.followSystem() }
			ActivityScenario.launch(AutomaticPlainLocaleActivity::class.java).use { scenario ->
				fun assertLocales(expected: Locale) {
					var actual: Locale?
					val deadline = SystemClock.elapsedRealtime() + 5_000
					do {
						instrumentation.waitForIdleSync()
						actual = null
						scenario.onActivity { actual = it.resources.configuration.locales[0] }
						if (actual == expected) break
						SystemClock.sleep(50)
					}
					while (SystemClock.elapsedRealtime() < deadline)
					assertEquals(expected, actual)
					assertEquals(expected, app.resources.configuration.locales[0])
					assertEquals(listOf(expected), api.localeState.value.effectiveLocaleList)
				}

				assertLocales(defaultLocale)
				instrumentation.runOnMainSync { api.setAppLocaleList(system) }
				assertLocales(deviceLocale)

				instrumentation.runOnMainSync { api.followSystem() }
				assertLocales(defaultLocale)

				instrumentation.runOnMainSync { api.setAppLocaleList(system) }
				assertLocales(deviceLocale)
				scenario.moveToState(Lifecycle.State.CREATED)
				manager.applicationLocales = LocaleList.getEmptyLocaleList()
				scenario.moveToState(Lifecycle.State.RESUMED)
				assertLocales(defaultLocale)
			}
		}
		finally {
			instrumentation.runOnMainSync {
				api.setSelectedAndroidAppLocaleList(List(originalOverride.size()) { originalOverride[it] })
			}
		}
	}

	@Test
	@SdkSuppress(minSdkVersion = 34)
	fun supportedLocaleListReflectsCurrentAndroidConfig() {
		val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
		val manager = app.getSystemService(LocaleManager::class.java)
		val api = LocaleEasy.getInstance()
		val originalConfig = manager.overrideLocaleConfig
		val originalSelection = manager.applicationLocales
		val originalSupported = api.androidSupportedLocaleList.value
		val originalPreference = api.preference.value
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		val selected = List(originalSelection.size()) { originalSelection[it] }
		try {
			val first = (listOf(Locale.FRENCH, Locale.ENGLISH) + selected).distinct()
			instrumentation.runOnMainSync {
				api.setAndroidSupportedLocaleList(first + first.first())
				assertEquals(AndroidSupportedLocales.Configured(first), api.androidSupportedLocaleList.value)
			}
			manager.applicationLocales = LocaleList(Locale.FRENCH)
			runBlocking { withTimeout(10_000) { api.selectedAndroidAppLocale.first { it == Locale.FRENCH } } }
			instrumentation.runOnMainSync {
				api.setAndroidSupportedLocaleList(emptyList())
				assertEquals(AndroidSupportedLocales.Configured(emptyList()), api.androidSupportedLocaleList.value)
				val expectedPreference = if (BuildConfig.ANDROID_LOCALE_SYNC) LocalePreference.FollowSystem
				else originalPreference
				assertEquals(expectedPreference, api.preference.value)
			}
			runBlocking { withTimeout(10_000) { api.selectedAndroidAppLocale.first { it == null } } }
			instrumentation.runOnMainSync {
				api.setAndroidSupportedLocaleList(null)
				val declared = LocaleConfig(app).supportedLocales
				assertEquals(
					AndroidSupportedLocales.Configured(List(declared!!.size()) { declared[it] }),
					api.androidSupportedLocaleList.value
				)
			}
		}
		finally {
			instrumentation.runOnMainSync {
				val locales = originalConfig?.supportedLocales
				api.setAndroidSupportedLocaleList(locales?.let { List(it.size()) { index -> it[index] } })
			}
			if (manager.applicationLocales != originalSelection) {
				manager.applicationLocales = originalSelection
			}
		}
		assertEquals(originalSupported, api.androidSupportedLocaleList.value)
	}

	@Test
	@SdkSuppress(minSdkVersion = 34)
	fun platformConfigWrittenElsewhereIsReadWhenAnActivityResumes() {
		val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
		val manager = app.getSystemService(LocaleManager::class.java)
		val api = LocaleEasy.getInstance()
		val originalConfig = manager.overrideLocaleConfig
		val selection = manager.applicationLocales
		val languages = (listOf(Locale.GERMAN) + List(selection.size()) { selection[it] }).distinct()
		ActivityScenario.launch(AutomaticPlainLocaleActivity::class.java).use { scenario ->
			try {
				scenario.moveToState(Lifecycle.State.CREATED)
				manager.overrideLocaleConfig = LocaleConfig(LocaleList(*languages.toTypedArray()))
				scenario.moveToState(Lifecycle.State.RESUMED)
				assertEquals(AndroidSupportedLocales.Configured(languages), api.androidSupportedLocaleList.value)
			}
			finally {
				manager.overrideLocaleConfig = originalConfig
				if (manager.applicationLocales != selection) manager.applicationLocales = selection
				scenario.moveToState(Lifecycle.State.CREATED)
				scenario.moveToState(Lifecycle.State.RESUMED)
			}
		}
	}
}
