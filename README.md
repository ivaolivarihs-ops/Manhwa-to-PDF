# Manhwa to PDF for Android

Native Kotlin and Jetpack Compose app based on the Android project supplied for this task. It accepts a WP-Manga series URL or a single chapter URL, downloads panels in reading order, and saves the PDF to `Downloads/ManhwaPDFs`.

## Build an installable APK

1. Install Android Studio with Android SDK Platform 35 and JDK 17.
2. Open this project folder in Android Studio and let Gradle sync.
3. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Install `app/build/outputs/apk/debug/app-debug.apk` on your phone.
5. Allow notifications when prompted so the foreground download progress can be shown.

The included GitHub Actions workflow builds `app-debug.apk` on a push to the `main` or `master` branch, or when run manually. GitHub creates the downloadable artifact after that workflow finishes.

This project has no signing key. The debug APK is installable by sideloading; create a signed release build in Android Studio for distribution through an app store.
