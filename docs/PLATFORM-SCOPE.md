# ALU Keyboard — Android-only project scope

ALU Keyboard is developed **only for Android mobile phones**.

## Supported platform
- Android mobile phones (Android app and system keyboard / IME).

## Not supported
- Windows
- macOS
- Linux desktop distributions

No desktop release, installer, package, native engine, desktop CI job or desktop website publishing is part of this project.

## Build configuration
- Gradle includes only Android app and shared JVM/Android modules.
- The shared engine-platform module has only its JVM target.
- Desktop engine and PC-only model-training modules are not included in the Gradle build.
- Windows and Linux desktop CI workflows have been removed.
- The website publishing workflow has been removed so legacy desktop pages are not automatically published.

## Legacy source retention
The old `desktop/`, desktop documentation and website assets may remain in the repository temporarily as **inactive historical source**. They are not supported, built, tested, packaged or released by ALU Keyboard. Keeping them temporarily avoids a destructive bulk deletion before confirming whether any shared resource or legal notice is referenced elsewhere. They can be removed in a later audited cleanup.

## Attribution
The original upstream project is identified only in copyright, licence and attribution notices where legally required. Its other platform support does not define ALU Keyboard's scope.
