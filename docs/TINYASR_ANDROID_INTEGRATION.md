# TinyASR Android integration notes

Status: verified integration research; implementation is not yet complete.

## Verified upstream contract

- Upstream engine: https://github.com/dkaraush/tinyasr
- Upstream engine license: Apache-2.0 (Cargo.toml and LICENSE on upstream main).
- C API is enabled with Cargo feature `c-api`; the public header is `include/tinyasr.h`.
- Android target documented upstream: `aarch64-linux-android`; link the resulting static library and call it through a small JNI bridge.
- Audio passed to the engine must be mono, 16 kHz, float32 in [-1, 1].
- Streaming API: `tinyasr_load_file` or `tinyasr_load`, `tinyasr_session_new`, `tinyasr_session_push`, `tinyasr_session_finish`, and matching free functions.
- A recognition session accepts exactly one language code. Bengali is `bn`.
- Model catalogue: https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json
- The current catalogue includes a dedicated `bn.tzf.gz` pack. The app must select the highest model version not exceeding `tinyasr_version()`, decompress before loading, and include the required Silero VAD model.
- The optional `tinypar` helper is for paragraph formatting; `tinylid` is for language identification and is not required for a Bengali-only first implementation.

## ALU implementation sequence

1. Add a reproducible Android ARM64 native build for the pinned upstream TinyASR revision and retain the upstream license/attribution.
2. Add a small JNI layer exposing model load/free, language enumeration, session start/push/finish/free. Keep all calls for a model serialized on one dedicated engine thread.
3. Capture microphone audio with Android `AudioRecord`, convert PCM to mono 16 kHz float32, and feed bounded chunks to TinyASR. Do not call Android `SpeechRecognizer`.
4. Add a model manager for the Bengali pack and VAD asset: download to temporary files, verify expected metadata/checksum when supplied by the catalogue, decompress safely, then atomically install. Support Wi-Fi-only downloads, resume where supported, storage checks, deletion, and cleanup.
5. Adapt the existing voice UI/state callbacks to TinyASR partial and commit events; preserve the existing permission flow and Bangla punctuation tests.
6. Run CI builds/tests and then require real-device testing for Bengali recognition, latency, memory, interruption, and recovery before calling the feature complete.

## Constraints and safeguards

- Keep changes on `dev/tinyasr-keyboard`; do not modify `main`.
- Do not bundle the 35+ MiB Bengali model in the APK; download it on demand.
- Keep only one ASR model resident by default and unload it when appropriate; published upstream memory figures are estimates, not ALU device measurements.
- Do not claim offline TinyASR works until the app has loaded the Bengali model and successfully transcribed real microphone audio on a device.
- Keep the existing upstream keyboard copyright and NOTICE attribution intact.
