<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/name-on-dark.svg">
  <img src=".github/name-on-light.svg" alt="Backlit" width="320">
</picture>

Your video game log. Track what you play, rate it, review it, and see what other people think.

**[Download](https://github.com/back-lit/Backlit/releases/latest)** · **[Web app](https://back-lit.github.io/backlit/)** · [What's new](CHANGELOG.md) · [Report a bug](https://github.com/back-lit/Backlit/issues)

[![Release](https://img.shields.io/github/v/release/back-lit/Backlit?style=flat-square&label=release&labelColor=1b1f27&color=3f6fd8)](https://github.com/back-lit/Backlit/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/back-lit/Backlit/release.yml?branch=main&style=flat-square&label=build&labelColor=1b1f27)](https://github.com/back-lit/Backlit/actions/workflows/release.yml)
[![Android 8 or newer](https://img.shields.io/badge/android-8%2B-3f6fd8?style=flat-square&labelColor=1b1f27)](#install)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-3f6fd8?style=flat-square&labelColor=1b1f27)](LICENSE)

<img src="https://back-lit.github.io/backlit/screens.webp" alt="Three screens of Backlit: Home with suggestions, the library, and a profile" width="840">

</div>

## Features

- **Log everything.** Playthroughs, play time, reviews, lists and goals, for games on any platform.
- **Import your games.** Steam and Xbox bring in games, hours and achievements. Backlit can also count play time on your phone.
- **Decide what's next.** Put your backlog in order, or have Backlit or other people pick.
- **Find something new.** Suggestions from your own scores and hours, each with the reason why, and what is climbing on Steam this week.
- **See your year.** Statistics by year and month, a diary, and cards to share.
- **Share if you want to.** Post ratings and reviews, follow people, comment, and play a game along with others.
- **No account needed.** Everything except sharing works without one.

## Install

Download the APK from [Releases](https://github.com/back-lit/Backlit/releases/latest) and open it on your phone. Backlit keeps itself up to date after that, and you can turn this off in Settings.

On a computer or an iPhone, use the [web app](https://back-lit.github.io/backlit/). Sign in with Bluesky there to use your library. You can import a spreadsheet there too. Steam, Xbox and phone tracking only work on Android.

## Connect your services

All optional, in Settings. Searching for games works without any of them.

| Service | Adds | Needs |
|:--|:--|:--|
| Steam | Games, hours, achievements | [Steam key](https://steamcommunity.com/dev/apikey) and public game details |
| Xbox | Games, hours, achievements | [xbl.io key](https://xbl.io) |
| RAWG | More descriptions, release dates and scores | [RAWG key](https://rawg.io/apidocs) |
| IGDB | Time to beat, series, similar games | [Twitch client ID and secret](https://dev.twitch.tv/console/apps) |
| SteamGridDB | More box art | [SteamGridDB key](https://www.steamgriddb.com/profile/preferences/api) |

Steam and Xbox share total hours, not single sessions. Backlit works out the days from that and marks the ones it can't be sure of.

## Privacy

- **Without an account,** your library stays on your phone, apart from Android's own backup if you use it.
- **Signed in with Bluesky,** a copy is kept in your account and comes back on a new phone. Other people can't see it, but whoever runs your Bluesky server technically could.
- **Suggestions** are worked out on your phone or in your browser. Your scores and hours aren't sent anywhere for them.
- **Posts** go to everyone on Backlit, to friends only, or to Bluesky as well. You choose each time. Anything shared with everyone on Backlit is stored publicly, even though Bluesky doesn't show it.

## Contributing

Bug reports, ideas and [translations](languages/README.md) are welcome. To build Backlit or publish your own version, see [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[GPL-3.0](LICENSE). The Hanken Grotesk and Anton typefaces use the [SIL Open Font License](FONT-LICENSE.txt).
