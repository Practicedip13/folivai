<div align="center">

<img src="./.github/assets/logo.svg" alt="Folivai logo" width="96"/>

# Folivai

**Manga, novels and books in one Android app.**<br>
Read them, keep your place, and track them where you already do.

Android 8.0 or newer · [Apache-2.0](./LICENSE) · Built on [Mihon](https://github.com/mihonapp/mihon)

<img src="./.github/assets/today.png" alt="Today page with the book you are reading, today's minutes and your notebook" width="24%"/>
<img src="./.github/assets/library.png" alt="Library with separate Manga, Novels and Books tabs" width="24%"/>
<img src="./.github/assets/reader.png" alt="Text reader with a highlighted word" width="24%"/>
<img src="./.github/assets/dictionary.png" alt="Dictionary open over the page being read" width="24%"/>

</div>

## What it does

### One library, three shelves

Manga, novels and books each have their own tab, progress and trackers. Manga counts chapters, while novels and books show how much you have read.

### Read from

| | Where it comes from |
|---|---|
| **Manga** | Mihon and Tachiyomi extensions, or your own files (CBZ, ZIP, RAR, 7z, EPUB and image folders) |
| **Novels** | [LNReader](https://github.com/lnreader/lnreader) extensions |
| **Books** | EPUB and PDF files from a folder on your phone or from your Dropbox |
| **Paper books** | Look one up on Open Library, then time your reading and log pages |

Folivai comes with no extensions and no content. You add your own.

### A reader made for text

- Text size, line height, margins, fonts and seven page colours
- Read aloud, search, a contents list, and the time left in the chapter
- Highlights, notes and quotes, collected in a notebook
- An English dictionary with about 128,000 words and phrases that works offline. Hold a word and tap **Define**

### Track what you read

| Tracker | Manga | Novels | Books |
|---|:---:|:---:|:---:|
| [MyAnimeList](https://myanimelist.net) | ✓ | ✓ | |
| [AniList](https://anilist.co) | ✓ | ✓ | |
| [NovelUpdates](https://www.novelupdates.com) | | ✓ | |
| [Hardcover](https://hardcover.app) | | | ✓ |

There is also a yearly goal, a daily reading streak, half-star ratings, statistics, and import from Goodreads and StoryGraph.

### Bring your library

Folivai restores `.tachibk` backups from Mihon. It installs next to Mihon as a separate app.

## Get it

There is no release to download yet. To build it you need JDK 21 and the Android SDK:

```sh
git clone https://github.com/Practicedip13/folivai.git
cd folivai
./gradlew :app:assembleDebug
```

The APKs are saved in `app/build/outputs/apk/debug/`.

If you publish your own version, register it with [Dropbox](https://www.dropbox.com/developers/apps) and [Hardcover](https://hardcover.app/account/developer-apps), and put your own IDs in `gradle.properties`.

## Good to know

- Folivai is a young personal project, so expect rough edges.
- NovelUpdates has no official way for apps to connect, so Folivai reads its pages using your login. It can stop working if the site changes.
- PDFs show as pages, so text size and fonts only apply to EPUBs and novels.
- Password-protected PDFs can't be opened.

Found a problem? [Open an issue](https://github.com/Practicedip13/folivai/issues) here, not with Mihon. Its team doesn't maintain Folivai.

## Credits

Folivai stands on other people's open-source work:

- [Mihon](https://github.com/mihonapp/mihon) and Tachiyomi, the app Folivai is built from, and [everyone who contributed to it](https://github.com/mihonapp/mihon/graphs/contributors)
- [LNReader](https://github.com/lnreader/lnreader), for the text reader and novel extensions
- [Tsundoku](https://github.com/tsundoku-otaku/tsundoku), for the NovelUpdates tracker
- [Open English WordNet](https://github.com/globalwordnet/english-wordnet), for the dictionary

Folivai isn't affiliated with these projects or with any of the services and content providers it can connect to. It hosts no content.

The books in the screenshots are public-domain classics.

## Licence

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>
