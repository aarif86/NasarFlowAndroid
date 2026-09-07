# Nasar Flow (Android)

An Android port of [Nasar Flow](https://flow.nasar.sg), the offline, on-device
speech-to-text app tuned for Singlish, Malay, and Arabic — including everyday
code-switching between them ("Bismillah, let's go makan lah"). Transcription
is meant to run entirely on-device via [whisper.cpp](https://github.com/ggml-org/whisper.cpp),
the same engine the existing iOS app (`MultilingualWhisper`, this repo's
sibling project) already ships.

This is a fresh scaffold, started tonight. **It is not a working app yet** —
there is no on-device transcription running end to end, no model bundled, and
no build has actually completed anywhere, on any machine. Everything in this
repo has been reviewed statically (file-by-file, symbol-by-symbol) but not yet
compiled, because the environment it was scaffolded in has no JDK, Android
SDK, or NDK installed. The first real proof that any of this works will be a
green run of [CI](.github/workflows/ci.yml), which hasn't executed even once
yet either, since nothing has been pushed to a remote.

## How it works (architecture)

Two Gradle modules:

- **`:app`** — the launcher activity, the custom keyboard (IME), and language
  routing. Depends on `:whisper`.
- **`:whisper`** — a thin JNI bridge to whisper.cpp. No UI, no Compose, just
  native code and the Kotlin `external fun` declarations that call into it.

whisper.cpp itself is vendored as a real git submodule at
[`third_party/whisper.cpp`](.gitmodules) (the same upstream project the iOS
app vendors at `vendor/whisper.cpp`), built straight from source by
[`whisper/src/main/cpp/CMakeLists.txt`](whisper/src/main/cpp/CMakeLists.txt)
into `libwhisper.so` via the NDK's CMake integration. Nothing from the
submodule is copied into this repo — every source file is referenced by
relative path out of the submodule checkout. This is a different approach
than the iOS app, which links a prebuilt `whisper.xcframework`; Android has no
equivalent prebuilt-framework story for whisper.cpp, so building the two
relevant `.cpp`/`.c` files directly is the normal way to do this on this
platform.

The JNI bridge itself is five functions, mirrored 1:1 between
[`WhisperBridge.kt`](whisper/src/main/java/sg/nasar/flow/whisper/WhisperBridge.kt)
(the Kotlin `external fun` side) and
[`jni.c`](whisper/src/main/cpp/jni.c) (the `JNIEXPORT` side): load a model
from a file path, run full transcription on a 16kHz mono float32 PCM buffer,
read back segment count and text, and free the context. Model files
(GGML/GGUF `.bin`, hundreds of MB each) are not part of this repo — they're
not platform-specific, so the same fine-tuned Singlish/English, Malay, and
Arabic models the iOS app already uses will load here unmodified once
something points `initContext()` at a local copy of one.

Language routing — deciding which model a clip should be transcribed with —
is a line-by-line Kotlin port of the iOS app's rule-based classifier: Arabic
Unicode-block detection plus curated keyword lists (Malay, Singlish, common
romanized Arabic/Islamic phrases). See
[`LanguageRouter.kt`](app/src/main/java/sg/nasar/flow/routing/LanguageRouter.kt);
its test suite reuses the iOS test fixtures directly rather than inventing new
ones, so it's a check on the port, not just a check that some code runs. Only
the text-in/decision-out classification step is ported — the two-pass
transcribe → classify → maybe re-transcribe orchestration around it needs a
live whisper.cpp engine, which doesn't exist yet.

### The keyboard: one thing that's actually *easier* here than on iOS

The iOS keyboard extension can't record audio at all — Apple has blocked
microphone access from keyboard extensions since iOS 8, no exceptions, even
with Full Access granted. That's why the iOS keyboard has to switch the user
into the main app to record, then hand the result back through an App Group
container and the clipboard.

Android's `InputMethodService` has no such restriction. This wasn't assumed —
it was checked against two real, published, open-source Android keyboards
that record and transcribe audio from directly inside their own IME process:
[FUTO Voice Input](https://github.com/futo-org/voice-input) and
[whisper-to-input](https://github.com/j3soon/whisper-to-input) (the closer
precedent: one `InputMethodService` with the mic key built into its own key
row, exactly this app's shape). The one real wrinkle both confirm — a
`Service` can't call `ActivityCompat.requestPermissions()`, so the first mic
tap without `RECORD_AUDIO` granted hands off to a small dedicated Activity
([`MicPermissionActivity`](app/src/main/java/sg/nasar/flow/keyboard/MicPermissionActivity.kt))
that asks, then falls back to the app-settings screen on a hard denial — is
solved in [`NasarFlowInputMethodService.kt`](app/src/main/java/sg/nasar/flow/keyboard/NasarFlowInputMethodService.kt)
using that same confirmed pattern.

Net effect: once the mic is wired up for real, Android's keyboard can
transcribe in-process, with no second app to switch into and no App
Group/clipboard hand-off to keep in sync — genuinely simpler than the iOS
version has to be, not a shortcut.

## What's real vs. what's a stub right now

**Real, working code (statically reviewed, not yet compiled anywhere):**

- Full Gradle multi-module structure, version catalog, and wrapper
- The whisper.cpp submodule, pinned and shallow-cloned, with a real CMake
  build wired to it
- The 5-function JNI bridge — Kotlin and C sides symbol-checked to match
  exactly, using real whisper.cpp API calls (`whisper_init_from_file_with_params`,
  `whisper_full`, `whisper_full_get_segment_text`, etc.)
- The IME's full lifecycle, its Compose-in-`InputMethodService` plumbing
  (`LifecycleOwner`/`ViewModelStoreOwner`/`SavedStateRegistryOwner`, none of
  which `InputMethodService` provides on its own), the permission
  request → hand-off → denied → Settings-fallback flow, and real key handling
  (letters, space, selection-aware backspace, editor-action-aware enter,
  switch-keyboard) against the actual `InputConnection`
- Language routing logic and its unit tests

**Stub / not implemented yet:**

- **No real audio capture.** Tapping the mic key runs a real on-screen timer
  and then inserts a bracketed placeholder string through the keyboard's
  `InputConnection` — there's no `AudioRecord` behind it yet.
- **No model files.** Bundling or downloading an actual `.bin` model is
  explicitly out of scope for this scaffold (large binaries).
- **No end-to-end transcription has ever run**, not once, on any device or
  emulator.
- **No CI run has actually happened.** The workflow file exists and is
  believed correct, but it has never executed — nothing has been pushed to a
  remote yet.
- **`MainActivity` is a placeholder screen** — a home for the app to grow
  into, not a real feature surface yet.

## Toolchain

| | |
|---|---|
| Android Gradle Plugin | 9.4.0 |
| Gradle (wrapper) | 9.6.0 |
| Kotlin | 2.4.20 |
| Compose BOM | 2026.06.00 |
| compileSdk / targetSdk | 36 |
| minSdk | 26 |
| NDK | 28.2.13676358 |
| JDK | 17 |

## Repository layout

```
app/                                  Main app module
  src/main/java/sg/nasar/flow/
    MainActivity.kt                   Placeholder home screen
    keyboard/                         The IME: service, Compose UI, permission hand-off
    routing/                          Language classification (ported from iOS)
    ui/theme/                         Compose Material 3 theme
  src/test/                           Pure JVM unit tests (language routing)
whisper/                              JNI bridge module (no UI)
  src/main/cpp/                       CMakeLists.txt + jni.c — builds libwhisper.so
  src/main/java/sg/nasar/flow/whisper/WhisperBridge.kt
third_party/whisper.cpp/              git submodule, pinned upstream (not committed as files)
.github/workflows/ci.yml              Unsigned debug build + unit tests, every push
```

## Getting started

```bash
git clone --recurse-submodules <this-repo-url>
```

If you already cloned without `--recurse-submodules`:

```bash
git submodule update --init --recursive
```

There is no verified local build path yet — no JDK/Android SDK/NDK was
available while this scaffold was put together, so `./gradlew assembleDebug`
has not actually been run against this tree by anyone. If you have Android
Studio or a full SDK/NDK install, that's the first thing worth trying; either
way, [CI](.github/workflows/ci.yml) is meant to be the source of truth once it
has a commit to run against.

## What "done" looks like for a first real milestone

No dates below — deliberately. In roughly the order they need to happen:

1. **A green CI run** — `assembleDebug` and the unit tests actually passing on
   GitHub's runner, proving the whole toolchain (Gradle/AGP/Kotlin/NDK/CMake
   versions, the whisper.cpp submodule build) fits together for real, not just
   on paper.
2. **A model file reachable on-device** — bundled or downloaded, at least one
   language, with `WhisperBridge.initContext()` pointed at it successfully.
3. **Real audio capture** replacing the fake timer in
   `NasarFlowInputMethodService` — an `AudioRecord`-backed recorder feeding a
   16kHz mono float32 buffer, which is what `fullTranscribe()` expects.
4. **One real transcription, end to end** — tap the mic key in the keyboard,
   speak, and see actual transcribed text land in a text field via
   `InputConnection`, with no fake/placeholder step anywhere in that path.
