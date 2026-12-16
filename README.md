# MONK INFINITY

MONK INFINITY is a standalone Android assistant project, separate from MONK CHAT.

## Current stage: 0.2.0 — voice + camera vision foundation

- Native Android app using Kotlin and Jetpack Compose.
- Dark premium interface with an animated violet/cyan energy core.
- Russian speech input through Android's installed speech-recognition service.
- Russian speech output through Android Text-to-Speech (TTS).
- A small offline command/reply layer for greetings, time, date, and help.
- MONK VISION camera screen using CameraX live preview and in-app photo capture.
- Photo analysis using up to 20 returned ML Kit image labels (base model: 400+ general categories) and up to 10,000 characters of extracted Latin-script text.
- Scrollable analysis output so long OCR results remain readable.
- Camera captures are decoded from their file URI before ML Kit processing; gallery content URIs use the Android content resolver.
- GitHub Actions workflow builds and uploads a debug APK.

## Free-first architecture

The project is being developed without mandatory paid AI APIs:

1. **Voice input:** Android SpeechRecognizer / system recognition service. Availability and offline recognition depend on the device and installed language packs.
2. **Voice output:** Android TextToSpeech. The voice and quality depend on the TTS engine and installed Russian voice data.
3. **Local assistant logic:** simple commands run on-device.
4. **Next AI step:** evaluate an on-device language model. A genuinely generative local model requires downloading model weights and enough RAM/storage; speed and supported model size depend on the phone.
5. **Vision:** evaluate on-device ML Kit / other compatible models for camera tasks.
6. **Memory:** local, user-controlled storage.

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

Pushes to `main` and manual runs from the Actions tab build a debug APK. The artifact is named `MONK-INFINITY-debug`.

## Important limitations

This is an early prototype, not yet a full conversational AI. The current offline reply layer uses predefined local responses; it does not understand arbitrary questions like a large language model. Android speech recognition may use an installed system service and may require internet unless an offline language pack is available. Background wake-word listening is not implemented and must respect Android microphone permissions and foreground-service rules. No API keys or paid AI services are required by the current prototype.
