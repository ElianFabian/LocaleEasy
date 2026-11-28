package com.elianfabian.locale_easy

import android.content.Context
import androidx.startup.Initializer

/**
 * AndroidX Startup entry point registered by the library manifest.
 *
 * @see LocaleEasy.install
 * @see LocaleEasy.getInstance
 */
public class LocaleEasyInitializer : Initializer<LocaleEasy> {

	override fun create(context: Context): LocaleEasy {
		LocaleEasy.install(context)
		return LocaleEasy.getInstance()
	}

	override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
