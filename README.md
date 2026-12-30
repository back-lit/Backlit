# Backlit

A personal video game log for Android. What you are playing, how long you have played, what you finished, and what you thought of it, scored out of 10.

## Install
Take the newest APK from Releases, or build one as described below. Copy it to your phone and open it. Android asks once for permission to install apps from that source. 

## Connect the services (all optional)
All are set up in Settings, inside the app. Keys stay on the phone and are left out of exports.

- **Game search:** works without a key through Steam and the App Store. A free key from https://rawg.io/apidocs adds games made for consoles only.
- **Box art:** a free key from the API page in your SteamGridDB preferences (https://www.steamgriddb.com/profile/preferences/api). It adds tall covers, and more to pick from under Change cover.
- **Steam:** a key from https://steamcommunity.com/dev/apikey and the link to your profile. In Steam's privacy settings, Game details must be Public.
- **Sales in other stores:** a free key from https://isthereanydeal.com/apps/my/. Wishlist prices are then the lowest of many PC stores, and sale alerts name the store.
- **Time to beat:** a client ID and secret from https://dev.twitch.tv/console/apps, free with a Twitch account that has two factor login on. It adds IGDB's times, series and players' scores, which are the fairest to compare yours with.
- **Xbox:** a key from https://xbl.io, an independent service you sign in to with your Microsoft account. Its free plan is limited to a number of requests an hour.
- **RetroAchievements:** your user name and the Web API key from https://retroachievements.org/settings.
- **Games on this phone:** turn on usage access for Backlit, then pick the games to count.

Steam and Xbox hours are read every hour and shortly after midnight, phone hours once a day, and all of them when you open the app. New time becomes an entry in the diary, one for each day, and you can add a note to it. Steam and Xbox share a total and when you last played, not sessions. The total is exact. The day is worked out from the two, and play past midnight is split at midnight. When your phone was off for so long that nobody can tell the day, the entry says "Exact day unknown" and lets you pick it. For the best result, leave Backlit unrestricted under battery use in Android's app settings. PlayStation and Nintendo games are logged by hand or with the timer, because their stores offer no official way to read play time.

Sale alerts, the barcode scanner, spreadsheets and sharing need no key.

To add a game from a shop or a browser, open its page there, choose Share, then Backlit.

Achievements come with the Steam and Xbox links, and the number playing now with Steam. Import can also read your Steam wishlist, if your profile is public.

Press and hold a widget to choose which game it shows. Tidy up, in Settings, lists what is missing or unsure in your library.

If Backlit ever closes by itself, it offers a report you can send. Nothing is sent on its own.

Descriptions, screenshots, genres and automatic lists need no setup for mobile games and anything sold on Steam. Games that are not, such as Nintendo's own, get theirs once the RAWG key is in. Release days and other players' scores also need that key.

## Other people (optional)
Backlit needs no account and never asks for one. If you want to see what others play, open Profile and sign in with a Bluesky account, or make one there. Home then also shows what people share. Sign out, and it goes away.

- **Home** has two feeds. *Following* holds the people you follow. *Everyone* holds all public posts made in Backlit since version 2.8, newest first. Scroll down and older ones load. Posts can take a moment to show up.
- **How that works without a server:** every public post carries a small mark that points at Backlit. Nobody sees it. Constellation, a free public index of links run by volunteers, lists everything that points there. While it is away, the app asks up to 200 people one by one, so a feed can have gaps. Posts from before 2.8 have no mark and are found that way too.
- **Likes and comments:** tap the heart, or the speech bubble to write. Reply and the small heart under a comment answer it or like it. Your words show at once. If they could not be sent, they go back into the field.
- **The bell** on Home lists likes, comments, replies and new followers. A dot means something is new. It is only as fresh as the last time the app was open, because nothing is read in the background. It looks at your eight newest posts and your five newest comments.
- **Editing:** a post's menu has Edit post. Its likes and comments stay, and it says "edited". A copy on Bluesky cannot be changed and stays as it was. A rating is changed through its review.
- **Your picture** is the one from Bluesky and follows it: change it there, pull the feed down, and Backlit shows the new one. You can also pick one of 24 that come with the app. That one is used on Backlit only, and stays until you choose the first one again. Only its name is kept, in your Backlit profile on your Bluesky server. Without an account it stays on the phone.

- **Sharing:** a game's menu, Share, sends its cover, score, hours and review. Turn off what you want to keep. A list has the same button.
- **Who sees it:** *Everyone on Backlit* keeps it out of Bluesky, but it is stored in the open on your Bluesky server, so it is not secret. *Friends only* is for people who follow each other here, and only they can read it. It uses a part of Bluesky that is new, and some servers do not have it yet. *Backlit and Bluesky* also makes a normal post.
- **Ratings and reviews:** a score you give can count in the public average of a game. Under the review you choose Everyone, Friends only or Just this phone, and it keeps your last choice. There is one rating for each person and game, and it can be changed or taken back.
- **On a game's page** you see your score, the average on Backlit once five people rated it, what the people you follow gave it, and the reviews. Spoilers stay shut until you ask for them.
- **How far to trust an average:** anyone can make a Bluesky account, so somebody determined could rate a game many times. The app counts each account once and can do no more without a server.
- **Public shelves** put your goal of the year, your shelves and your favorites on your page. Off until you switch it on.
- **Following** someone in Backlit does not follow them on Bluesky, and blocking works here only.
- **Taking it back:** delete one post through the menu in its corner, a comment with the cross beside it, or everything at once in Settings, Bluesky account. The replies to a comment go with it. Those of other people stay on their own servers, and Backlit no longer shows them.
- **Your posts** stand in the diary on Profile, on the day you shared them, with their likes and comments.
- Nothing is read or sent in the background. New shares are fetched when you open the app.

### Your own sign-in page
The page of this app is at `https://back-lit.github.io/backlit/`, and `gradle.properties` names it. A copy of the app that is changed and given to others needs its own, because the page only vouches for apps signed with the same key. Without a page, Bluesky signs you in as it does for apps being tried out, and shares carry the name `test.backlit`. For a version you give to others, put the app's page on a free web address:

    python3 site/make.py https://yourname.github.io/backlit

This writes `site/upload/` from `site/page/`, together with the app if it stands in `dist/`. Its content goes into a public GitHub repository called `yourname.github.io`, hidden files too, with Pages turned on for its main branch. Then add the line it prints to `gradle.properties` and build again. Shares made before stay under the old name, so delete them from the app first. Changing the address later has the same effect.

That page also makes **links** work. With it, the menu of a post or a person has "Send a link". The link shows the post in any browser, and on a phone with Backlit it opens in the app. Android does that by itself, because of `.well-known/assetlinks.json` at the very top of the address. If it did not check that file, Settings shows "Open links in Backlit", which leads to the switch. Where a browser gets the link first, the page asks for the app once, and its button stays for browsers that refuse. Posts for friends have no link.

### The web app
The same page is Backlit for the browser: https://back-lit.github.io/backlit/. It has the social half of the app, with the same posts, and needs no server of its own either.

- **Without an account:** everything shared, people, their pages, and each game with its average and reviews.
- **Signed in with Bluesky:** likes, comments, replies, following, activity, your picture, reporting, and deleting what you shared.
- **Only in the app:** the library, the log, imports, and sharing or rating a game. Friends-only posts stay in the app too.
- **What it may do:** Bluesky shows what the page asks for. It cannot post to Bluesky or write shares. The sign-in is kept in the browser with a key that no script can read, and only the page's own script runs. Blocking on the web counts for that browser.

`site/page/` holds its source, without any packages. `node site/check.js` checks that it tells games apart the way the app does.

## Your data
Everything is on the phone unless you share it, and Android's cloud backup is off for this app. Turn on the weekly backup in Settings, to a folder or to a file in Google Drive, or use Export, to keep a copy.

## Build
Needs JDK 17 or newer and the Android SDK, with its path in `local.properties` as `sdk.dir=...`.

    ./gradlew :app:recordRoborazziDebug     # runs every test, and renders every screen into app/build/screens
    ./gradlew :app:assembleRelease          # APK

Releases are signed with `signing/backlit.jks` and `signing/keystore.properties`. Neither is in git. Keep both safe: an update installs over the old version only when it is signed with the same key. Without them, the build falls back to a debug key.

### Releases
`.github/workflows/release.yml` builds, signs and publishes a release on GitHub when the version in `app/build.gradle.kts` changes on `main`, or by hand under Actions, Release, Run workflow. What a release says stands in `.github/release-notes.md`. The key comes from the repository secret `SIGNING_KEY`: a zip of the two files above, as base64. A copy of the project under another name needs its own key, with its fingerprint in `site/make.py`.

`BRAND.md` holds the visual system.

## License
Backlit is free software under the GNU General Public License, version 3 (`LICENSE`). You may use, change and share it, and what you share must stay under the same license, with its source.

The typefaces, Hanken Grotesk and Anton, are under the SIL Open Font License (`FONT-LICENSE.txt`).
