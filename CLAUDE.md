# Nasar Flow - Android (NasarFlowAndroid)

Android port of the on-device Singlish/Malay/Arabic dictation app, using whisper.cpp via JNI. Shared product rules and brand: see the `nasarflow-hub` repo (sibling folder). iOS is the reference implementation (`MultilingualWhisper`).

## Build and distribution
- Default branch is `master`. CI (`.github/workflows/ci.yml`) runs `assembleDebug` and unit tests on every push.
- No Play Store: distribution is a debug APK sent directly to the owner, tested on a Pixel 3XL and a Samsung.
- The authoring environment may have no JDK/SDK/NDK or device. Treat CI as the first proof and a real device as the second; say plainly what is unverified.
- Native decode needs release-optimized native builds (debug was 6-7x slower).

## Scope
- Currently one model (Singlish/English) end to end; multi-model routing (classifier already ported and unit-tested) is not wired to live decode.
- Phase 6 of the playbook (porting iOS features) has not started. Port logic from iOS, don't redesign it.

## Rules
- Keep the language classifier word lists in sync with iOS `Utils/Constants.swift`.
- Never rewrite dialect; Raw output must stay retrievable.
- Brand: gold #B8932A must never be used as text on light backgrounds (2.9:1 contrast). See hub `brand/BRAND.md`.
- Another session may have uncommitted edits in this repo: commit only your own files.
