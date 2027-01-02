# Contributing

Found a bug or have an idea? [Open an issue](https://github.com/back-lit/Backlit/issues). To add a language, see [languages](languages/README.md). It takes one text file and no coding.

## Build

You need JDK 17 or newer and the Android SDK, with its path in `local.properties` as `sdk.dir=...`.

```bash
./gradlew :app:assembleRelease        # builds the APK
./gradlew :app:recordRoborazziDebug   # runs the tests and renders every screen
```

Without a signing key in `signing/`, the build uses a debug key.

## Where things are

| Folder | What is in it |
|:--|:--|
| `app/` | The Android app, in Kotlin and Jetpack Compose |
| `site/page/` | The web app, in plain JavaScript |
| `site/games.mjs` | Asks Steam what the web app suggests games from |
| `site/make.py` | Puts the web app and the sign-in files together |
| `languages/` | Translations |
| `BRAND.md` | The visual design |

## Releases

GitHub builds and publishes a release when the version in `app/build.gradle.kts` changes on `main`. What `CHANGELOG.md` says about that version goes on the release page and is shown once in the app. The workflow needs the secret `SIGNING_KEY`, a base64 zip of `backlit.jks` and `keystore.properties`.

## Publish your own version

1. Use your own signing key and put its fingerprint in `site/make.py`.
2. Run `python3 site/make.py https://yourname.github.io/backlit`.
3. Upload what it puts in `site/upload/`, hidden files too, to your GitHub Pages repository.
4. Add the line it prints to `gradle.properties`.
5. Set `backlit.releases` there to your own repository, or leave it empty to turn off updates.
6. For suggestions in the web app, run `node site/games.mjs games.json` once a week and put the file next to the web app's `index.html`.

Bluesky sign-in and shared links depend on that page.
