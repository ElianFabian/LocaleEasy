package com.elianfabian.locale_easy

import java.util.Locale

/**
 * The language configuration used by the Android Settings app-language picker.
 *
 * @see LocaleEasy.androidSupportedLocaleList
 * @see LocaleEasy.setAndroidSupportedLocaleList
 * @see LocaleEasy.selectedAndroidAppLocaleList
 */
public sealed interface AndroidSupportedLocales {
	/** The picker API is unavailable before Android 13. */
	public data object Unsupported : AndroidSupportedLocales

	/** On API 33 or later, Android found no usable locale configuration for this app. */
	public data object NotConfigured : AndroidSupportedLocales

	/** The declared or overridden languages. An empty list is a valid configuration. */
	public data class Configured(public val locales: List<Locale>) : AndroidSupportedLocales
}
