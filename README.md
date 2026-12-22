# CodeDroid

Neue Android-App – Konzept in Entwicklung.

## Stack

- Kotlin + Jetpack Compose (Material 3)
- Min SDK 26, Target/Compile SDK 35
- Builds, Unit-Tests und Lint via GitHub Actions

## Build

Jeder Push auf `main` startet den Workflow **Android CI**. Er baut eine Debug-APK und stellt sie als Artifact `codedroid-debug-apk` bereit.

Lokal (mit installiertem Gradle 8.9 / Android Studio):

```bash
gradle wrapper --gradle-version 8.9
./gradlew :app:assembleDebug
```
