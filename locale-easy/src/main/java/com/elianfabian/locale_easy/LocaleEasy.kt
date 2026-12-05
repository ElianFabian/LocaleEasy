package com.elianfabian.locale_easy

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * App language preferences and localized resource contexts for the current process.
 * Local preferences and recreation of participating activities are the default. On API 33
 * and later, apps can opt into Android per-app language sync through application metadata.
 *
 * @see getInstance
 * @see setPreference
 * @see localizedContext
 */
public interface LocaleEasy {

	/**
	 * The app's resource language catalog, read at installation. Without a configured
	 * catalog, [LocaleCatalog.defaultLocale] is null and [LocaleCatalog.supportedLocales] is empty.
	 *
	 * @see effectiveLocaleList
	 * @see androidSupportedLocaleList
	 */
	public val localeCatalog: LocaleCatalog get() = LocaleCatalog.Empty

	/**
	 * The locale successfully applied by [setInitialLocale], or null if none was recorded.
	 * This value survives later preference changes and is separate from [LocaleCatalog.defaultLocale].
	 *
	 * @see setInitialLocale
	 */
	public val initialAppLocale: Locale?

	/**
	 * Observe related locale values together. Each value comes from a single update.
	 * Activity refresh and drawing can finish after this flow emits.
	 *
	 * @see preference
	 * @see effectiveLocaleList
	 */
	public val localeState: StateFlow<LocaleState>

	/**
	 * The current language preference. This reflects Android's selection when sync is enabled.
	 * Activity refresh and drawing can finish after this flow emits.
	 *
	 * @see setPreference
	 * @see effectiveLocaleList
	 * @see localeState
	 */
	public val preference: StateFlow<LocalePreference>

	/**
	 * The device's languages in preference order, independently of any per-app selection.
	 *
	 * @see effectiveLocaleList
	 * @see followSystem
	 */
	public val systemLocaleList: StateFlow<List<Locale>>

	/**
	 * The ordered locales used to resolve localized resources. [LocalePreference.FollowSystem]
	 * resolves [systemLocaleList] through [localeCatalog] when configured. A regional-only
	 * translation can supply a different region of the same language and script, with the catalog default
	 * as fallback if none match. [LocalePreference.AppLocales] uses the selected list and,
	 * in Android sync mode, appends device locales as fallbacks without duplicates.
	 * On API 21–23 only the first locale is applied to resources. On newer versions,
	 * Android can select a later supported locale. A missing translation in the
	 * selected language can fall back to an unqualified resource, even when a later
	 * locale has that translation. Existing views can refresh after the flow emits.
	 *
	 * @see systemLocaleList
	 * @see localizedContext
	 */
	public val effectiveLocaleList: StateFlow<List<Locale>>

	/**
	 * The primary app language saved by Android. Null when unset or before Android 13.
	 *
	 * @see selectedAndroidAppLocaleList
	 * @see setSelectedAndroidAppLocale
	 */
	public val selectedAndroidAppLocale: StateFlow<Locale?>

	/**
	 * The ordered per-app languages saved by Android. An empty list means System default.
	 * Null means API 32 or earlier. On supported versions, LocaleEasy reads this at installation,
	 * on activity resume and configuration changes, and after writes through the Android setters.
	 *
	 * @see selectedAndroidAppLocale
	 * @see setSelectedAndroidAppLocaleList
	 * @see androidSupportedLocaleList
	 */
	public val selectedAndroidAppLocaleList: StateFlow<List<Locale>?>

	/**
	 * The language configuration for the Android Settings picker, including any API 34+ override.
	 * Refreshed at installation, on activity resume and configuration changes, and after
	 * writes through the Android setters. See [AndroidSupportedLocales] for the possible values.
	 *
	 * @see setAndroidSupportedLocaleList
	 * @see selectedAndroidAppLocaleList
	 */
	public val androidSupportedLocaleList: StateFlow<AndroidSupportedLocales>

	/**
	 * Apply and save [locale] if the app has no saved preference. An explicit [followSystem]
	 * choice also counts as a saved preference. In Android sync mode, an existing or previously
	 * observed Android app language also takes precedence. Call from `Application.onCreate()`
	 * after installation to apply the locale before the first activity creates its views.
	 *
	 * @throws IllegalArgumentException if [locale] fails [LocalePreference.AppLocales] validation.
	 *
	 * @see initialAppLocale
	 * @see setPreference
	 */
	@MainThread
	public fun setInitialLocale(locale: Locale)

	/**
	 * Save and apply the app's language preference. Use [LocalePreference.FollowSystem] to
	 * follow the device languages or [LocalePreference.AppLocales] to select locales in order.
	 * With Android app language sync enabled on API 33+, writes the choice to Android Settings.
	 * Otherwise, LocaleEasy saves it locally and schedules refreshes for participating activities.
	 * Activities can refresh after this call returns.
	 *
	 * @see LocaleEasy.preference
	 * @see setAppLocale
	 * @see setAppLocaleList
	 * @see followSystem
	 * @see setSelectedAndroidAppLocaleList
	 */
	@MainThread
	public fun setPreference(preference: LocalePreference)

	/**
	 * Save the ordered per-app language list in Android Settings. Pass an empty list to select
	 * System default. Repeated locales are ignored after their first occurrence.
	 * [preference] follows this choice in sync mode and stays independent in local mode.
	 * Android may recreate activities in either mode.
	 *
	 * @throws IllegalArgumentException if a locale fails [LocalePreference.AppLocales] validation.
	 *
	 * @see selectedAndroidAppLocaleList
	 * @see setSelectedAndroidAppLocale
	 * @see setAndroidSupportedLocaleList
	 */
	@MainThread
	@RequiresApi(33)
	public fun setSelectedAndroidAppLocaleList(locales: List<Locale>)

	/**
	 * Replace the languages offered in Android Settings with a persisted runtime override.
	 * An empty list configures zero languages. Pass null to remove the override and use the
	 * packaged locale configuration again. Repeated locales are ignored after their first
	 * occurrence. Android can remove saved app locales excluded by the resulting configuration.
	 *
	 * @throws IllegalArgumentException if a locale fails [LocalePreference.AppLocales] validation.
	 *
	 * @see androidSupportedLocaleList
	 * @see setSelectedAndroidAppLocaleList
	 */
	@MainThread
	@RequiresApi(34)
	public fun setAndroidSupportedLocaleList(locales: List<Locale>?)

	/**
	 * Return a context for the current selection. Wrap an activity's base context in
	 * `attachBaseContext`, or use the result for one-off resource lookups.
	 * The Gradle plugin calls this overload when instrumenting `attachBaseContext`.
	 * Obtain a fresh context after a language change.
	 *
	 * @see effectiveLocaleList
	 * @see setPreference
	 */
	public fun localizedContext(base: Context): Context

	/**
	 * Return a context for a one-off resource lookup in [locale], independent of the saved choice.
	 *
	 * @throws IllegalArgumentException if [locale] fails [LocalePreference.AppLocales] validation.
	 *
	 * @see setAppLocale
	 */
	public fun localizedContext(base: Context, locale: Locale): Context =
		localizedContext(base, listOf(locale))

	/**
	 * Return a context for a one-off resource lookup with [locales] in preference order.
	 * Repeated locales are ignored after their first occurrence. On API 21–23, Android resources
	 * use the first locale. This lookup leaves the saved preference and the locale flows unchanged.
	 * Android applies the same resource selection rules described in [effectiveLocaleList].
	 *
	 * @throws IllegalArgumentException if [locales] fails [LocalePreference.AppLocales] validation.
	 *
	 * @see setAppLocaleList
	 */
	public fun localizedContext(base: Context, locales: List<Locale>): Context


	public companion object {
		@Volatile
		private var _instance: LocaleEasy? = null

		// The activity instrumentation also calls this to obtain the current instance.
		/**
		 * Return the initialized LocaleEasy instance.
		 *
		 * @throws IllegalStateException if LocaleEasy has yet to be installed in this process.
		 *
		 * @see install
		 */
		public fun getInstance(): LocaleEasy {
			return _instance ?: error("Attempt to access LocaleEasy instance before being initialized")
		}

		/**
		 * Install LocaleEasy for the current process. AndroidX Startup calls this by default.
		 * Activity instrumentation can call this when attaching the first activity in a process.
		 * Call from `Application.onCreate()` if your code needs the instance before then and
		 * AndroidX Startup has not installed it. Repeated main-thread calls retain the existing instance.
		 *
		 * @see getInstance
		 */
		// Activity instrumentation calls this before obtaining the localized context.
		@MainThread
		public fun install(context: Context) {
			checkMainThread()
			if (_instance == null) {
				_instance = AndroidLocaleEasy(context.applicationContext as Application)
			}
		}

		/**
		 * On API 24 and later, repair application resources if WebView initialization changes
		 * their locales. Call after creating or inflating a WebView and before reading
		 * application resources. The repair is skipped before installation, on API 21–23,
		 * and on threads other than the main thread.
		 *
		 * @see install
		 * @see localizedContext
		 */
		// The Gradle plugin inserts this call after construction or inflation and before navigation.
		public fun fixWebViewLocale() {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && Looper.myLooper() == Looper.getMainLooper()) {
				(_instance as? AndroidLocaleEasy)?.reapplyResources()
			}
		}
	}
}

/**
 * Save and apply a single locale for the app. This replaces the previous app selection.
 *
 * @throws IllegalArgumentException if [locale] fails [LocalePreference.AppLocales] validation.
 *
 * @see setAppLocaleList
 * @see followSystem
 */
@MainThread
public fun LocaleEasy.setAppLocale(locale: Locale) {
	setAppLocaleList(listOf(locale))
}

/**
 * Save and apply the app's locales in preference order. Use [followSystem] to clear the selection.
 *
 * @throws IllegalArgumentException if [locales] fails [LocalePreference.AppLocales] validation.
 *
 * @see setAppLocale
 * @see LocaleEasy.setPreference
 * @see followSystem
 */
@MainThread
public fun LocaleEasy.setAppLocaleList(locales: List<Locale>) {
	setPreference(LocalePreference.AppLocales(locales))
}

/**
 * Save the preference to follow the device's languages.
 *
 * @see LocaleEasy.systemLocaleList
 * @see LocaleEasy.setPreference
 * @see setAppLocaleList
 */
@MainThread
public fun LocaleEasy.followSystem() {
	setPreference(LocalePreference.FollowSystem)
}

/**
 * Replace the per-app selection saved by Android with a single [locale].
 *
 * @throws IllegalArgumentException if [locale] fails [LocalePreference.AppLocales] validation.
 *
 * @see LocaleEasy.selectedAndroidAppLocale
 * @see LocaleEasy.setSelectedAndroidAppLocaleList
 */
@MainThread
@RequiresApi(33)
public fun LocaleEasy.setSelectedAndroidAppLocale(locale: Locale) {
	setSelectedAndroidAppLocaleList(listOf(locale))
}
