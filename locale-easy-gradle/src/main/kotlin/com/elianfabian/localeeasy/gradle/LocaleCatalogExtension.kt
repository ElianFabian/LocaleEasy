package com.elianfabian.localeeasy.gradle

import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty

/** Options for the `localeEasyLocales` block in an Android application module. */
abstract class LocaleCatalogExtension {
	/**
	 * BCP 47 tag for the app's unqualified values resources. When unset, the plugin reads
	 * `unqualifiedResLocale` from the variant's `res/resources.properties`.
	 */
	abstract val defaultLanguage: Property<String>

	/** Generate the runtime XML catalog for follow-system fallback. Defaults to `false`. */
	abstract val generateFallbackCatalog: Property<Boolean>

	/**
	 * Install LocaleEasy if needed in the activity's process and wrap its base context.
	 * Applies to activities compiled in the app module. Defaults to `false`.
	 */
	abstract val instrumentActivities: Property<Boolean>

	/**
	 * Repair application resources before WebView navigation calls compiled in the app module.
	 * Defaults to `false`. Useful when WebViews are created outside early instrumentation.
	 *
	 * @see instrumentWebViewCreation
	 */
	abstract val instrumentWebViewLoads: Property<Boolean>

	/**
	 * Repair application resources after supported layout inflation and resource-ID content view
	 * calls compiled in the app module. Defaults to `false`.
	 *
	 * @see instrumentWebViewCreation
	 */
	abstract val instrumentWebViewInflation: Property<Boolean>

	/**
	 * Repair application resources during WebView creation in app code, supported XML inflation,
	 * and AndroidX Fragment layouts. Defaults to `false`.
	 *
	 * @see webViewContentViewActivities
	 * @see instrumentWebViewLoads
	 */
	abstract val instrumentWebViewCreation: Property<Boolean>

	/**
	 * Fully qualified activity names for early repair in direct `setContentView(Int)` calls
	 * from `onCreate(Bundle)`. AppCompat keeps its resource-ID overload. Plain activities
	 * use View Binding style inflation where supported. Defaults to an empty set.
	 * A nonempty set requires [instrumentWebViewCreation].
	 */
	abstract val webViewContentViewActivities: SetProperty<String>

	/**
	 * Show Android Lint messages explaining automatic rewrites. Defaults to `true`.
	 * Manual integration checks are controlled through Android Lint.
	 */
	abstract val showInstrumentationHints: Property<Boolean>
}
