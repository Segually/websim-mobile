# websim-mobile

An **unofficial, community-built** mobile and desktop client for [websim.com](https://websim.com). It is not an official websim product and is not affiliated with or endorsed by websim.

Built with Compose Multiplatform. Android first, plus a desktop (JVM) host for Linux and Windows and an iOS host (iOS 17+).

## Build

Android (needs the Android SDK; set `sdk.dir` in `local.properties` or `ANDROID_HOME`):

```bash
./gradlew :androidApp:assembleDebug
```

Release APK (minified and shrunk). Signing is read from the environment, so no key is ever committed:

```bash
WEBSIM_KEYSTORE=/path/to/release.jks WEBSIM_KEYSTORE_PASSWORD=... WEBSIM_KEY_ALIAS=websim ./gradlew :androidApp:assembleRelease
```

Linux desktop:

```bash
./gradlew :desktopApp:run
```

The desktop app opens a phone-sized window; resize it wide for the desktop layout. Sign in with the in-app browser window, or point it at an existing session with `WEBSIM_SESSION_FILE` (default `~/.config/websim-mobile/session.json`). That file holds your login: keep it private and never commit it.

iOS (needs macOS with Xcode, JDK 21 and Homebrew; the Xcode project is generated from `iosApp/project.yml` by XcodeGen):

```bash
./iosApp/build-ipa.sh
```

This produces an **unsigned** `iosApp/build/websim.ipa`. Sign and install it with a sideloader (Sideloadly, Impactor) using your Apple ID; a free Apple ID's signature lasts 7 days. CI builds the same file: download the `websim-ios-*` artifact of a run of the Build workflow (it is a zip holding the `.ipa`), or `websim-ios.ipa` from a release.

## Linux desktop notes

Video playback on the desktop build uses JavaFX media, which needs the system `libswscale` (Debian/Ubuntu: `sudo apt install libswscale-dev`). Without it videos show "Can't play this video here" and the log prints `ERROR_MISSING_LIBSWSCALE`.

Projects run in an embedded Chromium (JCEF). Set `WEBSIM_CEF_DEBUG_PORT=<port>` to attach DevTools, `WEBSIM_CEF_CONSOLE=1` to print the project's console, and `WEBSIM_CEF_ARGS="--flag ..."` to pass extra Chromium switches.

## Contributing

Contributions are welcome. By contributing you agree your work is licensed under the same license as the project. See [AGENTS.md](AGENTS.md) for how the websim API is mapped (never commit credentials).

## License

[GNU General Public License v3.0](LICENSE). Modified versions must be distributed under the same license with the source available, and copyright and license notices must be kept. Third-party assets are listed in [THIRD_PARTY.md](THIRD_PARTY.md).
