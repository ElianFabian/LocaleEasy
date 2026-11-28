package com.elianfabian.locale_easy

import java.util.Collections
import java.util.Locale

/**
 * The user's language choice. Read [LocaleEasy.effectiveLocaleList] to see how it resolves.
 *
 * @see LocaleEasy.preference
 * @see LocaleEasy.setPreference
 */
public sealed interface LocalePreference {

	/**
	 * Follow device languages, including subsequent changes. A configured catalog can
	 * filter the list and provide a fallback.
	 *
	 * @see followSystem
	 * @see LocaleEasy.localeCatalog
	 */
	public data object FollowSystem : LocalePreference

	/**
	 * Prefer [locales] in the supplied order. Treat the input list as immutable. The
	 * constructor and [copy] retain it. When LocaleEasy applies the preference, it takes
	 * an immutable copy and keeps the first occurrence of each locale.
	 *
	 * @throws IllegalArgumentException if the list is empty or contains a locale that
	 * lacks a language or cannot round-trip as a BCP 47 tag.
	 *
	 * @see FollowSystem
	 * @see setAppLocaleList
	 */
	public data class AppLocales(public val locales: List<Locale>) : LocalePreference {

		init {
			require(this.locales.isNotEmpty()) { "App locales must not be empty; use FollowSystem" }
			require(this.locales.all { parseLocaleTag(it.toLanguageTag()) == it }) {
				"App locales must have a language and round-trip as BCP 47 tags"
			}
		}

	}
}

internal fun LocalePreference.immutableCopy(): LocalePreference = when (this) {
	LocalePreference.FollowSystem -> this
	is LocalePreference.AppLocales -> copy(locales = Collections.unmodifiableList(locales.distinct()))
}

internal fun restoreLocalePreference(followSystem: Boolean, storedLocales: String?): LocalePreference {
	if (followSystem || storedLocales.isNullOrBlank()) return LocalePreference.FollowSystem
	// Migrate common legacy Locale.toString() values such as en_US and pt_BR.
	// Discard values we cannot parse strictly rather than accepting partial language tags.
	val locales = storedLocales.split(',').map { tag -> parseLocaleTag(tag.trim().replace('_', '-')) }
	return if (locales.any { it == null }) LocalePreference.FollowSystem
	else LocalePreference.AppLocales(locales.filterNotNull()).immutableCopy()
}

internal fun parseLocaleTag(tag: String): Locale? =
	runCatching { Locale.Builder().setLanguageTag(tag).build() }
		.getOrNull()?.takeIf { it.language.isNotEmpty() }
