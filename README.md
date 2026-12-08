# Manhwa to PDF (Android)

Paste a MangaRead / WP-Manga series link (or a single chapter link). The app downloads every panel
on your phone and saves one scrollable PDF (Chapter 1 first) to **Downloads/ManhwaPDFs**.

- Android 10 or newer
- Download keeps running with the screen off (foreground service + notification with a Cancel button)
- Share a link from your browser to this app and the URL box fills in automatically
- Optional start / end chapter and panel width (default 800 px)

## Get the APK with GitHub (no Android Studio needed)

1. Create a free account at github.com and make a **new repository** (any name, Public or Private).
2. Upload everything from this folder to the repo. On the repo page choose
   **Add file > Upload files**, drag in all the files and folders, then **Commit changes**
   on the `main` branch.
3. Open the **Actions** tab. The workflow **Build Android APK** starts by itself (about 3-6 minutes).
   You can also start it by hand: Actions > Build Android APK > **Run workflow**.
4. When it shows a green check, go to the repo's **Releases** section (right sidebar on the main page)
   and download **ManhwaToPDF.apk** from the **Latest APK** release. No unzipping needed.
   (It is also available as an artifact on the workflow run page.)
5. Send the APK to your phone, open it, and allow **Install unknown apps** when asked.
   Allow notifications when the app asks.

The workflow uses only Node 24-based actions (checkout v6, setup-java v5, setup-gradle v6, upload-artifact v6).

### If the `.github` folder did not upload
Some browsers skip folders that start with a dot. On GitHub use **Add file > Create new file**,
type `.github/workflows/build-apk.yml` as the file name, and paste the contents of
`.github/workflows/build-apk.yml` from this zip.

### If the build fails
Open the failed run, click the red step, copy the error lines, and send them to whoever is helping you.

## Build locally instead

Open this folder in Android Studio (JDK 17, Android SDK Platform 35), let Gradle sync, then
**Build > Build Bundle(s) / APK(s) > Build APK(s)**. The APK is at
`app/build/outputs/apk/debug/app-debug.apk`.

Note: the Gradle wrapper jar is not included. The GitHub workflow installs Gradle 8.10.2 itself and
Android Studio downloads it from `gradle/wrapper/gradle-wrapper.properties`.

The APK is a debug build, which is fine for installing on your own phone.
