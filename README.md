# Plane for Android

A voice and text assistant for Android 14 and later. Plane can start a safe first step while you’re still speaking, find time on a calendar, draft a message, prepare timers and open supported apps. Pair a computer running MiniCPM-o 4.5 for live conversation and screen guidance.

**[Android builds](https://github.com/LoganBaird-Levenick/Plane/actions/workflows/android.yml)** · [Pair a computer](host/README.md) · [Engineering spec](docs/engineering-spec.md) · [Decision schema](docs/decision.v1.schema.json)

## Try the preview

From a successful Android run, download the **Plane-ARM64** artifact for a recent 64-bit ARM phone or **Plane-Android** for the universal debug build. Extract the ZIP and open the APK on the device. Android may ask you to allow this installation source. The app is a test build signed with the runner's temporary debug key. A later run can require uninstalling the previous preview, which clears its local data. There is no Play Store release or background account requirement.

1. Type an example or tap the microphone. The English recognizer is bundled in the APK. Microphone and notification access are requested when starting voice.
2. Try **“Find a free hour tomorrow after two and draft a text.”** Grant calendar read access when prompted and select calendars. A second instruction, **“Actually, make that after three”**, revises the time.
3. Review the draft, then choose **Open draft**. Plane checks that the time is still free. You choose a recipient and send inside the messaging app. If an app ignores draft extras, return to Plane to edit or copy the text.
4. Use **Stop** in the app or notification to end the task and mic. Pause releases capture. Resume returns to the task with the microphone off. Add the Plane Quick Settings tile for a shortcut.

| Try saying | What happens |
| --- | --- |
| “Open Clock” or “Open Calculator” | A stable speech prefix can open the app before the sentence ends. App launches require Plane to be in the foreground. |
| “Show stopwatch” | Start, record laps and draft a lap time. This is also the fallback when no Clock app handles the launch. |
| “Show tomorrow’s schedule” | Reads busy periods from selected visible calendars. The search ends at 6 pm in the phone’s time zone. Today and tomorrow, 30 or 60 minutes, and whole-hour start times are supported. |
| “Draft a message saying I’ll be there soon” | Creates an editable local draft. |
| “Set a timer for five minutes” | Previews the duration and lets the clock app handle the timer after confirmation. |
| “Directions to the airport” or “Search for weekend events” | Previews the query before opening a map or browser. |
| “Help” | Lists supported examples and launch targets. |

## Which parts run where?

- **On the phone** — A single audio input supplies streaming Zipformer recognition via sherpa-onnx. Local partials can begin a safe action without a server round trip. Native Kotlin and Compose handle permissions, calendar calculations, corrections and handoffs. A selected app may use its own network connection.
- **Optional paired mode** — Mic samples are also sent to the paired computer when listening. With separate consent, Android screen sharing adds up to one JPEG per second. Images are not automatically redacted. Only share non-sensitive apps. The model can speak while audio continues arriving. Unmatched typed requests with the microphone off can get an answer or a choice from a phone-generated action list. You review the suggestion. Speech output never becomes an executable command.
- **Device limits** — Plane uses Android intents, the calendar provider and its own UI. It cannot operate arbitrary third-party controls or confirm that an external operation completed. The test APK alone uses UI Automator for the Clock handoff. The more general autonomous UI planner, pointers over external apps, phone-only MiniCPM-o and the complete versioned protocol remain design goals. The [specification](docs/engineering-spec.md) describes those goals and proposed latency targets.

## Build from source

Use JDK 17, Android SDK platform 37.0 and Build Tools 36.0.0, Bash, curl, tar and sha256sum. Run the speech dependency script before Gradle sync. It fetches the pinned runtime and model from upstream GitHub releases, checks SHA-256 and extracts the English assets locally.

```bash
./scripts/speech-deps.sh
./gradlew testDebugUnitTest assembleDebug assemblePhone
python3 -m venv .venv
.venv/bin/pip install -r host/requirements.txt
.venv/bin/python -m unittest discover -s host -v
```

Use a fresh Android 15 Google APIs emulator with calendar permission ungranted to run `./gradlew connectedDebugAndroidTest`. Device tests use a disposable emulator. Do not run UI automation against a personal device. The preview APK contains no AccessibilityService, test runner, contacts permission, calendar write access or SMS-send permission.

The Gradle wrapper and [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) runtime are distributed by their upstream projects under the Apache License 2.0. Model source and configuration are documented in the [streaming English Zipformer guide](https://k2-fsa.github.io/sherpa/onnx/pretrained_models/online-transducer/zipformer-transducer-models.html). The separate [MiniCPM-o weights](https://huggingface.co/openbmb/MiniCPM-o-4_5) are never bundled in the phone app.
