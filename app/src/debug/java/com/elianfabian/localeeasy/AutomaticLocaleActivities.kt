package com.elianfabian.localeeasy

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Bundle
import android.os.Process
import android.os.ResultReceiver
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.ConfigurationCompat
import com.elianfabian.locale_easy.LocaleEasy

class AutomaticSecondaryProcessActivity : Activity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val locales = LocaleEasy.getInstance()
		@Suppress("DEPRECATION")
		val receiver = intent.getParcelableExtra<ResultReceiver>("receiver")
		receiver?.send(RESULT_OK, Bundle().apply {
			putInt("pid", Process.myPid())
			putString("locale", ConfigurationCompat.getLocales(resources.configuration)[0]?.toLanguageTag())
			putString("effectiveLocale", locales.effectiveLocaleList.value.first().toLanguageTag())
		})
		finish()
	}
}

class AutomaticPlainLocaleActivity : Activity() {
	override fun attachBaseContext(newBase: Context) {
		val customized = newBase.createConfigurationContext(Configuration().apply {
			fontScale = 1.75f
			uiMode = Configuration.UI_MODE_NIGHT_YES
		})
		super.attachBaseContext(customized)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_locale_fixture)
	}
}

abstract class AutomaticLocaleBaseActivity : AppCompatActivity() {
	var attachCalls = 0
		private set

	final override fun attachBaseContext(newBase: Context) {
		attachCalls++
		super.attachBaseContext(ContextWrapper(newBase))
	}
}

class AutomaticAppCompatLocaleActivity : AutomaticLocaleBaseActivity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_locale_fixture)
	}
}
