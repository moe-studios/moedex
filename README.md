# Moedex

A native Android client for booru sites. One app for every engine you're
likely to meet: browse, search with tag suggestions, read notes and
comments, favorite, vote and save, across as many sites as you like.

| Engine | Browse & search | Suggestions | Tag groups | Notes | Comments | Pools | Favorite | Vote | Sign in with |
|---|---|---|---|---|---|---|---|---|---|
| Danbooru | ✓ | ✓ | ✓ | ✓ | read & write | ✓ | ✓ | ✓ | username + API key |
| Gelbooru | ✓ | ✓ | gelbooru.com only | | read | | | | user ID + API key |
| Moebooru | ✓ | ✓ | ✓ | ✓ | read & write | ✓ | ✓ | | username + password (kept as its salted hash) |
| Shimmie2 | ✓ | ✓ | `artist:` style tags | | | | | | — |
| Szurubooru | ✓ | ✓ | ✓ | ✓ | read & write | ✓ | ✓ | ✓ | username + token or password (traded for a token) |
| Moekura | ✓ | ✓ | ✓ | ✓ | read & write | ✓ | ✓ | ✓ | API key (`mka_…`) |

Gelbooru, Moebooru and Shimmie2 have no API for the features left blank.

## Features

- **Sites**: presets for well-known public boorus, or any address with the
  engine detected for you. Credentials stay in app-private storage and are
  excluded from backups and device transfers.
- **Browsing**: a staggered or square grid, endless scrolling, pull to
  refresh, and Danbooru's border colours for pending, flagged and deleted
  posts, parents and children.
- **Search**: suggestions for the word under the cursor, coloured by tag
  category; recent searches per site; metatag hints for each engine.
- **Viewer**: swipe between posts, pinch or double-tap to zoom, looping
  video, translation notes drawn over the image, tags grouped by category
  (tap to search; long-press to add, exclude, copy or blacklist), comments,
  favorites and votes, saving to Pictures/Moedex or Movies/Moedex, sharing.
- **Filters**: hide ratings and blacklist tags on the device, with
  Danbooru's blacklist syntax (`tag -other rating:e`, one rule a line).
- **Look**: Moekura's palette (link blue, blue-black dark mode) with
  optional wallpaper colours on Android 12+.

## Building

You need the Android SDK (platform 37) and a JDK 17 or newer. A JRE isn't
enough; Android Studio's bundled JBR works:

```sh
export JAVA_HOME=/path/to/android-studio/jbr   # Flatpak: /var/lib/flatpak/app/com.google.AndroidStudio/current/active/files/extra/jbr
./gradlew assembleDebug                        # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug                         # onto a connected device or emulator
```

The debug build installs beside a release build as `moe.studios.moedex.debug`.
Android 10 (API 29) or newer is required.

## Tests

```sh
./gradlew testDebugUnitTest
```

runs the parsers against trimmed real responses, and each client's requests
against a local mock server. `LiveSitesTest` talks to real sites and only runs
when asked:

```sh
MOEDEX_LIVE=1 ./gradlew testDebugUnitTest --tests '*LiveSitesTest*'
```

Moekura and Szurubooru have no public instance; point the test at your own
with `MOEDEX_MOEKURA_URL` (and `MOEDEX_MOEKURA_KEY`), and `MOEDEX_SZURU_URL`
(with `MOEDEX_SZURU_USER` and `MOEDEX_SZURU_PASSWORD`). With a login, these
also favorite, vote and comment, so use a test account.

## Self-hosted sites

Plain `http://` addresses work, for boorus on a home network; the site editor
warns when a login would travel unencrypted. On Android 17, reaching a private
address needs the *nearby devices* permission, which Moedex asks for the first
time it's needed.

## Layout

```
app/src/main/java/moe/studios/moedex/
  core/model   Posts, tags, sites and engines, shared by every engine
  core/net     HTTP, and lenient JSON, XML and date parsing
  core/booru   One client per engine, engine detection, the blacklist
  data         Settings and sites (DataStore), paged feeds, downloads
  ui           Compose screens: browse, search, viewer, pools, sites, settings
```

## License

Copyright (C) 2026 Moe Studios

Moedex is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version. See [LICENSE](LICENSE) for the full text.

SPDX-License-Identifier: `GPL-3.0-or-later`
