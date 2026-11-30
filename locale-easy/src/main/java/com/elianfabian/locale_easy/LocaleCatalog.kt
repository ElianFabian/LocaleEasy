package com.elianfabian.locale_easy

import android.content.Context
import androidx.core.os.LocaleListCompat
import org.xmlpull.v1.XmlPullParser
import java.util.Collections
import java.util.Locale

/**
 * The languages declared by the app's generated or manually supplied resource catalog.
 * LocaleEasy uses this catalog to resolve device languages in follow-system mode.
 *
 * @see LocaleEasy.localeCatalog
 * @see LocaleEasy.androidSupportedLocaleList
 */
public class LocaleCatalog internal constructor(
	/** The declared language of unqualified resources, or null when there is no usable catalog. */
	public val defaultLocale: Locale?,
	supportedLocales: List<Locale>,
) {
	/** The distinct declared locales with [defaultLocale] first, or an empty list without a catalog. */
	public val supportedLocales: List<Locale> =
		Collections.unmodifiableList((listOfNotNull(defaultLocale) + supportedLocales).distinct())

	internal fun resolveSystemLocales(systemLocales: List<Locale>): List<Locale> {
		val fallback = defaultLocale ?: return systemLocales
		return systemLocales.mapNotNull { desired ->
			val matches = supportedLocales.filter { LocaleListCompat.matchesLanguageAndScript(it, desired) }
			// A language-wide translation can serve the user's region and formatting preferences.
			// With only regional translations, request an actual packaged region even on Android 5.
			if (matches.any { it.country.isEmpty() || it.country == desired.country }) desired
			else matches.firstOrNull()
		}.distinct().ifEmpty { listOf(fallback) }
	}

	internal companion object {
		val Empty = LocaleCatalog(null, emptyList())

		fun read(context: Context): LocaleCatalog =
			context.resources.getXml(R.xml.locale_easy_catalog).use { parser ->
				var event = parser.next()
				while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) {
					event = parser.next()
				}
				if (event == XmlPullParser.END_DOCUMENT) return Empty
				val defaultLocale = parser.getAttributeValue(null, "defaultLocale")?.let(::parseLocaleTag)
					?: return Empty
				val locales = buildList {
					while (parser.next() != XmlPullParser.END_DOCUMENT) {
						if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
							parser.getAttributeValue(null, "tag")?.let(::parseLocaleTag)?.let(::add)
						}
					}
				}
				LocaleCatalog(defaultLocale, locales)
			}
	}
}
