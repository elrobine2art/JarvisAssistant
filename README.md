# Jarvis — Voice-Controlled Android UI Assistant

A native Android app (Kotlin + Jetpack Compose) that listens for spoken commands and
drives the phone's UI: launching apps, clicking on-screen elements by their text, and
tapping raw screen coordinates — via an `AccessibilityService`.

## Project layout

```
JarvisAssistant/
├── build.gradle.kts                 # root build file (plugin versions only)
├── settings.gradle.kts
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle.kts             # app module deps (Compose, OkHttp, coroutines, ...)
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── kotlin/com/jarvis/assistant/
        │   ├── MainActivity.kt
        │   ├── accessibility/JarvisAccessibilityService.kt   # (1) system interaction layer
        │   ├── speech/SpeechRecognitionManager.kt             # (2) STT layer
        │   ├── intentengine/
        │   │   ├── Command.kt                                 # (3) parsed command model
        │   │   ├── CommandParser.kt                           #     local RegEx router
        │   │   └── CommandExecutor.kt                         #     turns Command -> action
        │   ├── network/LlmApiClient.kt                        #     OkHttp slot for Gemini/Claude
        │   └── ui/
        │       ├── JarvisViewModel.kt                         # (4) glue: STT -> parser -> executor
        │       ├── MainScreen.kt                              #     Compose dashboard
        │       └── theme/{Color,Theme,Type}.kt
        └── res/
            ├── values/{strings,colors,themes}.xml
            └── xml/accessibility_service_config.xml
```

## How the pieces fit together

1. **`JarvisAccessibilityService`** — enabled once by the user via Settings ▸ Accessibility.
   Exposes `clickElementWithText(text)` (BFS over the active window's node tree, walks up
   to the nearest clickable ancestor, fires `ACTION_CLICK`, with a coordinate-tap fallback
   for custom views that don't honor it) and `tapCoordinates(x, y)` (synthesizes a real tap
   via `GestureDescription` + `dispatchGesture`).
2. **`SpeechRecognitionManager`** — wraps the platform `SpeechRecognizer`, exposes a
   `StateFlow<ListeningState>` (Idle/Listening/Processing/Error) and a `SharedFlow<String>`
   of finished utterances. Supports an optional "continuous" mode that auto-restarts
   listening after every result/error.
3. **`CommandParser`** — RegEx router for `open <app>`, `click <label>` / `press <label>` /
   `tap on <label>`, `tap <x> <y>`, plus `go back` / `go home`. Anything unmatched becomes
   `Command.NeedsDeepReasoning`.
4. **`CommandExecutor`** — turns a `Command` into a real action: `PackageManager` app
   lookup + launch `Intent` for `OpenApp`; `JarvisAccessibilityService` calls for
   `ClickElement` / `TapCoordinates`. `NeedsDeepReasoning` is routed to `LlmApiClient`,
   which is a ready-to-configure OkHttp slot for a Gemini Flash / Claude call — until
   `configure(apiKey)` is called it just returns a clear "not configured" message so the
   app runs standalone with zero external dependencies out of the box.
5. **`JarvisViewModel` + `MainScreen`** — Compose dashboard: an animated mic button
   (idle/listening pulse/processing/executing colors), a terminal-style transcript log
   showing `[Speech Captured] -> [Intent Parsed] -> [Action Executed]` per turn, a status
   card with a one-tap deep link into Settings ▸ Accessibility, and inline mic-permission
   handling.

## ⚠️ About build verification

This project was written in a sandboxed environment with **no network access and no
Android SDK/Gradle installed**, so I was not able to run an actual `./gradlew
assembleDebug` here to prove it compiles. I did do what I could without those:
checked every file for balanced braces/parens, cross-checked every symbol used against
its import, and re-read each file end-to-end for type/nullability issues. But that is not
a substitute for a real compiler pass — please run the build yourself before relying on
this (see below), and treat this as a strong first draft rather than a guaranteed-green
build.

## Building it yourself

1. Open the `JarvisAssistant/` folder in **Android Studio (Koala or newer)** — it will
   generate the Gradle wrapper jar automatically and prompt to sync. This is the easiest
   path since the wrapper jar binary isn't vendored in this bundle.
   *or*, from the command line, if you have Gradle installed globally:
   ```bash
   cd JarvisAssistant
   gradle wrapper --gradle-version 8.7   # generates gradlew / gradlew.bat / wrapper jar
   ./gradlew assembleDebug
   ```
2. Install on a device/emulator running **API 26+** (minSdk 26; gesture dispatch needs 24+,
   the rest of the API surface used here is comfortably 26+).
3. Launch the app, grant the microphone permission when prompted, then tap **Enable** on
   the Accessibility Service card — this deep-links into Settings ▸ Accessibility ▸ Jarvis
   (falls back to the generic Accessibility settings list on OEM skins that don't honor the
   highlight extras).
4. Tap the mic and try: `"open settings"`, `"open chrome"`, `"click continue"`,
   `"tap 500 900"`, `"go back"`, `"go home"`.

## Plugging in a real LLM later

`LlmApiClient.configure(apiKey, endpoint)` is the seam. Point `endpoint` at either
`LlmApiClient.GEMINI_FLASH_ENDPOINT` or `LlmApiClient.CLAUDE_ENDPOINT`, replace the
placeholder JSON body in `reasonAboutScreen()` with that provider's real request schema
(Gemini `contents[]` / Claude `messages[]`), parse its response shape, and have
`CommandExecutor.deepReason()` act on the result instead of just surfacing the message in
the transcript log. **Don't hardcode the API key** — read it from `BuildConfig`, an
encrypted local store, or (better) a backend proxy you control.

## Known limitations / next steps

- `clickElementWithText` does a full BFS per call; fine for typical screens, could be
  slow on very deep hierarchies.
- App-name matching in `openApp()` is simple substring/shortest-label matching plus a
  small hardcoded alias map (`settings`, `chrome`, `gmail`, ...) — good enough for demo
  purposes, not a fuzzy-match/NLU-grade resolver.
- No foreground/persistent notification for "always listening" mode yet — continuous STT
  currently only runs while `MainActivity` is in the foreground.
- No unit/instrumentation tests included yet — `CommandParser` in particular is a good,
  cheap target for a first test suite (it's a pure function).
