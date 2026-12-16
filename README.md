# MONK INFINITY

MONK INFINITY is a standalone Android assistant project, separate from MONK CHAT.

## Current stage: 0.8.0 — MONK BRAIN local conversation memory

- Native Android app using Kotlin and Jetpack Compose.
- Dark premium interface with an animated violet/cyan energy core.
- Russian speech input through Android's installed speech-recognition service.
- Russian speech output through Android Text-to-Speech (TTS).
- Four selectable speech profiles: MONK ORIGINAL, DEEP, NATURAL and ENERGY. These adjust pitch and speech rate using the installed TTS voice; they are sound profiles, not four separately synthesized speaker identities.
- The selected speech profile is saved locally and restored on the next launch.
- Users can select from Russian voices already installed in the Android TTS engine; availability depends on the device's installed voice data.
- The central energy core now has animated orbital arcs, moving light nodes, layered glow and a breathing highlight.
- A small offline command/reply fallback for greetings, time, date, and help.
- LiteRT-LM Android runtime integrated as the on-device generative AI engine.
- Local model import through Android's document picker (`.litertlm` files), with the model stored outside the APK.
- Text chat and voice-recognized prompts are routed to the local model after it is successfully loaded.
- Device diagnostics for model selection: device model, Android API, ABI, RAM and available app storage.
- Long TTS output is split into safe chunks rather than truncated.
- MONK VISION camera screen using CameraX live preview, in-app photo capture, and continuous live frame analysis.
- Live camera object labels are processed on-device with ML Kit, throttled to about one analysis every 850 ms to limit heat and battery use; up to six high-confidence labels are shown with confidence percentages.
- Four speech pitch/rate profiles plus selection of installed Russian Android TTS voices. Actual voice identities and quality depend on which Russian voices are installed in the system TTS engine.
- Photo analysis using up to 20 returned ML Kit image labels (base model: 400+ general categories) and up to 10,000 characters of extracted Latin-script text.
- Scrollable analysis output so long OCR results remain readable.
- Camera captures are decoded from their file URI before ML Kit processing; gallery content URIs use the Android content resolver.
- GitHub Actions workflow builds and uploads a debug APK. The 0.6.0 debug build completed successfully on 2026-12-16.

## Free-first architecture

The project is being developed without mandatory paid AI APIs:

1. **Voice input:** Android SpeechRecognizer / system recognition service. Availability and offline recognition depend on the device and installed language packs.
2. **Voice output:** Android TextToSpeech. The voice and quality depend on the TTS engine and installed Russian voice data.
3. **Local assistant logic:** simple commands run on-device.
4. **Local generative AI:** LiteRT-LM runtime is integrated. The model weights are not bundled in the APK; import a compatible `.litertlm` model separately. Model size, speed, RAM use and compatibility depend on the device. Gemma-family model downloads are subject to Google's Gemma terms.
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

This is an early prototype. The LiteRT-LM runtime and model-import path are integrated, but a model must still be imported and successfully loaded before arbitrary generative conversations work. The bundled offline fallback still uses predefined responses. Android speech recognition may use an installed system service and may require internet unless an offline language pack is available. Background wake-word listening is not implemented and must respect Android microphone permissions and foreground-service rules. No API keys or paid AI services are required by the local-runtime path. Cloud-based real-time video conversation is not yet implemented. The current live camera mode performs local object-label recognition only; it does not upload video to an online AI. A cloud multimodal session needs a protected backend and a configured provider account, and may incur usage charges. Multimodal image reasoning, Russian Cyrillic OCR, background wake-word listening, Android command execution, persistent memory, and the 3D avatar are not yet implemented.

Build validation requested for the latest 0.7.0 live-vision snapshot.


## MONK BRAIN 0.8.0

- Stores the latest 24 conversation messages (user + assistant) in a JSON file in Android's private app storage.
- Adds recent conversation context to the next local-model prompt, including after restarting the app.
- Memory is local to this installation and is not uploaded to a server.
- Say **«очисти память»** or **«удали память»** to erase the saved conversation; say **«что ты помнишь»** to check whether message history exists.
- This is conversation-history memory, not an automatic personal profile or a guarantee that the model will correctly recall every detail.
- The feature works when a compatible LiteRT-LM model is loaded. The predefined offline fallback does not have generative conversation memory yet.
- The model file remains separate and must be imported by the user.


## MONK VISION — live spoken detection

- Opening the camera starts continuous on-device frame analysis; no photo is taken or uploaded for this mode.
- ML Kit image labeling runs on the live CameraX stream, throttled to about 850 ms and using latest-frame backpressure.
- When the detected label set changes, MONK speaks a short Russian “Я вижу…” update, with a five-second minimum interval to avoid constant repetition.
- If a compatible local LiteRT-LM model has been imported and loaded, it turns the detector labels into a short spoken sentence. Without that model, MONK speaks the raw detected labels.
- This is still on-device object-label detection, not cloud multimodal scene understanding. It cannot reliably describe relationships, actions, or objects outside ML Kit's categories. It does not save frames to the gallery or send them to a server.
