# LSPosed Module Template

A shared base for LSPosed (libxposed API 101 and later, built against 102) modules that have a settings app. It includes a
Material 3 Expressive settings UI, a hook entry point, and the build setup.

The UI layout is adapted from [hxreborn/playstore-adblock](https://github.com/hxreborn/playstore-adblock)
(GPL-3.0). This template is GPL-3.0 for that reason.

## What's in it

| Part | Where |
|---|---|
| Module identity (id, name, target package, repo, version) | `gradle.properties` |
| Hook entry point | `app/src/main/kotlin/.../xposed/ModuleMain.kt` |
| Settings model shared by app and hook | `prefs/FeatureSettings.kt` |
| Labels and icons for settings | `ui/Catalog.kt` |
| Screens: Home, Category, Appearance, About, Licenses | `ui/screen/` |
| Shared components: rows, status card, apply sheet, morphing logo | `ui/component/` |
| Theme, spacing tokens, Google Sans Flex font | `ui/theme/Theme.kt` |

### Layout

- **Home**: a large collapsing title, a status card (framework connected or not, apply progress),
  then three sections: *Always on* (read-only rows), *Features* (one row per category) and *App*
  (Appearance, About).
- **Category**: switch rows, plus an optional single-choice row that opens a radio dialog.
- **Apply sheet**: a bottom sheet that peeks while changes aren't applied yet. Tap or drag it up to
  see the list of changes. *Apply and restart* writes the settings to remote preferences and then
  restarts the target app. If something fails, the sheet expands. With nothing pending, it also
  offers *Restart* when the running target doesn't have the module's current code: it started
  before the module was enabled, or it still runs an older build after an update or reinstall
  (the hook reports the module APK path it was loaded from, and a LIVE switch that is on but
  missing from the report counts too).
- **Appearance**: System, Light or Dark theme, dynamic color, pure black, Reduce animations, and a
  switch to hide the launcher icon.
- **About**: an identity card (morphing logo, version and license chips, two buttons), link rows
  and open source licenses (grouped by Maven group). For modules that publish GitHub releases:
  an update check, an in-app updater (download, check, install) and a background check
  (daily, weekly or monthly) that notifies about a new version.

## Optional parts

Every optional part is switched in one place. The template turns everything on except releases,
so each part can be tested.

In `gradle.properties` (they change the manifest or BuildConfig):

| Property | Default | What it does |
|---|---|---|
| `module.releases` | `false` | The module publishes signed APKs as GitHub releases. Turns on the update check, the in-app updater, the background check and the What's new row. |
| `module.releases.debugRepo` | | Debug builds only, with releases off: check this repo instead, to try the update flow. |
| `module.network` | `true` | `false` removes the INTERNET permission and hides what needs it (update check, More modules). Needs `module.releases=false`; the build fails otherwise. |
| `module.translate` | | Weblate URL for "Help translate". Empty hides the row. |

The updater's permissions (`REQUEST_INSTALL_PACKAGES` and the background job's) come from
`app/src/updater/AndroidManifest.xml`, merged only into builds that have an update repo.

In `ModuleConfig.kt`:

| Switch | What it does |
|---|---|
| `SEARCH` | Search field on Home. |
| `ALWAYS_ON` | The read-only "Always on" section on Home. |
| `BACKUP_RESTORE`, `RESET` | Back up and restore, and the reset rows. |
| `DEMO_COMPONENTS` | The Components demo category. Delete it in a real module. |
| `STATUS_PREVIEW` | Debug builds: long-press the status card to preview every state. **Turn it off in a real module.** |
| `HEALTH` | Feature health row, screen, alert notification and the tappable "features failed" status. |
| `DEBUG_LOG` | Debug logging rows, and the hook's verbose log. |
| `RESTART` | `ROOT` force-stops the target (default). `REBOOT` reboots the phone after a confirmation, for system hooks, with reboot wording everywhere. `NONE` has no restart step. |
| `LAUNCHER_ICON` | "Show in launcher" in Appearance. |
| `CHANGELOG` | The Changelog row in About (needs a CHANGELOG.md). |
| `tour`, `tryIt`, `defaultHomeLayout` | First-launch tour steps, the Try it button, the starting Home layout. |
| `FEATURES` | Not a switch: on when the module defines categories. With none, Features, Search, Reset and their tour step disappear, and `ALWAYS_ON` must be on. |

These hide themselves: the language picker with one language, and the Home layout choice with two
or fewer categories. More modules is in every module that has internet access.

## Start a new module from it

1. Copy the template. Edit `gradle.properties`: `module.*`, `target.*` and `version.*`.
2. In `settings.gradle.kts`, change `rootProject.name`. Rename the Kotlin package and
   `namespace` in `app/build.gradle.kts`. Update `java_init.list` and `proguard-rules.pro`.
3. Change `<queries>` in `AndroidManifest.xml` to the target package.
4. Replace the placeholder settings in `prefs/FeatureSettings.kt`, `ui/Catalog.kt` and
   `strings.xml`.
5. Write the hooks in `ModuleMain.onPackageReady`.
6. Pick the restart mode (`ModuleConfig.RESTART`), and go through the other switches in
   [Optional parts](#optional-parts). Turn `STATUS_PREVIEW` and `DEMO_COMPONENTS` off.
   If the module publishes APK releases, set `module.releases=true`.
7. Replace the launcher icon in `res/drawable/ic_launcher_foreground.xml` and
   `values/ic_launcher_background.xml`.

Search for `TEMPLATE:` to find every place that needs a change.

## Build

Requirements: JDK 21 and the Android SDK (platform 37). Installing Android Studio gives you both.
Open the folder in Android Studio, or build from a terminal:

```bash
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

`local.properties` (gitignored) holds machine-specific settings:

```properties
sdk.dir=/path/to/Android/Sdk                  # Android Studio writes this for you
buildRoot=/path/outside/the/repo              # optional: where build output goes
releaseSigning=/path/to/<module>-release.properties
```

### Release build

```bash
./gradlew assembleRelease    # app/build/outputs/apk/release/app-release.apk
```

Release builds are shrunk with R8. They're signed with the key described by the file that
`releaseSigning` points to, which looks like this:

```properties
storeFile=/path/to/<module>-release.jks
storePassword=…
keyAlias=<module>
keyPassword=…
```

The `SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and
`SIGNING_KEY_PASSWORD` environment variables take its place in CI. Without either, release builds
fall back to the debug key, which is fine for testing but can't update a properly signed install.
Use the same keystore on every machine and in CI, and keep a backup: Android won't update an app
to a build signed with a different key.

See `GITHUB_RELEASE.md` in the modules folder for creating a keystore and setting up CI.
