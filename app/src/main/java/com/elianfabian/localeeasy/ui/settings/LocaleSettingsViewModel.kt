package com.elianfabian.localeeasy.ui.settings

import androidx.lifecycle.ViewModel
import com.elianfabian.locale_easy.LocaleEasy
import com.elianfabian.locale_easy.followSystem
import com.elianfabian.locale_easy.setAppLocaleList
import java.util.Locale

class LocaleSettingsViewModel : ViewModel() {
	private val localeEasy = LocaleEasy.getInstance()

	val localeCatalog = localeEasy.localeCatalog
	val localeState = localeEasy.localeState
	val effectiveLocaleList = localeEasy.effectiveLocaleList

	fun applyLocales(locales: List<Locale>) {
		if (locales.isEmpty()) {
			localeEasy.followSystem()
		}
		else {
			localeEasy.setAppLocaleList(locales)
		}
	}
}
