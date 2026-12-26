# Inkwell

A handwritten notebook for Android: open it, write with a finger or a stylus, and the ink stays
sharp and continuous. It is a from-scratch app in the spirit of the iFLYTEK AINOTE 2 e-ink tablet:
a paper-like note surface first, with recording, transcription and summarising to follow.

The name is a placeholder. Rename the repo and the app whenever you like.

## What works today

- **Notes list** with create, open and delete. Every note is a small JSON file in the app's
  private storage, so nothing leaves the device.
- **The writing surface**: pen, highlighter and eraser, three thicknesses, three ink shades,
  undo / redo / clear, and paper rules.
- **Light-touch writing.** Pressure is used when the screen reports it; when it does not (most
  phones report a constant value) the width comes from stroke speed, smoothed so it never beads.
- **Palm rejection**: while a stylus is down, finger and palm contacts are ignored.
- **Recording** per note: a big timer, a live level meter, files saved on the device, with a
  transcript button that is not wired to a service yet.
- **Handwriting to text** behind a button, using Google ML Kit digital ink. See the warning below.
- **Reading**: PDF pages rendered in the app, and ePub through the Readium navigator (real
  pagination, font size adjustable while reading).
- **Export**: PDF (the pages as drawn), a real `.docx` (OOXML, one page image per note page), and
  Android share.
- **Transcription and minutes** through Google Gemini, with the user's own key in Settings. A
  one-time consent screen names exactly what leaves the phone before the first request.
- **Crash-safe recording**: audio is written as ADTS/AAC, so a recording cut off by a kill is
  still playable, and a pending marker lets the next launch adopt it.
- **The icon set** in `res/drawable-nodpi` is drawn art, not emoji: 30 thin ink-line glyphs,
  shipped as transparent PNGs and tinted at draw time.

## Data on the device

Notes, recordings and tasks live in the app's private storage and are **excluded** from Android
cloud backup, so the README's promise holds. Note files are written to a temporary file and renamed
into place, so an interrupted save cannot truncate a note. The only things that ever leave the
device are the recording and its transcript, and only when the user taps transcribe and has
accepted the consent screen.

## Decisions on record

| Decision | Choice | Why |
| --- | --- | --- |
| Language / UI | Kotlin + Jetpack Compose | Best stylus and low-latency drawing APIs on Android, and the roadmap (recording, playback, on-device AI) is all Android-native. |
| Minimum Android | `minSdk 24` (Android 7.0) | Covers the phone in hand and most cheap tablets. |
| ABIs | `armeabi-v7a` + `arm64-v8a`, plus a universal APK | The target phone is 32-bit; newer phones need arm64. |
| Licence | Apache-2.0 | Permissive, patent grant, easy to relicense to GPL before the first public push if that is preferred. |
| Handwriting OCR | Google ML Kit digital ink, **closed source** | It is the only handwriting engine that runs offline on a 32-bit device today. It is Google proprietary code linked into the app. It sits behind `HandwritingRecognizer`, so it can be swapped or removed. |

### Known risk: Arabic handwriting on a low-end device

There is no good lightweight open Arabic handwriting recogniser that runs well on a 32-bit phone.
Treat handwriting-to-text as a research risk, not a promise. The editor never depends on it: if the
model is missing or the device is too slow, the button reports that and the ink still works.

## Build

This machine cannot build an APK (no Android SDK, 1 CPU, 2 GB RAM). The GitHub Actions workflow in
`.github/workflows/build.yml` does it on every push to `main` and on every `v*` tag, producing three
APKs: `armeabi-v7a`, `arm64-v8a` and universal. Tag releases get the APKs attached automatically.

To build locally on a machine with the Android SDK:

```bash
gradle wrapper --gradle-version 8.7   # once, creates ./gradlew
./gradlew :app:assembleDebug
```

Requires JDK 17.

## Layout

```
app/src/main/java/com/inkwell/notes/
  ink/      InkStroke (samples + ribbon outline), InkCanvas (input + painting), width model
  data/     Note, NoteCodec (JSON), NoteStore (files)
  ocr/      HandwritingRecognizer interface + the ML Kit implementation
  ui/       Theme, HomeScreen (notes list), NoteScreen (editor + toolbar), App
```

## How the ink works

Each stroke keeps every sample the system delivers, including the historical samples that arrive
batched inside a single pointer event. The samples are turned into one closed outline (a ribbon
whose half-width follows pressure or speed) and painted as a single fill, so a stroke can never
break into dashes, and joins cannot show seams. Width is smoothed along the stroke so jitter does
not show up as beads.

This design came out of a bug: an earlier web prototype painted each new segment separately and
drew only one segment per input event, which left regular gaps on phones that batch touch samples.
The fix, and the reason the ribbon exists, is documented in `InkStroke`.

## Next

1. Verify the ML Kit Arabic model tag on a real device (`MlKitHandwritingRecognizer.CANDIDATE_TAGS`).
2. Wire the transcript to a transcription service, then minutes and summaries.
3. Palm rejection while a stylus is in use.
4. Recording with a live waveform, then transcript and minutes.
5. Low-latency front-buffered ink (`androidx.graphics.lowlatency`) on Android 10+.

## Signing

Two keys, deliberately kept apart:

- **Development builds** (`debug`) are signed with `keystore/dev.p12`, a throwaway key committed to
  the repository so every contributor gets the same signature. These APKs are never shipped.
- **Shipped builds** (`release`) are signed with a private key that exists only in GitHub Actions
  secrets: `INKWELL_KEYSTORE_B64` (base64 of the .p12), `INKWELL_KEYSTORE_PASSWORD`,
  `INKWELL_KEY_ALIAS` and `INKWELL_KEY_PASSWORD`. The workflow writes the key to a temp file and
  points Gradle at it; nothing about the key is in the repository.

Without those secrets a release build is unsigned, and the workflow refuses to attach it to a
release. Create the key once, keep a copy somewhere safe, and every later APK installs over the
last one:

```bash
keytool -genkeypair -v -keystore inkwell-release.p12 -storetype PKCS12 \
  -alias inkwell -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Inkwell, O=<your name>, C=EG"
base64 -w0 inkwell-release.p12   # paste into the INKWELL_KEYSTORE_B64 secret
```
