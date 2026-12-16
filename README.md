# MONK INFINITY

MONK INFINITY is a standalone Android assistant project. It is separate from MONK CHAT.

## Current stage: 0.1.0 foundation

- Native Android app using Kotlin and Jetpack Compose.
- Dark premium interface with an animated violet/cyan energy core.
- GitHub Actions workflow that builds and uploads a debug APK.

## Planned modules

1. MONK JARVIS — voice assistant.
2. MONK CORE — interactive energy core.
3. MONK VISION — camera-based scene and text understanding.
4. MONK COMMAND — Android app and device actions, subject to Android permissions.
5. MONK MEMORY — conversation context and user-controlled memory.
6. MONK HOLOGRAM — animated 3D assistant avatar.
7. MONK SECURITY — link and file safety checks.
8. MONK CONTROL — compatible smart-home integrations.
9. MONK AUTOPILOT — reminders and scheduled tasks.
10. MONK INFINITY — the unified experience.

## Build

The GitHub Actions workflow runs on pushes to `main` and can also be started manually from the Actions tab. The APK is uploaded as the `monk-infinity-debug` artifact.

## Important

The current build is a UI foundation, not a functioning AI assistant yet. Voice recognition, AI connectivity, camera analysis, background wake-word listening, memory storage, and device integrations still need implementation. Background microphone use must follow Android permission and foreground-service requirements.
