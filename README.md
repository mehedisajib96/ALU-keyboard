# ALU Keyboard (আলু কিবোর্ড)

A Bangla-first keyboard for **Android mobile phones only**. Windows, macOS and Linux desktop versions are not supported or built.

## Project direction

ALU Keyboard uses the existing Jolpai Keyboard codebase as its starting point. The Android keyboard foundation, layouts and typing interface are being adapted for ALU. The intended voice-typing engine is **TinyASR only**; Google Speech Recognizer, Google ML Kit speech recognition and other speech engines are not part of the plan.

The main APK is intended to stay lightweight. Bangla and English TinyASR models will be managed as separate optional downloads, rather than bundled into the base APK.

## Current status

- Repository: [mehedisajib96/ALU-keyboard](https://github.com/mehedisajib96/ALU-keyboard)
- Active development branch: `dev/tinyasr-keyboard`
- The ALU-facing app label and Gradle root project name have been updated.
- Package namespace and source package paths have **not** yet been migrated; they are still tied to the inherited code and must be changed as one tested refactor.
- TinyASR integration and model management are not yet implemented.
- No APK build or device test is claimed by this README.

## Build

Use the Gradle wrapper from the repository root:

```bash
./gradlew :app-shell:assembleFullDebug
```

On Windows:

```powershell
.\gradlew.bat :app-shell:assembleFullDebug
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/ROADMAP.md](docs/ROADMAP.md) for inherited architecture notes and ongoing work.

## Upstream attribution and licences

This project is based on [Jolpai Keyboard](https://github.com/Yeamin-Talukder/jolpai-keyboard) by Md Yeamin Talukder. The upstream project name is retained only where needed to identify the original source and preserve copyright, licence and attribution notices. See [LICENSE](LICENSE), [NOTICE](NOTICE), and the third-party notices in individual folders.

ALU Keyboard is an independent downstream project and is not affiliated with or endorsed by the upstream author.
