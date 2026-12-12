# Handwriting recognition (Issue #17): decision record and isolation design

Status: **interface + stub only.** No recognition engine is connected, no
ML Kit dependency exists anywhere in the tree, and no UI entry point is
wired. Connecting an engine is a separate, later change that needs the
owner's decision on the points at the end of this document.

## What was verified (2026-12-12, Google's ML Kit documentation)

- ML Kit Digital Ink Recognition is the only practical engine for Japanese
  handwriting. It supports Japanese (`ja`, plus the `ja-x-gesture`
  classifier), 300+ languages in total, runs on-device in ~100 ms per line,
  and is free of charge (no API key, no per-call billing).
- Each language model is ~20 MB and is **not** bundled: it is downloaded on
  demand through `RemoteModelManager` before first use. After the download,
  recognition is fully offline and strokes never leave the device.
- The SDK (`com.google.mlkit:digital-ink-recognition:19.0.0`) is
  proprietary, and model delivery depends on Google Play services: on a
  device without Play services the model cannot be fetched and the feature
  cannot work.
- Its input is vector strokes (`Ink`: strokes of x/y/t points), which maps
  one-to-one onto XNotes strokes (`Stroke.sampleCount / xAt / yAt / tAt`).
  No rasterisation is needed. Accuracy assumes natural stroke order, and a
  `WritingArea` plus up to 20 characters of pre-context measurably help.

## Alternatives, and why they do not close the issue

- **Home-grown recognition:** Japanese online handwriting recognition
  (thousands of kanji plus kana) is a research-grade problem; out of reach
  for this project. The existing `ShapeRecognizer` recognises shapes for
  snapping, not characters.
- **Open source (Zinnia + Tegaki models):** still the only OSS stroke
  engine, but its Japanese model covers 52 kana only (no kanji, no voiced
  or small kana); the engine is unmaintained since 2016 and the models date
  from 2009 (measured in a 2026-11-05 CJK handwriting survey).
- **Image OCR (Tesseract etc.):** takes pictures, not strokes, and does not
  reach usable accuracy on Japanese handwriting.
- **MyScript iink SDK:** best-in-class quality, but commercial per-device
  licensing (25 free development licences; deployment pricing on request)
  and equally non-free, so it has the same F-Droid problem at higher cost.
- **The OS handwriting keyboard (Gboard etc.):** converts writing at input
  time, outside the app. It cannot search or convert handwriting already
  in a note, which is what this issue asks for. Vendor pen APIs (Samsung,
  Xiaomi, Boox) are not public contracts.
- **Cloud / AI route (Issue #5):** can do one-off "convert this selection"
  from a rendered image, but needs the network, spends quota, and cannot
  maintain an always-on search index over every page.

## Impact on the F-Droid / offline position

- F-Droid's inclusion policy requires the whole app to be FLOSS and
  explicitly allows a proprietary dependency only behind a build flavour
  that does not require it. An un-isolated ML Kit dependency ends F-Droid
  distribution; the isolated design below keeps a clean `foss` build.
- Offline: recognition itself is on-device, so the "ink never leaves the
  device" principle survives. The two dents are the one-time ~20 MB model
  download (network required, once, only after the user opts in) and total
  unavailability on Play-services-free devices. This mirrors the line the
  fork already drew for Drive sync (INTERNET exists for that feature only,
  and nothing opens a socket unless the user connects it).

## Isolation design

```
:app (core, ui, search, file format)
  │  implementation(project(":handwriting-api"))
  │  InkConversion (Stroke → InkStroke) stays here: it knows the app's model
  ▼
:handwriting-api                     ← this change: pure Kotlin JVM, no Android,
  com.xnotes.core.handwriting          no engine imports, plain JUnit tests
    HandwritingRecognizer (interface)
    NoHandwritingRecognizer (stub)
    HandwritingRecognition (factory door)
    InkPoint / InkStroke / RecognitionRequest / … (DTOs)
  ▲
  │  implementation(project(":handwriting-api")), registered by reflection
:handwriting-mlkit                   ← later, only if approved; never depends on :app
  MlKitHandwritingRecognizer           ML Kit imports live ONLY here
  build.gradle.kts: implementation("com.google.mlkit:digital-ink-recognition:…")
```

The arrows all point *into* `:handwriting-api`: it depends on neither `:app` nor
`:handwriting-mlkit`, so the contract can be built and tested with no Android SDK
and no engine on the classpath. That is what keeps the F-Droid flavour free of
ML Kit, and what lets `:handwriting-mlkit` arrive as a module `:app` opts into
rather than one it contains.

### The contract, as of this change

Four behaviours the interface fixes, each because a naive engine wrapper gets it
wrong:

- **Two questions, not one.** `enginePresent` is synchronous, cheap and
  local-only ("does this build carry an engine at all"): safe to read on any
  thread, and what decides whether the feature's entry points exist.
  `availability(languageTag, callback)` is asynchronous and answers the real
  "can it run now" question — ML Kit's `RemoteModelManager` returns a `Task`,
  and blocking on one on the main thread throws, so a synchronous
  `availability()` cannot be implemented. Its callback is invoked exactly once,
  on an unspecified thread; the stub answers immediately.
- **Downloads report how they went.** `downloadModel(languageTag,
  allowMobileData = false, callback: (ModelDownloadResult) -> Unit)` is
  Wi-Fi-only unless the user explicitly allowed mobile data, and ends in
  `Downloaded` or `Failed(reason)` — a reason for logs and diagnostics, not a
  string to show as-is. The stub always fails, with "no handwriting engine in
  this build".
- **`close()` ends delivery.** After `close()` returns, no pending
  `recognize` / `downloadModel` / `availability` callback is delivered:
  in-flight work is cancelled best-effort, so a callback already executing on
  another thread may still race its way out. The recognizer must not be used
  afterwards. It is an `AutoCloseable`, so `.use { }` is the normal way to own
  one, and `HandwritingRecognition.isEnginePresent()` closes the recognizer it
  creates on every path, including a probe that throws.
- **Empty ink is a success.** Ink with no points at all is never sent to an
  engine: `recognize` answers `Success(emptyList())` itself, in every
  implementation, and `InkConversion.strokesToInk` drops zero-sample strokes
  rather than passing them on.

Rules that keep the body clean:

1. **One interface.** Everything outside the engine module speaks only to
   `HandwritingRecognizer` and the DTOs in `:handwriting-api`
   (`com.xnotes.core.handwriting`). ML Kit types (`Ink`,
   `DigitalInkRecognizer`, `RemoteModelManager`) never appear in `:app` or in
   `:handwriting-api`.
2. **One dependency.** The ML Kit AAR is declared only in
   `:handwriting-mlkit`'s build file. `:app` reaches that module only from
   the `full` flavour (`fullImplementation project(":handwriting-mlkit")`),
   after product flavours `foss` / `full` are introduced. The `foss`
   flavour — the F-Droid build — contains no ML Kit classes at all.
   `:handwriting-mlkit` depends on `:handwriting-api` and nothing else of the
   app's: it has to compile with no `:app` on its classpath, which is what
   keeps the arrow pointing one way.
3. **Registration by reflection.** Startup tries
   `Class.forName("com.xnotes.handwriting.mlkit.MlKitHandwritingFactory")`
   and falls back to the stub. This is the module-scale version of the rule
   Drive sync already follows (Play services knowledge confined to
   `sync/DriveAuth.kt`): absence is a normal state, not an error. Because the
   name and the no-arg constructor are the lookup, R8 has to keep both — see
   the placeholder keep rule in `app/proguard-rules.pro` (the class does not
   exist yet; the rule is inert until it does). A renamed factory does not
   crash: it makes the engine silently absent, which is the one failure this
   feature cannot report.
4. **Absent means invisible.** When `enginePresent` is false, or the
   asynchronous availability comes back `ENGINE_ABSENT`, callers do not render
   the feature's entry points at all. When it is `MODEL_NOT_DOWNLOADED`, the
   only entry point is the explicit download action (user-initiated, ~20 MB,
   Wi-Fi-only unless the user allows mobile data). Nothing downloads, and
   nothing phones home, before that action.
5. **Recognition results are derived data.** Recognised text is an index
   beside the note (like `PageTextCache` for PDF text), never written into
   the `.xnote` file, so notes stay readable by builds without the engine
   and by upstream.

## What the owner still has to decide

1. Whether ML Kit goes in at all (with F-Droid kept via the `foss`
   flavour), or not at all.
2. Whether shipping two builds (`full` for Play/GitHub, `foss` for
   F-Droid) is acceptable.
3. Scope of a first engine connection: "convert selected strokes to text"
   only, or also "recognise every page into the search index".
4. The model-download UX: an explicit opt-in flow (recommended). The API
   already takes an explicit `allowMobileData` and defaults it to Wi-Fi-only;
   what is open is whether the download action offers mobile data at all.
5. Whether the Issue #5 AI route ("convert this selection" via the cloud)
   should land first as a stopgap.

