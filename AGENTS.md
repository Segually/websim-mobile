# AGENTS.md

This is a community-built mobile app for [websim.com](https://websim.com). It is not an official websim product.

## Working with the websim API

There is no official API documentation. To keep the app as accurate as possible:

- Never use a personal or real account's cookies to map the API, and never commit cookies, tokens or other credentials to the repository.
- Inspect the website's JavaScript bundles to confirm endpoints, request/response shapes, auth flow and behavior, rather than guessing.

## Project

- Compose Multiplatform, Android first; other targets will be added later.
- Custom UI only. Do not add Material (or similar component libraries); build on Compose runtime, foundation and ui.
- `shared/` holds the Kotlin Multiplatform code (UI in `commonMain`). `androidApp/` is the Android application. `desktopApp/` is the Linux/desktop (JVM) host: `./gradlew :desktopApp:run` opens a phone-sized window (resize it wide for the desktop layout). It reads a session from `~/.config/websim-mobile/session.json` or `WEBSIM_SESSION_FILE`; never commit that file.
- Package / application ID: `dev.segually.websim`.
- Android: `minSdk` 27, `targetSdk` 37, `compileSdk` 37.1 (required by Compose 1.13).
- Build: `./gradlew :androidApp:assembleDebug` (needs `sdk.dir` in `local.properties` or `ANDROID_HOME`).
