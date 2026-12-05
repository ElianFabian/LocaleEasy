# LocaleEasy

[![JitPack](https://jitpack.io/v/ElianFabian/LocaleEasy.svg)](https://jitpack.io/#ElianFabian/LocaleEasy)

LocaleEasy is an Android library for changing the app language and observing the user preference, device languages and effective locales. The runtime supports Android 5.0 (API 21) and later. The sample includes Compose, XML activities, fragments and WebView.

Apps consuming the runtime AAR need Android `compileSdk` 35 or higher. The sample uses the runtime with Kotlin 2.2.10. Separate consumer builds were verified with Kotlin 1.8.22 and 1.9.24. The runtime AAR uses Kotlin 1.9 language and API settings. See the [compatibility checks](docs/locale-verification.md#kotlin-consumer-compatibility).

## Install the library

In `settings.gradle.kts`, add JitPack to your existing dependency repositories.

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
```

In `app/build.gradle.kts`, add the runtime dependency.

```kotlin
dependencies {
    implementation("com.github.ElianFabian:LocaleEasy:0.2.2")
}
```

## Add the Gradle plugin (optional)

If `settings.gradle.kts` already defines `pluginManagement.repositories`, make sure it includes `gradlePluginPortal()`. Gradle uses the Plugin Portal by default when you leave plugin repositories unspecified.

In `app/build.gradle.kts`, add the plugin to your existing `plugins` block and enable activity instrumentation in a separate `localeEasyLocales` block. Keep the runtime dependency from the previous section.

```kotlin
plugins {
    id("io.github.elianfabian.localeeasy") version "0.2.2"
}

localeEasyLocales {
    instrumentActivities.set(true)
}
```

With this option, the plugin sets up localization for activities compiled in the app module. Use the [manual activity setup](#integrate-activities) if you skip the plugin. The plugin is tested with AGP 9.2.1. [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.elianfabian.localeeasy/0.2.2) · [Gradle integration options](docs/locale-preference-api.md#optional-gradle-integration)

### Plugin options

| Option | Default | When to use it |
| --- | --- | --- |
| `instrumentActivities` | `false` | Initialize LocaleEasy in each process when its first instrumented activity attaches and localize activity contexts. |
| `defaultLanguage` | Reads `unqualifiedResLocale` from `res/resources.properties` when available | Declare the language of unqualified `res/values/` resources directly in Gradle. |
| `generateFallbackCatalog` | `false` | Generate the runtime XML catalog that LocaleEasy uses in Follow System mode. |
| `instrumentWebViewCreation` | `false` | Repair application resource locales as soon as a WebView is created through a covered constructor or XML inflation path. |
| `instrumentWebViewInflation` | `false` | Repair application resource locales after a supported layout inflation call returns. |
| `instrumentWebViewLoads` | `false` | Repair application resource locales before supported navigation calls, for example when an SDK creates the WebView and the app calls `loadUrl()`. |
| `webViewContentViewActivities` | Empty set | Opt specific activities into early repair for supported `setContentView(layoutId)` calls in `onCreate()`. Use fully qualified activity names and enable `instrumentWebViewCreation`. |
| `showInstrumentationHints` | `true` | Set to `false` to hide the informational Android Lint messages about automatic rewrites. |

See the guide for [catalog settings](docs/locale-preference-api.md#optional-gradle-language-catalog) and [WebView examples](docs/locale-preference-api.md#optional-webview-repair).

## Try it in this checkout

Open the root project in Android Studio or run `./gradlew :app:assembleDebug`. The sample uses `implementation(project(":locale-easy"))` and applies the optional activity plugin. See the [integration guide](docs/locale-preference-api.md) for the Gradle and AndroidX Startup setup.

AndroidX Startup installs LocaleEasy. Use its Kotlin extensions on the main thread:

```kotlin
import com.elianfabian.locale_easy.LocaleEasy
import com.elianfabian.locale_easy.followSystem
import com.elianfabian.locale_easy.setAppLocale
import java.util.Locale

val locales = LocaleEasy.getInstance()
locales.setAppLocale(Locale.FRENCH)
locales.followSystem()
```

Collect `preference`, `systemLocaleList`, and `effectiveLocaleList` from your UI with lifecycle-aware collection. By default, LocaleEasy applies the selection and schedules recreation of participating activities. UI restoration and drawing then proceed through the Android lifecycle.

## Integrate activities

Wrap the activity base context manually:

```kotlin
override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(LocaleEasy.getInstance().localizedContext(newBase))
}
```

The optional Gradle plugin inserts the wrap for activities compiled in the application module. Activities supplied directly by other modules can use the manual integration where they are defined. See the [plugin setup and scope](docs/locale-preference-api.md#optional-gradle-integration).

Starting with plugin 0.2.2, activity instrumentation initializes LocaleEasy when the first instrumented activity attaches in each process, including activities with a separate `android:process`. If you integrate activities manually or use an earlier plugin, call `LocaleEasy.install(this)` from your registered `Application.onCreate()` in secondary processes. Initialize there as well if your app needs LocaleEasy before any instrumented activity attaches. LocaleEasy's observable state is process-local.

If language changes originate in a ViewModel, enable `android.lint.enable.add("LocaleEasyCheckAllActivityContexts")` in the app's Gradle script to check every activity declaration for manual integration.

For WebViews, use [early repair](docs/locale-preference-api.md#optional-webview-repair) when the app creates or inflates the WebView. The [optional navigation fallback](docs/locale-preference-api.md#webview-navigation-fallback) is useful when a dependency creates the WebView and the app calls `loadUrl()`.

Use `localizedContext(context)` at the point of use for notifications, workers, and other resource lookups. Pass an explicit `Locale` or ordered `List<Locale>` when the text needs to follow someone else's language preferences.

## Choose which language state to read

| Property | Meaning |
| --- | --- |
| `preference` | The saved language preference, backed by Android when sync is enabled |
| `localeState` | A snapshot of the related locale properties from one update |
| `effectiveLocaleList` | Ordered locales LocaleEasy passes to Android. A missing translation can use the unqualified resource even when a later locale has a translation. |
| `systemLocaleList` | The device's ordered languages, regardless of the app's selection |
| `localeCatalog` | The resource catalog read at startup. An unconfigured catalog has no default and an empty list. |
| `initialAppLocale` | The first-run locale applied through `setInitialLocale()`, or null if none was recorded |
| `selectedAndroidAppLocaleList` | The ordered per-app languages saved by Android. Empty means System default. Null means API 32 or earlier. |
| `selectedAndroidAppLocale` | The first entry in the Android selection, or null if unset or unavailable |
| `androidSupportedLocaleList` | Android Settings picker configuration. `Unsupported` before API 33, `NotConfigured` without a usable configuration, or `Configured(locales)`. |

See the [API and usage examples](docs/locale-preference-api.md) and [verification results](docs/locale-verification.md).

See [Android locale pitfalls](docs/android-locale-pitfalls.md) for the behavior observed across Android versions, including activity recreation and WebView initialization.

## Android per-app languages

The ordered selection setters, `selectedAndroidAppLocaleList`, and the sync option are available from version `0.2.0`.

### Make languages available in Android Settings

On Android 13 and later, the system picker reads your app's `LocaleConfig`. With Android Gradle Plugin 8.1+, generate it from your language resources in the app module.

```kotlin
android {
    androidResources {
        generateLocaleConfig = true
    }
}
```

In `app/src/main/res/resources.properties`, declare the language of the unqualified `res/values/` resources.

```properties
unqualifiedResLocale=en
```

For example, `values-fr/strings.xml` contributes French. AGP generates the XML and the merged manifest reference. Generation can also pick up translations from dependencies. The sample filters its packaged locales to the languages it provides in `strings.xml`. To maintain the picker yourself, turn off generation and point `android:localeConfig` to a hand-written `<locale-config>` resource. The LocaleEasy fallback catalog is configured independently. [Android documentation](https://developer.android.com/guide/topics/resources/app-languages)

On Android 14+, `setAndroidSupportedLocaleList()` replaces the options shown in Android Settings. Android saves the override separately from the packaged XML. Pass an empty list to configure zero languages or `null` to return to the packaged configuration. Android can remove saved app locales excluded by the resulting configuration. [Android `LocaleManager` reference](https://developer.android.com/reference/android/app/LocaleManager#setOverrideLocaleConfig(android.app.LocaleConfig)) · [Android implementation](https://android.googlesource.com/platform/frameworks/base/+/965f10c926bf418fe15bf4cd2f977c0fdf790596/services/core/java/com/android/server/locales/LocaleManagerService.java)

### Share the choice between the app and Android Settings

If your app offers both an in-app picker and the Android Settings picker, enable sync so a choice made in either picker appears in both. Local recreation is the default. Add this inside `<application>` to let Android own the shared choice on API 33+. The usual LocaleEasy setters write to that choice.

```xml
<meta-data
    android:name="com.elianfabian.locale_easy.SYNC_ANDROID_APP_LOCALES"
    android:value="true" />
```

```kotlin
import com.elianfabian.locale_easy.LocaleEasy
import com.elianfabian.locale_easy.followSystem
import com.elianfabian.locale_easy.setAppLocale
import java.util.Locale

// In your language picker's Apply handler, on the main thread:
fun applyLanguage(language: Locale?) {
    val localeEasy = LocaleEasy.getInstance()
    if (language == null) localeEasy.followSystem() else localeEasy.setAppLocale(language)
}
```

On Android 13+, opting in adopts Android's existing selection, including System default. A stored local preference stays available if you later disable sync. On older versions, LocaleEasy keeps saving and applying the choice locally. With sync enabled, Android handles changes to its locale configuration. LocaleEasy refreshes participating activities when its catalog changes the effective locales and Android's merged list stays identical. If your activity declares that it handles locale changes through `android:configChanges`, its code must update the existing views for those Android configuration changes. Testing previously showed a brief black frame during some framework relaunches. Try both modes with the sample using `./gradlew :app:installDebug` and `./gradlew :app:installDebug -PsampleAndroidLocaleSync=true`. [Recreation investigation](docs/framework-window-handoff-investigation.md)

### Observe or write the Android choice explicitly

When updating an existing app to enable sync, an empty Android selection takes effect as System default even if the previous app version stored French locally. If your product promises to carry a choice across this upgrade, plan a one-time migration from the previous version's persisted choice. Preserve an existing Android selection and record completion so a later reset to System default survives restart.

Without the manifest opt-in, the choices stay independent. For example, an Italian selection in Android Settings remains Italian after a user selects French in the app. Wrapped activities display French. You can still read or explicitly update the Android choice in either mode.

```kotlin
import android.os.Build
import com.elianfabian.locale_easy.LocaleEasy
import java.util.Locale

// Collect inside a lifecycle-aware coroutine, such as repeatOnLifecycle(STARTED).
suspend fun observeAndroidLanguage(render: (String) -> Unit) {
    LocaleEasy.getInstance().selectedAndroidAppLocaleList.collect { selected ->
        render(when {
            selected == null -> "Android language settings unavailable"
            selected.isEmpty() -> "System default"
            else -> selected.joinToString { it.toLanguageTag() }
        })
    }
}

// Call on the main thread. Android Settings usually presents a single-language picker.
fun writeAndroidLanguagePreference() {
    if (Build.VERSION.SDK_INT >= 33) {
        LocaleEasy.getInstance().setSelectedAndroidAppLocaleList(listOf(Locale.FRENCH, Locale.ITALIAN))
    }
}
```

Use `setSelectedAndroidAppLocale(locale)` for one language or `setSelectedAndroidAppLocaleList(emptyList())` to clear Android's selection. An explicit write may recreate activities in either mode. For an in-app language picker that should work on every supported API, use `setAppLocale()`, `setAppLocaleList()`, and `followSystem()`.

## Publish the Gradle plugin

Set `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET` in the repository's Actions secrets. Tag the plugin release with a tag such as `plugin-0.2.2`, then run the Publish Gradle plugin workflow from `main` and enter `0.2.2`. The workflow checks that the tag matches the plugin version, runs the plugin tests and submits the plugin to the Portal. [Actions secrets](https://github.com/ElianFabian/LocaleEasy/settings/secrets/actions) · [Publish Gradle plugin](https://github.com/ElianFabian/LocaleEasy/actions/workflows/publish-plugin.yml)
