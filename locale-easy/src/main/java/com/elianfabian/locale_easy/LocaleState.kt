package com.elianfabian.locale_easy

import java.util.Collections
import java.util.Locale

/** A single emission containing the related locale properties from the same update. */
public class LocaleState internal constructor(
	preference: LocalePreference,
	systemLocales: List<Locale>,
	catalog: LocaleCatalog,
	selectedAndroidAppLocaleList: List<Locale>? = null,
	androidSupportedLocales: AndroidSupportedLocales = AndroidSupportedLocales.Unsupported,
	syncAndroidAppLocales: Boolean = false,
) {
	/** See [LocaleEasy.preference]. */
	public val preference: LocalePreference = preference.immutableCopy()

	/** See [LocaleEasy.systemLocaleList]. */
	public val systemLocaleList: List<Locale> = Collections.unmodifiableList(ArrayList(systemLocales))

	/** See [LocaleEasy.selectedAndroidAppLocaleList]. */
	public val selectedAndroidAppLocaleList: List<Locale>? =
		selectedAndroidAppLocaleList?.let { Collections.unmodifiableList(ArrayList(it)) }

	/** See [LocaleEasy.selectedAndroidAppLocale]. */
	public val selectedAndroidAppLocale: Locale? get() = selectedAndroidAppLocaleList?.firstOrNull()

	/** See [LocaleEasy.androidSupportedLocaleList]. */
	public val androidSupportedLocaleList: AndroidSupportedLocales = when (androidSupportedLocales) {
		is AndroidSupportedLocales.Configured -> androidSupportedLocales.copy(
			locales = Collections.unmodifiableList(ArrayList(androidSupportedLocales.locales)),
		)
		else -> androidSupportedLocales
	}

	/** See [LocaleEasy.effectiveLocaleList]. */
	public val effectiveLocaleList: List<Locale> = when (val selection = this.preference) {
		LocalePreference.FollowSystem ->
			Collections.unmodifiableList(catalog.resolveSystemLocales(systemLocaleList))
		is LocalePreference.AppLocales -> if (syncAndroidAppLocales) {
			Collections.unmodifiableList((selection.locales + systemLocaleList).distinct())
		}
		else selection.locales
	}

	// Android merges the two ordered lists before deciding whether resources need to change.
	internal val androidResourceLocales = if (syncAndroidAppLocales) {
		(this.selectedAndroidAppLocaleList.orEmpty() + systemLocaleList).distinct()
	}
	else null

	internal val usesCatalogLocales: Boolean
		get() = preference == LocalePreference.FollowSystem && effectiveLocaleList != systemLocaleList

	override fun equals(other: Any?): Boolean =
		other is LocaleState && preference == other.preference && systemLocaleList == other.systemLocaleList &&
			effectiveLocaleList == other.effectiveLocaleList && selectedAndroidAppLocaleList == other.selectedAndroidAppLocaleList &&
			androidSupportedLocaleList == other.androidSupportedLocaleList

	override fun hashCode(): Int {
		var result = preference.hashCode()
		result = 31 * result + systemLocaleList.hashCode()
		result = 31 * result + effectiveLocaleList.hashCode()
		result = 31 * result + selectedAndroidAppLocaleList.hashCode()
		return 31 * result + androidSupportedLocaleList.hashCode()
	}
}
