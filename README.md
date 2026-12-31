# Backlit

A personal video game log for Android. What you are playing, how long you have played, what you finished, and what you thought of it, scored out of 10.

No account needed. You can sign in with Bluesky if you want to share ratings and see what other people play.

## Install
Download the APK from [Releases](https://github.com/back-lit/Backlit/releases) or from [the Backlit page](https://back-lit.github.io/backlit/), then open it on your phone. It needs Android 8 or newer.

From version 3.3 on, Backlit updates itself. It checks GitHub once a day and when you refresh Home, and installs new versions after you leave the app. Before Android 12, you confirm each update with a tap. You can turn this off in Settings, under About.

## Connect your services
All of these are optional, and you set them up in Settings. Your keys stay on your phone.

| Service | What it adds | What you need |
|---|---|---|
| Steam | Your games, hours and achievements | A [Steam key](https://steamcommunity.com/dev/apikey), and Game details set to Public |
| Xbox | Your games, hours and achievements | An [xbl.io](https://xbl.io) key |
| RAWG | Console-only games, release dates, other players' scores | A [RAWG key](https://rawg.io/apidocs) |
| SteamGridDB | More box art | A [SteamGridDB key](https://www.steamgriddb.com/profile/preferences/api) |
| IGDB | Time to beat and series | A [Twitch client ID and secret](https://dev.twitch.tv/console/apps), with two-factor login on |

Searching for Steam and mobile games works without a key. Backlit can also count the time you spend in games on your phone.

Steam and Xbox only share your total hours and when you last played, not each session. Backlit works out the days from that, and marks an entry when it can't be sure. PlayStation and Nintendo games are logged by hand or with the timer.

## Sharing
Sign in with Bluesky from the Profile tab to share games, reviews and lists, follow people, and like or comment on posts. You choose who sees each post:

- **Everyone on Backlit:** doesn't show up on Bluesky, but it is stored publicly on your Bluesky server, so don't treat it as private.
- **Friends only:** only people you follow who also follow you back.
- **Backlit and Bluesky:** also makes a regular Bluesky post.

You can also ask people which of your backlog games to play next. You can save the lists other people share, and mute a person or a game to keep their posts off Home.

A game's average shows once five people have rated it. Anyone can make several accounts, so take averages with a grain of salt.

The [web app](https://back-lit.github.io/backlit/) has your library too once you sign in: add games, rate and review them, log time, and see your statistics. It can't sync Steam or Xbox, count time on your phone, scan barcodes, send notifications or show friends-only posts. Those need the Android app.

## Your data
Without an account, your library is only on your phone. If you sign in with Bluesky, it is also kept in your Bluesky account and comes back when you sign in on another phone. Other people and other apps can't see it, but whoever runs your Bluesky server technically could. What you share is a separate post.

If Google backup is on and the phone has a screen lock, Android also keeps a copy in your Google account that Google can't read. It has no pictures you added yourself, so without an account, turn on the weekly backup in Settings for a full copy.

## Translate it
The app is in English so far, and anyone can add a language. It takes one text file and no coding: see [languages](languages/README.md).

## Build it yourself
You need JDK 17 or newer and the Android SDK, with its path in `local.properties` as `sdk.dir=...`.

    ./gradlew :app:assembleRelease          # builds the APK
    ./gradlew :app:recordRoborazziDebug     # runs the tests and renders every screen

Without a signing key in `signing/`, the build uses a debug key.

**Releases:** GitHub builds and publishes one when the version in `app/build.gradle.kts` changes on `main`. What `CHANGELOG.md` says about that version goes on the release page and is shown once in the app after the update. It needs the secret `SIGNING_KEY`, a base64 zip of `backlit.jks` and `keystore.properties`.

**Publishing your own version:** use your own signing key and put its fingerprint in `site/make.py`. Then run `python3 site/make.py https://yourname.github.io/backlit`, upload what it puts in `site/upload/` (hidden files too) to your GitHub Pages repository, and add the line it prints to `gradle.properties`. Set `backlit.releases` there to your own repository, or leave it empty to turn off updates. Bluesky sign-in and shared links depend on that page.

The web app is in `site/page/`, and the visual design is described in `BRAND.md`.

## License
[GPL-3.0](LICENSE). The Hanken Grotesk and Anton typefaces are under the [SIL Open Font License](FONT-LICENSE.txt).
