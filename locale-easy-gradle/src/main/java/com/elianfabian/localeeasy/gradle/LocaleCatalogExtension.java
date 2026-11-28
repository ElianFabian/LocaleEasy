package com.elianfabian.localeeasy.gradle;

import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;

/**
 * Options for the {@code localeEasyLocales} block in an Android application module.
 */
public abstract class LocaleCatalogExtension {
    /**
     * BCP 47 tag for the app's unqualified values resources. When unset, the plugin reads
     * {@code unqualifiedResLocale} from the variant's {@code res/resources.properties}.
     */
    public abstract Property<String> getDefaultLanguage();

    /**
     * Generate the runtime XML catalog for follow-system fallback. Defaults to {@code false}.
     */
    public abstract Property<Boolean> getGenerateFallbackCatalog();

    /**
     * Wrap the base context of activities compiled in the app module. Defaults to {@code false}.
     */
    public abstract Property<Boolean> getInstrumentActivities();

    /**
     * Repair application resources before WebView navigation calls compiled in the app module.
     * Defaults to {@code false}. Useful when WebViews are created outside early instrumentation.
     *
     * @see #getInstrumentWebViewCreation()
     */
    public abstract Property<Boolean> getInstrumentWebViewLoads();

    /**
     * Repair application resources after supported layout inflation and resource-ID content view
     * calls compiled in the app module. Defaults to {@code false}.
     *
     * @see #getInstrumentWebViewCreation()
     */
    public abstract Property<Boolean> getInstrumentWebViewInflation();

    /**
     * Repair application resources during WebView creation in app code, supported XML inflation,
     * and AndroidX Fragment layouts. Defaults to {@code false}.
     *
     * @see #getWebViewContentViewActivities()
     * @see #getInstrumentWebViewLoads()
     */
    public abstract Property<Boolean> getInstrumentWebViewCreation();

    /**
     * Fully qualified activity names for early repair in direct {@code setContentView(int)}
     * calls from {@code onCreate(Bundle)}. AppCompat keeps its resource-ID overload. Plain
     * activities use View Binding style inflation where supported. Defaults to an empty set.
     * Requires {@link #getInstrumentWebViewCreation() instrumentWebViewCreation} when nonempty.
     *
     * @see #getInstrumentWebViewCreation()
     */
    public abstract SetProperty<String> getWebViewContentViewActivities();

    /**
     * Show Android Lint messages explaining automatic rewrites. Defaults to {@code true}.
     * Manual integration checks are controlled through Android Lint.
     */
    public abstract Property<Boolean> getShowInstrumentationHints();
}
