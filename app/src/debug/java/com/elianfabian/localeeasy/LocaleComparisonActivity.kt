package com.elianfabian.localeeasy

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.DialogFragment
import com.elianfabian.locale_easy.LocaleEasy
import com.elianfabian.locale_easy.followSystem
import com.elianfabian.locale_easy.setAppLocale
import java.util.Locale

class LocaleComparisonActivity : AppCompatActivity() {
	override fun attachBaseContext(newBase: Context) {
		val context = if (BuildConfig.LOCALE_COMPARISON in setOf("local", "sync")) {
			LocaleEasy.getInstance().localizedContext(newBase)
		} else newBase
		super.attachBaseContext(context)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_locale_fixture)
	}

	val label: String
		get() = findViewById<TextView>(R.id.locale_fixture_label).text.toString()

	fun selectLanguage(locale: Locale?) {
		if (BuildConfig.LOCALE_COMPARISON == "appcompat") {
			val locales = if (locale == null) LocaleListCompat.getEmptyLocaleList()
			else LocaleListCompat.create(locale)
			AppCompatDelegate.setApplicationLocales(locales)
		} else {
			val localeEasy = LocaleEasy.getInstance()
			if (locale == null) localeEasy.followSystem() else localeEasy.setAppLocale(locale)
		}
	}

	fun localizedApplicationText(): String {
		val context = if (BuildConfig.LOCALE_COMPARISON == "appcompat") {
			ContextCompat.getContextForLanguage(applicationContext)
		} else LocaleEasy.getInstance().localizedContext(applicationContext)
		return context.getString(R.string.string_resource_example)
	}
}

class LocaleComparisonDialog : DialogFragment() {
	val input: EditText
		get() = requireDialog().findViewById(R.id.locale_fixture_input)

	override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
		val builder = AlertDialog.Builder(requireContext())
		val content = layoutInflater.cloneInContext(builder.context).inflate(R.layout.activity_locale_fixture, null)
		return builder.setView(content).create()
	}
}
