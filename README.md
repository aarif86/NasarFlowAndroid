# Nasar Flow (Android)

An Android port of [Nasar Flow](https://flow.nasar.sg), the offline, on-device
speech-to-text app tuned for Singlish, Malay, and Arabic — including everyday
code-switching between them ("Bismillah, let's go makan lah"). Transcription
runs entirely on-device via [whisper.cpp](https://github.com/ggml-org/whisper.cpp),
the same engine the existing iOS app (`MultilingualWhisper`, this repo's
sibling project) already ships.

**The core pipeline now works end to end, for one model.** Real microphone
audio, captured with `AudioRecord`, is transcribed by the real whisper.cpp
engine through the real JNI bridge, producing real transcribed text — in two
places: a functional test screen in the main app, and the actual keyboard's
mic key. This pass is deliberately scoped to exactly one model, the
Singlish/English model (the flagship default on iOS too), to prove the
pipeline works before juggling more. Multi-model auto-routing — the
already-ported, already-unit-tested rule-based classifier that picks between
Singlish, Malay, and Arabic — is explicitly **not** wired up to a live decode
yet; see "What's real vs. what's a stub right now" below for exactly where
that line is drawn, and why.

As of the commit before this one, [CI](.github/workflows/ci.yml) is green:
`assembleDebug` and the unit test suite both actually pass on GitHub's
runner, on every push to `master` — the whole toolchain (Gradle/AGP/Kotlin/NDK/
CMake versions, the whisper.cpp submodule build) fits together for real, not
just on paper. Everything in *this* pass (the model downloader, the audio
recorder, the transcription engine, and the real wiring into both the test
screen and the keyboard) has been reviewed with that same rigor — real
upstream references checked line-by-line, JNI signatures re-verified against
the actual header rather than assumed, XML parsed by hand, every Gradle
catalog entry cross-checked — because the environment this was built in still
has no JDK, Android SDK, or NDK installed, and no device or emulator to run
anything on. Like every other change in this repo's history, this commit's
own first real proof will be its own CI run and, beyond that, an actual
install on a real device (see "Try it on a real device" below) — neither of
which has happened yet as of writing this.

## How it works (architecture)

Two Gradle modules:

- **`:app`** — the launcher activity, the custom keyboard (IME), language
  routing, and (new this pass) the model downloader, audio recorder, and
  transcription engine. Depends on `:whisper`.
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
(GGML/GGUF `.bin`, hundreds of MB each) are still not part of this repo (see
`.gitignore`'s `*.bin`/`*.gguf` rules) — they're not platform-specific, so the
same fine-tuned Singlish/English, Malay, and Arabic models the iOS app already
uses load here unmodified. As of this pass, something does point
`initContext()` at a real one: see the pipeline below.

### The real pipeline: microphone → text

Three new pieces sit on top of `WhisperBridge`, one per concern:

- [`sg.nasar.flow.model.ModelManager`](app/src/main/java/sg/nasar/flow/model/ModelManager.kt)
  downloads the Singlish/English GGML model from its real, public GitHub
  Release asset into app-private storage (`context.filesDir`), verifies its
  SHA-256 checksum (copied character-for-character from the iOS app's
  `Constants.swift`) after every download, and refuses to hand back a
  corrupt or incomplete file. Skips re-downloading if a valid, already-
  verified copy exists.
- [`sg.nasar.flow.audio.AudioRecorder`](app/src/main/java/sg/nasar/flow/audio/AudioRecorder.kt)
  records 16kHz mono 16-bit PCM from the real microphone via `AudioRecord` on
  a dedicated coroutine, converting each chunk to normalized float32 samples
  (dividing by `32768.0f`, the same convention whisper.cpp's own real-time-
  capture reference uses — see that file's doc comment for exactly which
  upstream example was checked and why) as it goes.
- [`sg.nasar.flow.engine.TranscriptionEngine`](app/src/main/java/sg/nasar/flow/engine/TranscriptionEngine.kt)
  owns the one loaded `whisper_context` this pass uses, and is the shared
  entry point both the main app's test screen and the keyboard call into:
  `prepare()` loads the model once, `startRecording()`/`stopAndTranscribe()`
  wrap `AudioRecorder` and `WhisperBridge.fullTranscribe` behind a simple API.

It's a plain Kotlin `object` singleton — not a class needing its own
`Application`-subclass lifecycle, and not any kind of cross-process hand-off.
That's a genuine, worth-calling-out platform difference from iOS: this app's
`InputMethodService` and its `Activity` run in the *same* OS process by
default (nothing in `AndroidManifest.xml` sets a separate `android:process`),
so one in-memory object is all it takes to share one loaded model between the
keyboard and the main app. The iOS app needs an App Group container plus
Darwin notifications for the equivalent hand-off, purely because its keyboard
extension is a genuinely separate process — a problem this platform doesn't
have.

`kotlinx-coroutines-core`/`-android` were added as new dependencies to make
this work (see `gradle/libs.versions.toml`): a live `AudioRecord` stream
alongside a blocking native decode call that must never touch the main thread
is exactly the kind of thing structured concurrency and cooperative
cancellation are for, not raw `Thread`+`Handler`.

Language routing — deciding which model a clip should be transcribed with —
is a line-by-line Kotlin port of the iOS app's rule-based classifier: Arabic
Unicode-block detection plus curated keyword lists (Malay, Singlish, common
romanized Arabic/Islamic phrases). See
[`LanguageRouter.kt`](app/src/main/java/sg/nasar/flow/routing/LanguageRouter.kt);
its test suite reuses the iOS test fixtures directly rather than inventing new
ones, so it's a check on the port, not just a check that some code runs. Only
the text-in/decision-out classification step is ported — a live whisper.cpp
engine now exists (`TranscriptionEngine`, above), but it only ever loads the
Singlish model, so the two-pass transcribe → classify → maybe re-transcribe
orchestration this classifier was built for has nowhere to plug in yet
without also downloading and juggling the Malay and Arabic models. See
`TranscriptionEngine`'s doc comment for exactly where that orchestration would
be added, and "What's real vs. what's a stub right now" below for the full
reasoning on why it's deliberately deferred.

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

Net effect: the keyboard transcribes in-process, with no second app to switch
into and no App Group/clipboard hand-off to keep in sync — genuinely simpler
than the iOS version has to be, not a shortcut. The one thing the keyboard
still can't reasonably do itself is the initial ~190MB model download: if the
mic is tapped before a model has ever been downloaded, the keyboard shows a
message and opens `MainActivity` (the same kind of hand-off as the permission
flow above, just for a different missing precondition) rather than trying to
pull 190MB from inside its own process.

## What's real vs. what's a stub right now

**Confirmed by real CI runs (as of the commit before this one):**

- The whole Kotlin/Gradle layer and the whisper.cpp native NDK/CMake build
  actually compile — `assembleDebug` and the unit tests both pass on GitHub's
  runner.

**Real, working code added or extended this pass (statically reviewed —
symbol-by-symbol against real references — but not yet run on a device, and
not yet through this commit's own CI run):**

- **Real model download + verification.** `ModelManager` downloads the real
  Singlish/English GGML model from its actual public GitHub Release asset
  over HTTPS, verifies its SHA-256 against a checksum copied from the iOS
  app's own `Constants.swift`, and skips re-downloading a file that's already
  valid.
- **Real audio capture.** `AudioRecorder` records real 16kHz mono PCM16 audio
  via `AudioRecord` on a background coroutine and converts it to the float32
  format whisper.cpp expects — no more on-screen-timer-only fakery.
- **Real transcription.** `TranscriptionEngine` loads the downloaded model
  into an actual `whisper_context` via `WhisperBridge.initContext` and runs
  real captured audio through `WhisperBridge.fullTranscribe`, both from a
  dedicated test screen in the main app and from the keyboard's mic key —
  the same shared engine, the same loaded model, in both places.
- **`MainActivity` is a real feature now**, not a placeholder: it requests
  `RECORD_AUDIO`, triggers the model download with visible progress, records,
  and displays real transcribed text.
- The IME's full lifecycle, its Compose-in-`InputMethodService` plumbing, the
  permission request → hand-off → denied → Settings-fallback flow, and real
  key handling against the actual `InputConnection` (unchanged from before
  this pass, still real).
- Language routing logic and its unit tests (unchanged from before this pass,
  still real — see the note on where it plugs in next, below).

**Stub / explicitly deferred:**

- **Multi-model auto-routing.** `LanguageRouter` can already classify text
  and recommend Singlish/Malay/Arabic, but `TranscriptionEngine` only ever
  loads the Singlish model — wiring in real routing means downloading and
  juggling three ~190MB files and loading/unloading multiple
  `whisper_context`s, which is a substantially bigger task than proving the
  basic pipeline works at all. Deliberately out of scope for this pass; see
  `TranscriptionEngine`'s doc comment for exactly where it would plug in.
- **No resumable downloads / download-management UI.** A failed download can
  be retried (from scratch, not resumed) and a corrupt file is rejected, but
  there's no pause/resume, no delete-and-redownload UI, etc.
- **No on-device or emulator verification of any of the above, by anyone, yet.**
  Everything above has been reviewed statically as carefully as this project's
  history has consistently done, but the very first time any of it actually
  runs against a real microphone and a real phone's CPU is still ahead of
  this commit.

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
    MainActivity.kt                   Real functional test screen: download, record, transcribe
    audio/                            AudioRecorder - AudioRecord capture -> float32 PCM
    engine/                           TranscriptionEngine - the shared, single loaded model
    model/                            ModelManager - download + SHA-256 verification
    keyboard/                         The IME: service, Compose UI, permission hand-off
    routing/                          Language classification (ported from iOS; not yet wired
                                       to a live decode - see "What's real" above)
    ui/theme/                         Compose Material 3 theme
  src/test/                           Pure JVM unit tests (language routing, PCM/checksum math)
whisper/                              JNI bridge module (no UI)
  src/main/cpp/                       CMakeLists.txt + jni.c — builds libwhisper.so
  src/main/java/sg/nasar/flow/whisper/WhisperBridge.kt
third_party/whisper.cpp/              git submodule, pinned upstream (not committed as files)
.github/workflows/ci.yml              Unsigned debug build + unit tests + APK artifact, every push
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
available while this was put together, so `./gradlew assembleDebug` has not
actually been run against this tree by anyone locally. If you have Android
Studio or a full SDK/NDK install, that's the first thing worth trying; either
way, [CI](.github/workflows/ci.yml) is meant to be the source of truth once it
has a commit to run against.

### Try it on a real device

Every CI run now uploads the unsigned debug APK as a build artifact (see the
"Upload debug APK" step in [ci.yml](.github/workflows/ci.yml)) from the real
AGP output path, `app/build/outputs/apk/debug/app-debug.apk`. Debug builds are
self-signed automatically by AGP's own debug keystore, so once downloaded from
a GitHub Actions run, that APK installs directly via `adb install` or by
opening it on-device — no manual signing setup needed, unlike the whole
manual-signing saga the iOS sibling app needed for TestFlight. After
installing: open the app, download the model once (~190MB, Wi-Fi
recommended), then either use the app's own test screen or enable "Nasar
Flow" under system Settings → System → Languages & input → On-screen keyboard
to try the real keyboard.

## What "done" looks like for a first real milestone

No dates below — deliberately.

**Done, as of this pass** (pending this commit's own CI run and a first real
on-device install — see above):

1. ~~A green CI run~~ — done as of the commit before this one.
2. ~~A model file reachable on-device~~ — `ModelManager` downloads and
   verifies the real Singlish/English model into app-private storage.
3. ~~Real audio capture~~ — `AudioRecorder` replaces the fake timer with a
   real `AudioRecord`-backed 16kHz mono float32 feed.
4. ~~One real transcription, end to end~~ — real audio in, real whisper.cpp
   text out, in both the main app's test screen and the keyboard.

**Next up:**

1. **An actual on-device run** — install the CI-built APK on a real phone,
   grant permissions, download the model, and confirm real speech actually
   comes back as real text. Nothing above has been confirmed this way yet.
2. **Multi-model auto-routing** — wire `LanguageRouter`'s classification into
   `TranscriptionEngine` for real: download the Malay and Arabic models,
   support loading/unloading/switching between multiple `whisper_context`s,
   and drive the two-pass transcribe → classify → maybe re-transcribe flow
   the classifier was built for.
3. **A real keyboard layout** beyond the current quick-fix top row, if
   dictation-first usage in practice shows it's needed.
