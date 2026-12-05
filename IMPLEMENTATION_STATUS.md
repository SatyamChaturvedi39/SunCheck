# Implementation status

## Packaged APK retest on December 5, 2026

- Installed the APK from `dist` on the project’s Android 15 x86-64 emulator with airplane mode enabled and Wi-Fi disabled. The installed `base.apk` matched the distributed file byte-for-byte by SHA-256 (`8a0ad2b56324656d1e9d8b89ed8890a970b906cfc4297a34555316d9a12d6a58`). No physical device was connected.
- Reran 10 Python tests, four Kotlin JVM tests and five Android instrumentation tests. All 19 passed. Android exercised the bundled signed INT8 model against 36 Python reference vectors, checked the offline manifest, and ran the paired benchmark. [Instrumentation output](reports/logs/android-retest-instrumentation.log)
- An offline cold start displayed the midnight historical reading as Low light. The 50% partial-shading preset produced Watch, Watch and Inspect on three successive steps. Restoring the observed power produced Recovering and Normal. In Manual, irradiation 0.4, ambient temperature 30 and module temperature 40 produced expected power of 5,121.3 dataset units with observed power blank. [Inspection](reports/screenshots/retest/inspection.png) · [Recovery](reports/screenshots/retest/recovery.png) · [Manual result](reports/screenshots/retest/manual-expected.png)
- Imported a two-row CSV through Android’s file picker, analyzed the first row, force-stopped and reopened the app, then exported the persisted history. The new imported entry had observed power 4,000, expected power 5,121.35, state Watch, and the INT8 model hash. Replay paused when backgrounded and stayed paused on return. [Imported result](reports/screenshots/retest/imported.png)
- Exported and parsed a fresh benchmark from the Model screen. For 600 measured inferences per model, INT8 median/p95 were 0.182/0.635 ms and FP32 median/p95 were 0.177/0.346 ms on this emulator. [Exported benchmark JSON](reports/android_benchmark_retest_emulator.json)
- Light Lab produced virtual power from its slider and displayed 250 lux after dim/bright calibration with the emulator sensor. The first UI attempt encountered an Android System UI timeout during emulator startup. After dismissing it, the workflows passed. Android’s event log contained zero SunCheck crashes or application-not-responding events during the run. [Sensor screenshot](reports/screenshots/retest/light-lab-emulated-sensor.png)

## Environment

- Windows, Python 3.12.3, JDK 17, Android SDK and build-tools 35, Gradle 8.14.3.
- Original Kaggle Plant 1 CSVs downloaded and parsed. Training selected inverter `bvBOhCH3iADSZry`. The chronological folds contain 2,101 training, 480 validation, and 574 test readings. See the [data card](reports/data_card.md) for source hashes and cleaning counts.

## Training and export

- Trained the 209-parameter MLP on the selected inverter's daylight training data. Exported FP32 and signed INT8 from the same weights. FlatBuffer inspection verified the dense operator graph and INT8 I/O and tensors with INT32 biases.
- Validation selected per-tensor Dense weight quantization from two export variants. The signed INT8 model is 2,456 bytes and FP32 is 2,664 bytes. On held-out dates the MAEs were 347.68 for INT8, 380.31 for FP32 and 469.91 for the linear baseline in dataset power units. The paired experiment used 33 held-out windows. See the [evaluation](reports/evaluation.md).
- Python verification passed all 10 tests, including source parsing, date isolation, signed quantization, model graph inspection and replay integrity. The Windows sandbox required a workspace-local pytest temporary directory, which the build script now provides.

## Android build

- Core Kotlin app compiled with standalone LiteRT Interpreter 1.4.2. LiteRT 2.3.0 requires newer Kotlin metadata than the selected build toolchain reads. The 1.4.2 runtime uses the same signed tensor and CPU policy.
- The core debug APK passed the JVM and Android instrumentation suites on an Android 15 emulator in airplane mode. Instrumentation checked 36 Python golden vectors against real signed Android output bytes. A fresh app install and UI run verified replay, a 50% simulated fault reaching Inspect, the manual screen, and FP32/INT8 benchmarks.
- Added Light Lab, CSV import, a bounded on-device history, and history CSV export after the core tests passed. The full Windows training-to-APK command passed with 10 Python tests, four Kotlin JVM tests, and five Android instrumentation tests. Retraining and export produced identical INT8 and FP32 model hashes, and a fresh dataset acquisition reproduced the CSV hashes.
- Physical-phone timing and room-light verification remain pending a connected Android phone.

## Packaged APK and emulator evidence

- [SunCheck-Edge-debug.apk](dist/SunCheck-Edge-debug.apk), 31,038,216 bytes. [SHA-256 checksum](dist/SHA256SUMS.txt). Verified Android APK Signature Scheme v2, minimum API 24, and ARM64, ARMv7, x86, and x86-64 native libraries. APK zip alignment and ARM64/x86-64 native ELF load segments meet 16 KiB alignment. The APK manifest has no Android Internet permission.
- Android 15 x86-64 instrumentation measured 600 invocations per model. INT8 median and p95 were 0.056 and 0.317 ms. FP32 median and p95 were 0.053 and 0.294 ms. [Instrumented emulator benchmark JSON](reports/android_benchmark_instrumented_emulator.json).
- The final APK was installed and cold-started while the emulator had airplane mode enabled and Wi-Fi disabled. See the [replay](reports/screenshots/replay-low-light.png), [Lab inspection](reports/screenshots/lab-inspection.png) and [benchmark](reports/screenshots/model-benchmark.png) screenshots. [In-app emulator benchmark JSON](reports/android_benchmark_emulator.json).
- The offline Lab reached Inspect at a 50% injected loss, then Recovering and Normal after restoring recorded output. Manual analysis returned an expected power from three user-entered weather values. The Light Lab produced virtual output from its brightness slider and calibrated against changing Android emulator lux values. See the [matched trace](reports/screenshots/lab-matched-trace.png), [recovery](reports/screenshots/lab-recovery.png), [manual prediction](reports/screenshots/manual-expected.png), and [emulated light sensor](reports/screenshots/light-lab-emulated-sensor.png).
- The offline file-picker checks loaded a CSV and ran the model on an imported reading. History survived a force-stop and cold start. The exported history CSV included the imported assessment and the exported benchmark JSON included 600 measured invocations per model from the final APK. Leaving the app paused replay and returning kept it paused. [Imported reading](reports/screenshots/imported-reading.png) · [Reading history](reports/screenshots/reading-history.png).
- Android Lint completed with zero errors, 14 warnings, and two hints. The report includes dependency-version notices and the application-context lifecycle heuristic. [Lint report](android/app/build/reports/lint-results-debug.html).
- The [Windows install guide](docs/BUILD_AND_INSTALL_WINDOWS.md) includes USB setup, exact ADB commands, phone-only sideload, and offline verification. Build logs are in `reports/logs`.
