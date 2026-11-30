# LocaleEasy and AppCompat comparison

## Results on 30 November 2026

The comparison used the same light-themed AppCompat activity, XML resources, and `DialogFragment` in every build. Each run started with an English device and an unset app language, then selected French with the dialog open. AppCompat used `autoStoreLocales` and `ContextCompat.getContextForLanguage()`. LocaleEasy used either its local preference or Android sync. The AppCompat build verified that LocaleEasy had not started. Automatic activity and WebView instrumentation were disabled in all comparison builds.

All five configurations passed the two test phases. The activity and dialog translated, both text fields retained their drafts, and one dialog was restored. After force-stopping the app, the first screen was already in French. The Activity and explicitly localized application context returned French before and after the first WebView in all five configurations.

| Android API | Locale integration | Predominantly black video frames during transition | Raw application resources around first WebView |
| --- | --- | ---: | --- |
| 32 | AppCompat | 0 of 2 | English → English |
| 32 | LocaleEasy local | 0 of 2 | French → English → French after repair |
| 36 | AppCompat | 2 of 6 | French → French |
| 36 | LocaleEasy local | 0 of 4 | French → English → French after repair |
| 36 | LocaleEasy synced | 6 of 9 | French → French |

The light-themed window has mostly black content in the API 36 AppCompat and synchronized captures. The local API 36 recording shows the dialog disappearing and returning with its draft while the activity background stays visible. This reproduces the distinction between framework and local recreation on this emulator. The frame counts come from one recording per configuration. They include both endpoints, from the last clearly readable English dialog to the first clearly readable French dialog, using a threshold of more than 90% of sampled content pixels with all RGB channels below 24. System bars are outside the sampled area. The counts describe recorded frames and do not establish relative speeds or frequency across devices. No physical device was connected for this run.

On API 32, AppCompat's bare application context read English before WebView creation. Its AndroidX localized context read French throughout. The WebView provider changed LocaleEasy local's bare application context back to English on both emulators, and the explicit repair restored French. The Android-backed paths on API 36 kept the bare application resources in French throughout. These were the preinstalled WebView providers `120.0.6099.193` on API 32 and `151.0.7922.199` on API 36.

AppCompat covered the translation, draft restoration, and cold-start cases in this fixture. LocaleEasy's local mode avoided the black transition seen in the two Android-backed runs and kept activity and localized lookups French across WebView creation. The findings support keeping the two LocaleEasy modes and testing window transitions separately from functional correctness.

## Repeat the experiment

Use a disposable emulator with English as its only device language. Build the app and its test APK with `-PsampleLocaleComparison=appcompat`, `local`, or `sync`. Use `sync` on API 33 and later. Each mode uses the sample package name, so use a clean install or clear the sample data on the disposable emulator between modes. On API 33+, make sure Android's per-app selection is reset before the change test.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -PsampleLocaleComparison=appcompat
```

Install both APKs, then run the two phases in separate processes. For video, start `adb shell screenrecord` just before the change phase and stop it after that phase completes.

```sh
adb shell am instrument -w -e class com.elianfabian.localeeasy.LocaleBackendComparisonTest -e comparisonPhase change com.elianfabian.localeeasy.test/androidx.test.runner.AndroidJUnitRunner
adb shell am force-stop com.elianfabian.localeeasy
adb shell am instrument -w -e class com.elianfabian.localeeasy.LocaleBackendComparisonTest -e comparisonPhase cold com.elianfabian.localeeasy.test/androidx.test.runner.AndroidJUnitRunner
```

The test writes `change.json`, `cold.json`, and timestamped screenshot samples under `files/locale-comparison`. Retrieve them with `adb exec-out run-as com.elianfabian.localeeasy tar -cf - -C files locale-comparison` and extract the archive. The screenshot sampler is independent of the video and can miss short gaps.
