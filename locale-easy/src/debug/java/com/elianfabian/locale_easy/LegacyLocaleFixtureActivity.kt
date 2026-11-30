package com.elianfabian.locale_easy

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.util.AttributeSet
import android.view.View
import android.widget.TextView

/** Minimal consumer fixture for the library's API-21 floor, independent of the sample. */
public class LegacyLocaleFixtureActivity : Activity() {
	public var webViewFactoryCalls: Int = 0
		private set

	override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet): View? {
		if (name != "WebView") return super.onCreateView(parent, name, context, attrs)
		webViewFactoryCalls++
		return DebugWebViewSubclass(context, attrs)
	}

	override fun attachBaseContext(newBase: Context) {
		super.attachBaseContext(LocaleEasy.getInstance().localizedContext(newBase))
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(TextView(this).apply {
			id = android.R.id.text1
			setText(R.string.locale_easy_fixture_label)
		})
	}
}
