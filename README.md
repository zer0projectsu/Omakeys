# OmaKeys

A terminal-style Android keyboard (IME). Sharp edges, monospace letters,
thin borders, and 23 built-in color themes, so your keyboard matches a
terminal look instead of breaking it.

## Screenshots

| Tokyo Night | Ristretto | Theme picker |
| --- | --- | --- |
| ![Tokyo Night](screenshots/tokyo-night.png) | ![Ristretto](screenshots/ristretto.png) | ![Theme picker](screenshots/theme-picker.png) |

## Features

- Real Android IME (`InputMethodService`), works in every app
- 23 built-in color themes:
  Catppuccin Latte, Catppuccin, Ethereal, Everforest, Flexoki Light, Gruvbox,
  Hackerman, Jade Horse, Kanagawa, Last Horizon, Lumon, Lupine, Matte Black,
  Miasma, Nord, Retro 82, Ristretto, Rose Pine, Solitude, Starship,
  Tokyo Night (default), Vantablack, White
- Permanent number row 1-0 on top
- QWERTY layout, shift (double-tap for caps lock), backspace with
  hold-to-repeat, symbol layer behind the 123 key
- Word suggestions and autocorrect in Dutch and English
- Interface in English, automatically Dutch on Dutch-language devices
- Emoji layer
- Long-press accents (é, ë, ü, ç, ñ, ß, ...)
- Corner style setting: sharp (edge), soft or round, with a live preview
  in settings; monospace type, thin borders; pressed keys light up in
  the theme accent color
- Hides itself after Enter sends/confirms (chat apps included),
  stays open for plain new lines; can be turned off in settings
- Adjustable keyboard size (80-130%) and automatic capitalization at
  sentence starts
- Settings button (gear) on the keyboard itself, at the left edge of the
  suggestion bar, opens the settings screen
- Settings screen with theme picker, toggles for suggestions, autocorrect,
  auto-capitalization and language (NL / EN / auto), plus a test field

Pick a theme in the keyboard settings; the choice is saved and applies
immediately to the keyboard and the settings screen.

## Privacy

A keyboard sees everything you type, so this one is built to see and keep
nothing:

- **Zero permissions.** No internet, no storage, no contacts, nothing.
  Check it yourself in Android settings or in the manifest.
- No logging, no analytics, no tracking, no accounts.
- Dictionaries and suggestions run fully on-device. Nothing you type ever
  leaves your phone, because the app has no way to send it.

## Install

1. Download the latest APK from the
   [Releases](../../releases) page.
2. Open the APK and allow "Install unknown apps" for your browser or file
   manager when Android asks.
3. Open the OmaKeys app and pick your theme.
4. Tap the button to open keyboard settings, enable **OmaKeys**
   under on-screen keyboards, then select it as your default keyboard.

Requires Android 8.0 (API 26) or newer.

Tip: use [Obtainium](https://github.com/ImranR98/Obtainium) to get automatic
updates straight from GitHub releases.

Releases are built automatically by GitHub Actions when a version tag
(`v*`) is pushed; the APK and its SHA-256 checksum are attached to each
release. Note on signing: CI builds sign with a freshly generated debug
key, so a CI-built APK has a different signature than a locally signed
build. Android only installs an update over an existing app when both
share the same signing key, so switching between a CI APK and a locally
signed one requires uninstalling first (settings and learned words are
lost). Stick to one source for updates.

To switch back to your old keyboard: Settings > System > Keyboard >
On-screen keyboard, and pick your previous one as default.

## Build from source

No Gradle. The build is a small shell script using `aapt2`, `javac`, `d8`
and `apksigner` from the Android SDK build-tools, with JDK 17.

You need JDK 17 and the Android SDK with platform 34 and build-tools
34.0.0. Point the script at them with environment variables if they are
not in a default location:

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./build.sh
```

The script produces `omakeys.apk` in the project root. By default
it signs with a local `debug.keystore` (generated on first run, standard
debug password); set `KEYSTORE`, `KS_PASS` and `KEY_PASS` to sign with
your own key. Release builds are signed with the maintainer's key; if you
build your own, sign with your own keystore and keep it safe, as updates
must be signed with the same key. Never commit a keystore; `.gitignore`
already excludes them.

## Credits

- Dutch word list: derived from
  [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords)
  (OpenSubtitles corpus), content licensed
  [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); the
  derived list here is shared under the same license.
- English word list: derived from
  [first20hours/google-10000-english](https://github.com/first20hours/google-10000-english),
  based on the Google Web Trillion Word Corpus via the Linguistic Data
  Consortium; see the upstream `LICENSE.md` before any commercial use.
Full third-party details in [NOTICES.md](NOTICES.md).

## License

Code: [MIT](LICENSE). Bundled word lists keep their own terms, see
[NOTICES.md](NOTICES.md).


## Support

OmaKeys is free and open source. If it is useful to you, a small tip is appreciated:

-**Lightning:**`honestshield72@zeuspay.com`
-**Bitcoin:**`bc1qwk64q55mzp7f3lzqf2yrxucevftzvwfy0qhsws`
