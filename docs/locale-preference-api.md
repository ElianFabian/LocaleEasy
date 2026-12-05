# Locale preference API

`LocalePreference` describes the user's choice. `effectiveLocaleList` resolves that choice to an ordered list for Android's resource selection. Android may select a later supported language. Missing translations can still come from the app's unqualified resources. Activity recreation and view refresh can finish after the locale flows emit.

```kotlin
import com.elianfabian.locale_easy.LocaleEasy
import com.elianfabian.locale_easy.LocalePreference
import com.elianfabian.locale_easy.followSystem
import com.elianfabian.locale_easy.setAppLocale
import com.elianfabian.locale_easy.setAppLocaleList
import kotlinx.coroutines.flow.collect
import java.util.Locale

fun applyLanguageChoice(orderedSelection: List<Locale>) {
    val localeEasy = LocaleEasy.getInstance()
    when (orderedSelection.size) {
        0 -> localeEasy.followSystem()
        1 -> localeEasy.setAppLocale(orderedSelection.single())
        else -> localeEasy.setAppLocaleList(orderedSelection)
    }
}

suspend fun observePreference(onPreference: (LocalePreference) -> Unit) {
    LocaleEasy.getInstance().preference.collect { onPreference(it) }
}
```

Use the setters in a main-thread handler. Collect the flows in a lifecycle-aware coroutine for UI, and read their `.value` for a one-off lookup. See the [example for observing Android's selection](../README.md#observe-or-write-the-android-choice-explicitly).

`AppLocales` is a data class with value equality, `copy()`, and destructuring. It requires a nonempty ordered list whose locales round-trip as BCP 47 tags with a language. LocaleEasy copies the list when applying it and keeps the first occurrence of each locale. Use `FollowSystem` to reset the choice. Passing the same normalized preference again leaves the existing activity in place.

In local mode, startup restores the preference before exposing effective locales. Storage uses BCP 47 language tags and accepts legacy underscore region tags on read. Startup normalizes previously stored duplicates and recovers from missing or invalid overrides by following the system. A reset clears the local override. In Android sync mode, startup reads the per-app selection from Android.

### Read the locale properties

| Property | Value |
| --- | --- |
| `preference` | Observable app language choice, backed by Android when sync is enabled |
| `localeState` | The related observable locale values in a single snapshot |
| `systemLocaleList` | Observable device languages, in preference order |
| `effectiveLocaleList` | Observable ordered list for resource resolution. On API 21–23, resources use its first locale. |
| `selectedAndroidAppLocale` | Observable primary app language saved by Android. Null before API 33 or when Android has no app language set. |
| `selectedAndroidAppLocaleList` | Observable ordered choice saved by Android. Null before API 33. An empty list means System default. |
| `androidSupportedLocaleList` | Observable Android Settings picker configuration. `Unsupported` before API 33, `NotConfigured` without a usable configuration and `Configured(locales)` otherwise. |
| `localeCatalog` | The resource catalog read at startup. Its default can be null. |
| `initialAppLocale` | The locale applied by `setInitialLocale()`, or null if none was recorded |

`androidSupportedLocaleList` reads Android's effective `LocaleConfig` at startup, on activity resume, on configuration changes, and after writes through LocaleEasy's Android setters. On API 34+, call `setAndroidSupportedLocaleList(listOf(Locale.ENGLISH, Locale.FRENCH))` on the main thread to change the picker and refresh the observable values. Pass `emptyList()` for a configured picker with zero languages, or `null` to restore the APK declaration. Android can remove saved app locales excluded by the resulting configuration. Direct platform writes made while an activity is already resumed are reflected on the next refresh. [Android locale configuration](https://developer.android.com/reference/android/app/LocaleConfig) · [Android implementation](https://android.googlesource.com/platform/frameworks/base/+/965f10c926bf418fe15bf4cd2f977c0fdf790596/services/core/java/com/android/server/locales/LocaleManagerService.java)

`selectedAndroidAppLocaleList` is refreshed at startup, when activities resume, after relevant configuration changes, and after LocaleEasy writes the Android selection. By default, the list can change independently of `preference`. If Android saves Italian and LocaleEasy has French selected, the Android list contains Italian and wrapped screens use French. With [Android per-app language sync](../README.md#share-the-choice-between-the-app-and-android-settings), `preference` reflects the Android selection and `effectiveLocaleList` includes device fallback locales after an explicit Android selection.

`followSystem()`, `setAppLocale()`, and `setAppLocaleList()` are Kotlin extensions over `setPreference()`. To check whether the app follows the system, compare `preference.value` with `LocalePreference.FollowSystem`. An empty list is valid for the Android selection setter and selects System default there. For the LocaleEasy preference, call `followSystem()` to clear the selection.

## Android integration

AndroidX Startup now installs LocaleEasy automatically. Calling `install()` again is safe and retains the same instance and subscriptions. Applications that opt out can remove only LocaleEasy's initializer metadata and call `LocaleEasy.install(this)` from `Application.onCreate()`:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <application>
        <provider android:name="androidx.startup.InitializationProvider"
            android:authorities="${applicationId}.androidx-startup" tools:node="merge">
            <meta-data android:name="com.elianfabian.locale_easy.LocaleEasyInitializer"
                tools:node="remove" />
        </provider>
    </application>
</manifest>
```

```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LocaleEasy.install(this)
    }
}
```

Register `MyApplication` as the application class in the manifest.

Installation and locale mutations must run on the main thread. In local mode, LocaleEasy updates application resources before publishing a new local preference and writes it to disk asynchronously. In sync mode, a flow can reflect the saved Android selection before Android delivers the new resource configuration. In both modes, view recreation and the first translated frame can come later. Requests made from a collector while a change is being published are applied after that update, before the outer update returns.

Collect `localeState` when a screen needs values from the same update. For a one-off read, take `val state = localeEasy.localeState.value` and read the properties from that value. The sample settings sheet collects this snapshot for its picker and summaries. Use the individual flows for consumers that only need one field.

### Optional initial language

With automatic initialization, an app that wants French on its first launch can make this call from `Application.onCreate()`, before its first activity opens.

```kotlin
LocaleEasy.getInstance().setInitialLocale(Locale.FRENCH)
```

The call applies and saves French if there is no saved preference. It is safe to repeat on each launch. A saved language and an explicit `followSystem()` choice both take precedence, including preferences written by earlier LocaleEasy versions. In sync mode, an Android selection that is currently set or that LocaleEasy has already seen takes precedence too. Android exposes the same empty list before a first choice and after an external reset. If an external choice was set and cleared before LocaleEasy observed it, `setInitialLocale()` can still apply. Without an initial language or a saved preference, LocaleEasy follows the system.

Read `LocaleEasy.getInstance().initialAppLocale` to retrieve the locale that `setInitialLocale()` applied. It survives restarts and later preference changes, including a reset to Follow system. It returns `null` when no initial locale was recorded, including installs that applied an initial locale before this property existed.

### Optional Gradle language catalog

The companion plugin generates BCP 47 language tags in the app's `BuildConfig`. Apply it in the Android application module and declare the language of the unqualified `res/values` resources.

```kotlin
plugins {
    id("com.android.application")
    id("io.github.elianfabian.localeeasy") version "0.2.2"
}

localeEasyLocales {
    defaultLanguage.set("en")
}
```

`BuildConfig.DEFAULT_LANGUAGE` contains the declared tag. `BuildConfig.SUPPORTED_LANGUAGES` starts with that tag and adds the distinct tags from the app variant's static `values-*` directories that contain strings, plurals, string arrays or their typed aliases. The plugin enables `BuildConfig` in the app module. When `defaultLanguage` is unset, it reads `unqualifiedResLocale` from `res/resources.properties`. If you use the plugin only for activity or WebView instrumentation, the default declaration is optional and the two language fields are omitted when it is absent. The catalog describes app source resources. Translation coverage, resource filters, and installed Play language splits determine what Android can resolve on a device.

#### Use the catalog for Follow system

Declare the default language through `unqualifiedResLocale` or `defaultLanguage` and enable XML catalog generation in the app module. XML catalog generation is off by default.

```kotlin
localeEasyLocales {
    generateFallbackCatalog.set(true)
}
```

LocaleEasy loads the catalog resource at startup. The sample picker reads `LocaleEasy.getInstance().localeCatalog.supportedLocales`. Without a generated or manually supplied catalog, the list is empty and `defaultLocale` returns null.

While following the system, LocaleEasy matches device languages and scripts in system preference order. A language-wide translation or a matching region preserves the requested locale. When only other regions match, LocaleEasy uses the first matching catalog entry and removes duplicate results. For example, a device requesting en-US uses en-GB when that is the only English translation. This can also change regional formatting in the localized context. Use systemLocaleList when formatting specifically for the device region. It uses `defaultLocale` when none match. The stored preference stays `FollowSystem`, and subsequent system changes can select another language. Explicit app choices bypass the catalog. For example, an app with English fallback resources can call `setInitialLocale(Locale.FRENCH)` to save French on its first launch. A later explicit `followSystem()` uses English whenever the device has no matching language.

With Android sync enabled, changing between an explicit selection and Follow system can leave Android's merged locale list identical while changing LocaleEasy's catalog resolution. In that case LocaleEasy updates application resources and schedules a refresh of participating activities whose locale list has changed.

The [library installation](../README.md#install-the-library) and [plugin setup](../README.md#add-the-gradle-plugin-optional) show where to declare their repositories. This checkout resolves the plugin through `pluginManagement.includeBuild("locale-easy-gradle")`. To test a local plugin build in another project, run `./gradlew -p locale-easy-gradle publishToMavenLocal` and add `mavenLocal()` to the consumer's `pluginManagement.repositories`. The plugin is verified with the project's AGP version.

An app can also supply the catalog directly as `src/main/res/xml/locale_easy_catalog.xml`. The default locale is included in the supported list automatically. List the other languages the app wants to offer.

```xml
<locale-catalog defaultLocale="en">
    <locale tag="fr" />
    <locale tag="it" />
</locale-catalog>
```

### Activity integration

LocaleEasy uses **local activity recreation by default**, including on API 33+. It owns the persisted preference, updates application resources, and supplies localized activity contexts. With Android per-app language sync on API 33+, Android owns the saved preference and handles changes to its merged locale list. LocaleEasy handles catalog changes that leave that list identical. Automatic framework locale recreation exposed a gap with no visible app surface in the tested configuration. [Android per-app language sync](../README.md#share-the-choice-between-the-app-and-android-settings) · [Recreation investigation](framework-window-handoff-investigation.md)

#### Manual integration

Wrap the base context in `attachBaseContext()` when LocaleEasy should manage the language of an entire activity. This runs before `onCreate()`, so the activity starts with the selected resources when it inflates layouts and reads strings. LocaleEasy also uses that wrapper to identify which activities to recreate after a language change. For an individual resource lookup, call `localizedContext()` at the point of use, as shown below.

```kotlin
override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(LocaleEasy.getInstance().localizedContext(newBase))
}
```

This works with plain `Activity`, `ComponentActivity`, and `AppCompatActivity`; AppCompat is not required by the library. LocaleEasy updates application resources and queues one refresh per started, wrapped activity when its selection is stale. Stopped activities refresh when started again, and finishing/destroyed activities are skipped. Rapid requests made before the queued refresh executes use the latest selection. Unwrapped third-party activities are not enrolled automatically.

#### Optional Gradle integration

Apply the LocaleEasy Gradle plugin in the application module and enable `instrumentActivities`. Keep the LocaleEasy runtime dependency in that module.

```kotlin
plugins {
    id("com.android.application")
    id("io.github.elianfabian.localeeasy") version "0.2.2"
}

localeEasyLocales {
    instrumentActivities.set(true)
}
```

The option defaults to `false`. It inserts the `localizedContext()` call when the app is compiled. Existing `attachBaseContext()` methods are preserved, and subclasses inherit the integration through their normal call to `super`. Code before the superclass call runs first. LocaleEasy carries forward public resource configuration differences it can observe, such as custom night mode or font scale. When creating a configuration context, it treats values equal to the inherited configuration as inherited, since Android exposes the resolved values. The automatic option works without a configured default language or a generated XML catalog.

Instrumentation applies to classes compiled in the application module. Activities provided directly by another module or dependency can use manual integration in their own code. If an external superclass has a final `attachBaseContext()`, the plugin skips that hierarchy with a build warning.

Starting with version 0.2.2, the plugin also initializes LocaleEasy immediately before wrapping the base context. Both steps use `instrumentActivities`. The first instrumented activity in a secondary process can start without an explicit `install()` call. AndroidX Startup can still initialize the default process earlier. Keep that earlier initialization or call `install()` explicitly if code uses LocaleEasy before the first instrumented activity, including in `Application.onCreate()` or before calling `super.attachBaseContext()`. With an earlier plugin or manual integration, initialize secondary processes explicitly. In local mode, live preference changes are scoped to the process that makes them.

The sample enables activity instrumentation in `app/build.gradle.kts`. Its main and XML sample activities use the plugin to supply their localized contexts.

#### Optional WebView repair

Use `instrumentWebViewCreation` for WebViews created by a covered XML inflation or constructed directly in app code, including an `AndroidView` factory in Compose. Leave the navigation hook disabled for these paths.

The construction, post-inflation, and navigation hooks all use `LocaleEasy.fixWebViewLocale()`. Each option runs the same repair at a different point.

##### WebView navigation fallback

Enable `instrumentWebViewLoads` in the Android application module when a WebView is created outside the instrumented paths and your app owns the navigation call. For example, an SDK can create the WebView internally and return it for your app to load a URL.

```kotlin
localeEasyLocales {
    instrumentWebViewLoads.set(true)
}
```

The setting defaults to `false` and can be enabled on its own. The plugin inserts `LocaleEasy.fixWebViewLocale()` before direct calls to `WebView.loadUrl()` (with or without headers), `loadData()`, and `loadDataWithBaseURL()` compiled in the application module. Calls inside the dependency are outside this hook. From runtime `0.2.0`, the helper skips repair before installation, on API 21–23, and on a secondary Looper. Navigation continues on the WebView's own thread.

For manual integration with an SDK, call `LocaleEasy.fixWebViewLocale()` as soon as the SDK hands the WebView back, before reading application resources. When the app owns creation, call it immediately after construction or inflation. A repair at navigation time only helps later resource reads. For activity UI, use the localized activity context to look up strings.

##### XML inflation and WebView creation

For XML layouts, the experimental option below performs the check automatically when an instrumented inflation call returns.

```kotlin
localeEasyLocales {
    instrumentWebViewInflation.set(true)
}
```

`instrumentWebViewInflation` defaults to `false` and works independently of `instrumentWebViewLoads`. It checks application resources after successful calls to `LayoutInflater.inflate()` and `Activity.setContentView(layoutResId)` in the app module, including the inflation call in View Binding classes generated there. The check runs on the main thread from API 24 onward and skips calls made before LocaleEasy is installed. It also runs for layouts without WebViews, since the plugin instruments the inflation call rather than individual XML elements. The option requires a LocaleEasy runtime version that supports it. Used on its own, the inflation hook runs after the layout returns. A view constructor that runs earlier can read from its localized context.

For earlier repair, `instrumentWebViewCreation.set(true)` is an independent experimental option. It repairs resources when a WebView or subclass constructor called from the app module returns, including direct construction in a Compose `AndroidView` factory. For explicit `LayoutInflater.inflate()` calls, including generated View Binding calls in the app module, it inflates with a clone of the inflater. The clone preserves the existing public factory and handles both standard WebView tags and fully qualified WebView subclasses declared in XML. A subclass can come from a dependency and use the normal public `(Context, AttributeSet)` XML constructor. Repair runs as soon as the view is created, before subsequent XML elements are inflated.

The same option instruments the default `onCreateView` of AndroidX `Fragment`. A class declared with `Fragment(R.layout.some_layout)` or `DialogFragment(R.layout.some_layout)` keeps the original inflater context, container, and `attachToRoot = false`. An override that inflates its own layout is covered through the app's explicit `LayoutInflater.inflate()` or generated View Binding call.

This option is disabled by default and requires a matching LocaleEasy runtime. It clones the inflater for each supported call on the main thread from API 24 onward, including layouts without a WebView. If the public factory leaves a WebView tag unhandled, the clone creates the requested WebView class. An activity that supplies its own WebView for those tags through an `onCreateView()` fallback can use the post-inflation and load options. The load hook can still repair resources when a WebView created elsewhere is navigated from the app module.

To include a direct `setContentView(layoutResId)` call from an activity's `onCreate(Bundle)`, opt that activity in by its fully qualified name.

```kotlin
localeEasyLocales {
    instrumentWebViewCreation.set(true)
    webViewContentViewActivities.add("com.example.PaymentActivity")
}
```

On API 24 and later, an opted-in AppCompat activity still calls the original resource-ID overload. The plugin instruments the inflater call inside AppCompat's delegate and gives it the original content parent. AppCompat still prepares the window, attaches the layout, and calls its content-changed callback. This preserves layout parameters and supports `<merge>`. The delegate integration was verified with AppCompat 1.7.1. An incompatible AppCompat delegate fails the build when the plugin cannot find its inflation call.

For a plain activity, the option retains View Binding style inflation because the platform window's inflater call is outside the build. It inflates without a parent and passes the result to `setContentView(view)`, which can change root layout parameters and skips the resource-ID overload. A plain activity with a `<merge>` root keeps its original call. Explicit `super.setContentView(...)` calls and calls inside other methods stay outside the opt-in. The separate inflation option can repair later reads after those calls return. The sample defaults to early repair and exposes `-PsampleWebViewFallbacks=true` to build it with both fallback hooks enabled.

The LocaleEasy AAR includes informational Android Lint checks for the options enabled in the active build variant.

| Inspection | Where it appears |
| --- | --- |
| `LocaleEasyActivityContextRewrite` | The activity declaration if the plugin creates `attachBaseContext`, or the existing override if the plugin wraps its base context argument. |
| `LocaleEasyContentViewRewrite` | Direct `setContentView(Int)` calls in `onCreate(Bundle)` of activities opted into `webViewContentViewActivities`. Its message describes the AppCompat or plain Activity route. |
| `LocaleEasyLayoutInflationRewrite` | Supported `LayoutInflater.inflate()` calls and app-generated View Binding inflation calls. With the post-inflation hook enabled, it also covers `Activity.setContentView(Int)`. |
| `LocaleEasyFragmentLayoutRewrite` | AndroidX `Fragment(layoutId)` and `DialogFragment(layoutId)` constructor calls when early repair is enabled. |
| `LocaleEasyWebViewConstructionRewrite` | A WebView or WebView subclass constructor call when early repair is enabled. |
| `LocaleEasyWebViewLoadRewrite` | `loadUrl()`, `loadData()` or `loadDataWithBaseURL()` on a WebView when the navigation fallback is enabled. The message explains when the fallback is useful and when early repair is enough. |

Hover over an underlined call in Android Studio to read the explanation, or run `./gradlew :app:lintDebug` for the debug report. The source code can stay as written.

To hide the messages that explain automatic rewrites in Android Studio and lint reports, set:

```kotlin
localeEasyLocales {
    showInstrumentationHints.set(false)
}
```

The AAR also ships informational checks for manual integrations. These work without the plugin and are independent of `showInstrumentationHints`. Each check can be disabled by ID through the app's Android lint configuration. [Lint suppression options](https://googlesamples.github.io/android-custom-lint-rules/usage/lintxml.md.html)

| Inspection | Where it appears |
| --- | --- |
| `LocaleEasyManualActivityContext` | An Activity calls a LocaleEasy preference setter and lint finds neither automatic activity integration nor a localized `attachBaseContext()` in its hierarchy. Activities that only display content or observe the language are outside this check. |
| `LocaleEasyManualWebViewCreation` | Code creates a WebView without early instrumentation or an immediate manual repair that lint can recognize. The message recommends repair when code subsequently reads application resources. |
| `LocaleEasyManualWebViewInflation` | A resource-ID inflation, View Binding inflation, content view, or AndroidX Fragment layout constructor resolves to a local layout containing a WebView. The message distinguishes repair after inflation from the earlier repair needed when a later view can read localized resources during inflation. |

Lint can miss code routed through helpers, dynamic resource IDs, or layouts owned by a dependency. Pair the AAR with the matching plugin version for reliable detection when rewrite hints are silenced. Older plugin versions can omit all instrumentation metadata in that mode.

This setting defaults to `true`. Instrumentation and other Android Lint checks keep running when the hints are hidden.

#### Configuration changes

Android owns recreation for system configuration events. Apps that opt out through `configChanges` remain responsible for updating their own views for those events. Use one locale owner; independently changing AppCompatDelegate or framework app locales can conflict with LocaleEasy's current context strategy. Bundle needed translations or arrange their download before selecting them in language-split app bundles.

The sample home screen shows the effective locales and the languages with a `strings.xml` file in the sample's resource source sets. **Open State & Controls** shows device locales, the LocaleEasy catalog and its default. On API 33+, it also shows the selection saved by Android and the current options in Android Settings. The Android section opens the app-language screen in Settings. The sample uses local mode by default. Build with `-PsampleAndroidLocaleSync=true` to share the selection between both pickers on API 33 and later.

Tap languages in the LocaleEasy picker to add them in preference order. Tap a selected language again to remove it. Removing the final language or selecting **Follow system** clears the pending selection. Tap **Apply changes** to save the selection or follow the device languages if it is empty. Dismissing the panel discards pending edits.

LocaleEasy recreates the activity through Android's lifecycle. Normal activity and fragment saved-state contracts apply. The sample gives its programmatic ComposeView a stable ID to support saved navigation state.

On Android 7.0 (API 24) and later, `fixWebViewLocale()` repairs the application resource locale if it differs from LocaleEasy's selection. Call it on the main thread after WebView initialization if the provider reset that locale. On earlier versions the helper returns before inspecting the resources. The sample uses early repair by default and keeps a manual repair button that also reloads its local HTML fixture. The optional navigation hook is a fallback when the WebView was created outside the instrumented paths, such as by reflection or in a dependency. In the tested XML and Compose paths, early repair kept application resource reads in the selected language through the first navigation with the load hook disabled. See the [WebView verification results](locale-verification.md#webview-resource-repair-and-page-state).

### Use `localizedContext()` outside an activity

Pass the context you already have to `localizedContext()` when building user-facing text. Obtain it at the point of use so the lookup picks up the current LocaleEasy preference.

To prepare text in a recipient's preferred language, pass that locale explicitly:

```kotlin
val recipientContext = LocaleEasy.getInstance().localizedContext(context, recipientLocale)
val title = recipientContext.getString(R.string.order_ready_title, orderNumber)
```

If the recipient has several preferences, pass a nonempty list in order:

```kotlin
val recipientContext = LocaleEasy.getInstance().localizedContext(
    context,
    listOf(Locale.CANADA_FRENCH, Locale.ENGLISH),
)
```

LocaleEasy keeps the first occurrence of each locale and passes the list to Android for resource resolution on API 24 and later. On API 21–23 it applies only the first locale.

For example, consider an app with an English default, a French title in `values-fr/`, and a message translated only in `values-de/`. With `[fr, de]`, Android can select French and return the English message from `values/`. With `[qaa, de]`, where the app has zero resources for the test language `qaa`, Android 7.0 and 16 selected German in this fixture. Android decides how to resolve a missing resource after choosing the locale configuration. [Android resource resolution](https://developer.android.com/guide/topics/resources/multilingual-support)

The explicit lookup leaves the current preference, activity lifecycle and observable locale state intact. Use the single-argument overload for activity integration.

#### Build a notification

Call this helper from a service, receiver, or worker with an existing notification channel ID.

```kotlin
import android.app.Notification
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import com.elianfabian.locale_easy.LocaleEasy

fun buildOrderReadyNotification(
    context: Context,
    channelId: String,
    @DrawableRes smallIcon: Int,
    orderNumber: String,
): Notification {
    val localized = LocaleEasy.getInstance().localizedContext(context)
    return NotificationCompat.Builder(context, channelId)
        .setSmallIcon(smallIcon)
        .setContentTitle(localized.getString(R.string.order_ready_title, orderNumber))
        .build()
}
```

#### Resolve a plural in a WorkManager worker

This example assumes the app already uses WorkManager. The worker generates a label when the job runs. The second `count` passed to `getQuantityString()` supplies the value for the number placeholder.

```kotlin
import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.elianfabian.locale_easy.LocaleEasy

class UnreadMessageLabelWorker(context: Context, parameters: WorkerParameters) :
    Worker(context, parameters) {
    override fun doWork(): Result {
        val count = inputData.getInt("unread_count", 0)
        val localized = LocaleEasy.getInstance().localizedContext(applicationContext)
        val label = localized.resources.getQuantityString(R.plurals.unread_messages, count, count)
        return Result.success(workDataOf("label" to label))
    }
}
```

Define the resource IDs in the app, for example in `res/values/strings.xml`, and add translations in the corresponding language folders.

```xml
<resources>
    <string name="order_ready_title">Order %1$s is ready</string>
    <plurals name="unread_messages">
        <item quantity="one">%1$d unread message</item>
        <item quantity="other">%1$d unread messages</item>
    </plurals>
</resources>
```

A string already built keeps its original language. If you need to show it again after the user changes languages, resolve it again using a fresh localized context.

## API and implementation review

The [library roadmap](library-roadmap.md) updates implementation priority with the API 24 input, cold-start and re-entrant collector results. It includes acceptance checks for the API behavior described below.

Reviewed on 2026-11-22 against the checked-out library and the upstream APIs below. LocaleEasy's core use case is an in-app language picker that exposes the selected preference as state and refreshes participating Android activities. Its ordered preferences and lifecycle-aware refresh already cover more of that workflow than a resource-only locale setter.

| Reference | What it adds to the comparison |
| --- | --- |
| [Lingver source](https://raw.githubusercontent.com/YarikSOffice/lingver/master/library/src/main/java/com/yariksoffice/lingver/Lingver.kt) | Accepts a first-launch locale and a custom `LocaleStore`. Its public setters use a single locale and the caller refreshes already-fetched locale-dependent content. LocaleEasy has ordered preferences, reactive state, and activity refresh. |
| [Akexorcist Localization](https://github.com/akexorcist/Localization) | The archived library offers a first-launch language, locale-change hooks, and examples for services and broadcast receivers. Its activity delegate also defers back-stack refresh until the activity returns. LocaleEasy's equivalent resource lookup already uses `localizedContext()`. |
| [AndroidX AppCompat and Android per-app languages](https://developer.android.com/guide/topics/resources/app-languages) | Integrates the system language picker with app preferences on API 33+ and supports Android's language splits and backup integration. [AppCompat's legacy setter](https://developer.android.com/reference/androidx/appcompat/app/AppCompatDelegate#setApplicationLocales(androidx.core.os.LocaleListCompat)) applies through the delegate on older Android releases. LocaleEasy gives a plain activity the same explicit integration as an AppCompat activity and keeps local recreation as its default. |
| [Localazy SDK](https://localazy.com/docs/android/localazy-android-library) | Exposes a catalog of locales and a resolved locale for its translation dataset. It also supports dynamically delivered translations. These are useful reference points for a language picker, while translation delivery can stay with the application or provider. |

### Priorities

1. **Verify the published dependency metadata.** A minimal Android consumer assembled with `implementation(project(":locale-easy"))` once the library exported `kotlinx-coroutines-core` with `api`. Repeat the check against the published artifact when publication is configured. [Gradle dependency visibility](https://docs.gradle.org/current/userguide/java_library_plugin.html#sec:java_library_separation)
2. **Keep a host-owned language catalog.** Distinguish supported choices, installed translations, and the preferred ordered locale list. On a Play language-split build, arrange delivery before selecting a language whose resources are absent. On API 21–23, LocaleEasy stores the full preference list and applies the first locale to Android resources. [Android language delivery](https://developer.android.com/guide/playcore/feature-delivery/on-demand#lang_resources)
3. **Keep resource lookup close to where text is built.** When creating a notification or a worker result, use `LocaleEasy.getInstance().localizedContext(context).getString(R.string.description)`. A custom wrapper keeps the selection it was created with. Obtain a fresh wrapper after a later selection. The preference store and flows are scoped to one app process.
4. **Wait for concrete consumers before expanding persistence or refresh.** Profile-backed storage would need an initialization contract across AndroidX Startup and synchronous `attachBaseContext()`. Validate any in-place refresh on a screen that owns all its localized content and state before exposing a library API. The Pixel factory experiment built content twice and lost editor state. [View-factory comparison](recreation-comparison.md)

## Verification

Unit tests cover validation, data-class copying/destructuring, immutable copies, value equality, preference resolution, language-tag persistence, legacy region tags, and corrupt-storage recovery.

The executed emulator checks and remaining manual/device coverage are recorded in [the verification report](locale-verification.md). Additional device verification remains required for:

1. Select French on an English device, restart the process without clearing data, and verify the initial screen and newly opened sample activities use French.
2. Select follow-system, change system language, and verify effective languages and visible resources update. Repeat with a custom selection and verify it remains fixed.
3. Select a language in the sample picker and tap **Apply changes**. Then select **Follow System Locale** and apply again. Verify the preference resets to `FollowSystem` and survives restart.
4. Reapply the same selection and verify no additional refresh. Check both XML and Compose screens.

The [reliability checklist](locale-reliability-checklist.md) records implementation status separately from broader device acceptance.
