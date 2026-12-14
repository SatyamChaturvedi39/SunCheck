# SunCheck · TinyThink Sprint ETE rehearsal and submission guide

For the December 14 submission use the [local phone guide](../dist/ETE/PHONE_ONLY_ETE.html). For the classic ESP32 with an INA219, use the [local hardware guide](../dist/ETE/ESP32_VOLTAGE_DEMO.html). The S3 bench below is a separate configuration.

## 1. Confirm your deployment route today

Use the exact title assigned in the class sheet. The project plan records **SunCheck: Is the solar panel dirty, or is it just cloudy?** Verify the spelling against the allotment. Include your name, register number, SDG 7 (Affordable and Clean Energy) and dataset credits. SunCheck Edge is the app name.

The December 2026 MAI524B-5 question paper assigns six marks each to five outcomes. Part 1(d) specifies an ESP-WROOM-32 DevKit with TensorFlow Lite Micro, or an **approved deployment simulation when the board is unavailable**. Mention the simulation at the start. The existing firmware targets an ESP32-S3, so confirm that variant too. The app measures live phone lux through Android's native sensor API. Android runs LiteRT. The Micro interpreter is used in the firmware and host test.

Suggested message to send yourself through the course channel:

> My allotted project is SunCheck. If an ESP32 is unavailable, may I use my offline Android app as the approved deployment simulation for 1(d)? It runs INT8 inference on live phone lux, shows the indicator, and lets the sensor drive a virtual solar-power experiment. I can show the Micro firmware, operator registration and host arena test. If I obtain an ESP32-S3 DevKitC-1, may I use that variant instead of the listed ESP-WROOM-32? Does the native phone sensor demonstration meet the input requirement?

Until the instructor confirms, describe this as a proposed simulation. If declined, ask for the accepted simulator or arrange the specified board immediately. Keep the phone as the main display where permitted.

## 2. Prepare your phone and evidence

1. Install [SunCheck 5.1](../dist/SunCheck-Edge-debug.apk) over the current app. In Files, open the APK and tap **Update**. Check for Report, Light meter, Lab and Bench. Turn Wi-Fi and mobile data off. Use Bluetooth only for the bench.
2. Open **Lab → Model → Speed → Run device benchmark**. Keep the screen open. Save a screenshot. Scroll below the timing bars and tap **Export benchmark JSON**. Record device model, Android version and all three inference medians and p95s. Use the inference row for all three models. The API 35 instrumented test on slide 3 measured 91.20 µs FP32, 91.95 µs PTQ and 114.70 µs QAT. A separate emulator UI run gave different rankings. For your phone, replace all three values together, change the device label and keep the benchmark JSON as evidence. The app uses the CPU, one thread, 20 warmups and 200 timed invocations per run over three runs per model. Label any emulator timing separately.
3. In **Light meter → Phone sensor**, cover the phone sensor for three seconds, then expose it to a bright lamp. Check lux and the LED preview. The signed INT8 light classifier transforms lux with log(1 + lux). It uses two confident decisions before toggling. Test the room beforehand and save a short recording of this action. A recorded station day is an illustration if the phone sensor fails. Confirm any substitution with your instructor.
4. In **Lab → Fault lab → Open Light Lab → Phone light sensor**, cover the sensor and tap **Set room dark**. Uncover it in brighter light and tap **Set room bright**. Vary brightness, then use **Step virtual reading**. Show an adequately bright case with zero simulated loss, followed by about 50% simulated loss. Only lux is measured here. The app maps brightness to a weather example and simulates electrical output. The inverter model calculates expected power.
5. In **Report → Explore sample day → Historical recording · June 14**, show the 11:30 recording of zero and prediction of 8,091.7 dataset units. Open 11:00–13:45 and explain the trigger at 11:30. Save an inspection note or export the PDF as supporting evidence. The original cause is unknown.
6. In **Lab → Fault lab**, select **Historical baseline → Reset → Partial shading**. Press **Step** three times. Expect Watch, Watch, Inspect. Tap **Restore observed power** and step twice for Recovering, Normal. The weather stays recorded and output is halved for the injected steps. Changing the slider by 50% need not produce exactly 50% prediction error.
7. Keep Replay and Manual for questions. **Replay → June 12 → Reset → Step** shows why the midnight comparison is skipped. **Manual → Try example weather → Analyze reading** estimates about 5,121.3 units for 0.4, 30 °C and 40 °C. Add 2,500 measured units for a single-reading Watch. Phone lux and the dataset irradiation scale are different.

## 3. What to record on the phone

You can demonstrate the installed models immediately. No Colab run, model upload, retraining or copy into Android Studio is required. The [executed notebook](../dist/ETE/SunCheck_TinyML_executed.ipynb) contains the run outputs. To reproduce the bundle later, use the pinned environment from the repo root and run `.\.venv\Scripts\python.exe ml\run_notebook.py` with the source data available. The comparison cell calls [the training and evaluation code](../ml/compare.py). Carry the source ZIP too.

**Before touching Update**, export any important sessions. Copy [the APK](../dist/SunCheck-Edge-debug.apk) by USB to Downloads, open it from Files and allow installation from Files only if prompted. Tap Update, then turn that permission back off. If Android reports a conflicting signature, keep the installed data and check the signing key before uninstalling. Reopen Lab → Model. Seeing Speed, Accuracy and Matrix confirms you have the new screen. If you prefer ADB, use [the Windows instructions](BUILD_AND_INSTALL_WINDOWS.md).

Enable Do Not Disturb, hide notifications and keep the phone upright. Set screen recording to 1080p if available. Enable the microphone for live narration or record your voice later. Verify a test clip has sound. Capture separate clips, pause on each result for three seconds, then trim and assemble them into one **3:00** video. Keep your full uncut screen recording as backup. If camera footage is unavailable, record the app and narrate your hand movements. Never present saved playback as live.

| Final time | Capture | What to explain |
|---|---|---|
| 0:00–0:15 | Slide 1, name, register number and exact deployment route | State the approved simulation at the outset if applicable. A solar operator needs to decide whether to inspect a power drop. |
| 0:15–0:37 | Report, historical June 14, select 11:30, then show the shaded interval | Recorded weather drives the offline prediction. A recorded zero beside about 8,092 expected is worth investigating. Its cause is unknown. |
| 0:37–1:02 | Light meter → Phone sensor. Show the lux number, cover the sensor, hold, uncover and hold under bright light. | The light classifier runs live on the phone. Lux alone cannot tell whether a solar panel is dirty. |
| 1:02–1:36 | With hardware use the bench clip below. Otherwise show Set room dark, Set room bright, Step virtual reading and a change of simulated loss in Light Lab. | Name each measured input and each simulated value. |
| 1:36–2:04 | Lab → Fault lab, Partial shading. Step three times, restore, step twice. | Early warning is immediate when the gap reaches 7%. Inspection requires three consecutive gaps of 20% or more. Two readings at 10% or less clear it. |
| 2:04–2:28 | Lab → Model → Speed. Run the benchmark, hold on the three medians, then tap Accuracy. | 209 parameters. Compare FP32 before quantization with two signed INT8 exports. State the phone model and measured median in microseconds. |
| 2:28–2:50 | Matrix → Early warning → PTQ. Scroll slightly until all four cells and precision/recall are visible. Scroll back to the top and switch to Inspection. | The warning catches 958 of 1,096 injections. The cautious rule catches fewer short dips. Neither number measures dirt classification. |
| 2:50–3:00 | Slide 5 with sources. | The operator verifies the cause. Next, validate on fresh labeled days from one physical panel. |

## 4. What to connect and film if the kit arrives

Use the [component-by-component guide](PANEL_BENCH.md) first. This is a small isolated 6 V, 80 mA demonstration panel only. Use the ESP32-S3 DevKitC-1 pinout. Do not transpose GPIO8 and GPIO9 onto an ESP-WROOM-32. Obtain approval for the S3 variant. No buzzer or GPIO4 wire.

1. With the board alone, flash [the sketch](../SunCheckLight/SunCheckLight.ino) using the three headers in the same folder. Select ESP32S3 Dev Module. The onboard RGB pin is GPIO38 on v1.1 and GPIO48 on the original revision. Use Bench → Find my board to check BLE. A missing-sensor status is expected here.
2. Unplug USB and cover the panel before changing connections. Connect both 3.3 V-compatible modules to ESP 3V3 and GND. Both SDA pins go to IO8. Both SCL pins go to IO9. Leave the BH1750 at 0x23 and the R100 INA219 at 0x40. Test the light sensor alone before adding the electrical circuit.
3. Connect panel positive to INA219 VIN+. Connect INA219 VIN− to one lead of the 100 Ω, 2 W resistor. Join the other resistor lead, panel negative and ESP GND. Keep panel positive away from board power and GPIO. Power the board by USB. Connect from Bench and check lux, voltage, current and mW.
4. Under steady bright light place both sensors and the panel so the BH1750 sees the same illumination as the panel. With firmware running, hold BOOT for about two seconds and release. Wait for eight bright samples with at least 5 mW and lux within 10% of the first sample. Look for Tracking output.
5. **Film the setup** with another camera if available, including the panel, exposed BH1750, load, ESP LED and phone. Simultaneously screen-record Bench. Record the uncovered state for 15 seconds with Uncovered → Start recording, select Panel shaded and cover only the panel for 5–10 seconds. A reading at or below 70% of estimated output for three samples should give Inspect panel and red. Keep light within ±20% of calibration. Otherwise the comparison pauses.
6. Select Uncovered, remove the shade and show three samples at or above 90% for recovery. Select Panel and sensor dimmed and cover both. Show Low light or Check reference conditions. Stop recording → Export session CSV. Disconnect and show Saved sessions → Replay saved session → Next saved reading. Keep CSV and uncut footage. Trim the 34-second clip to show the uncovered values, panel-only drop, red indication, recovery and dimming control.
7. State exactly what runs on the board. The INT8 light model gates comparison. The INA219 supplies real electrical measurements. Estimated load power equals reference mW times current lux divided by reference lux within the valid range. The firmware uses this local approximation because the inverter network expects different sensors. If calibration fails, show the actual failure, check lighting and load, and use the approved phone route if available.

## 5. Explain the results in the viva

[Full comparison](../reports/comparison.json) and [regression report](../reports/evaluation.md). The network estimates one inverter’s DC power from irradiation, air temperature and module temperature. Observed power enters only afterward. The chronological split has 2,101 training, 480 validation and 574 test readings. Training the network uses daylight rows. A common validation cutoff maximized paired row accuracy over 3–30% in whole points. The comparison reuses the previously examined June 12–17 test split. It is not independent field validation.

| Model | File bytes | MAE | R² | Early warning accuracy |
|---|---:|---:|---:|---:|
| FP32 before quantization | 2,664 | 380.31 | 0.8533 | 85.95% |
| INT8 post-training, deployed | 2,456 | 347.68 | 0.8582 | 86.04% |
| INT8 quantization-aware | 2,456 | 373.05 | 0.8578 | 85.90% |

QAT simulates 8-bit rounding in the forward pass while fine-tuning weights, selects the best validation Huber loss, then recalibrates and exports an integer graph. Its slightly higher recall comes with more original rows flagged. PTQ stays deployed. Avoid claiming this small difference proves superiority. The app computes timing locally and displays the saved evaluation separately. The original detector remains in use for inspection.

| PTQ decision | TN | FP | FN | TP | Accuracy | Precision | Recall | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Early warning | 928 | 168 | 138 | 958 | 86.04% | 85.08% | 87.41% | 86.23% |
| Sustained inspection | 1,044 | 52 | 775 | 321 | 62.27% | 86.06% | 29.29% | 43.70% |

The original class has 87.05% precision and 84.67% recall for early warning. The loss class is positive. Each rule sees 1,096 matched pairs from 33 reused windows. Test losses are 10%, 20%, 35% and 50% lasting 1, 3 or 6 readings. The early rule catches only 52.92% of 10% drops. Original readings may already contain anomalies, so the 168 positive controls are flags on original rows. Missed sustained losses cost generation. Excess alerts cost inspection time. No ground-truth dirt labels exist here.

The separate SRRL light model had zero misses on 1,956 bright records and zero false activations on 2,221 dark records. A threshold baseline tied it. The 143 twilight samples lack definite labels. The [light model results](../reports/light_evaluation.json) measure the station data. The Micro host test used 880 bytes of an 8,192-byte arena with AddFullyConnected. The S3 build uses 980,609 bytes of program space and 53,316 bytes of global memory. These are different from Android process PSS or physical board latency.

## 6. Rehearse a 20-minute slot

Use the [five-slide PowerPoint](../dist/ETE/SunCheck.pptx). Add your name and register number. On slide 3 use your phone model and three measured medians if you replace the emulator results. Keep the recorded timing units consistent.

| Time | Focus |
|---|---|
| 0–3 min | Introduce the route immediately and play the three-minute video. |
| 3–5 min | Slides 1–2. Explain the operator’s decision, chronological split, weather model and separate live sensor path. |
| 5–8 min | Show the offline phone report and Fault lab, including recovery and the low-light case. |
| 8–11 min | Demonstrate fresh sensor readings. Use the bench if available or the approved phone simulation. Explain a failure and the fix. |
| 11–13 min | Slide 3 and Speed. Run once and compare latency, model bytes and prediction error. |
| 13–15 min | Slides 4–5 and Matrix. Show the weak-loss case and the next real-world test. |
| 15–20 min | Viva. Keep Manual, Replay, ESP source, benchmark export and session evidence ready. |

The Classroom instructions originally allowed about ten minutes. If asked to shorten, retain the three-minute video, combine slides and live actions into five minutes and reserve two for viva. Describe any use of simulation at the start in either format.

## 7. Submit and verify

Use the earlier of **your evaluation slot** and **December 14, 11:59 PM**. Classroom shows late work is blocked. Aim to finish the upload on December 13.

- Attach source code or the executed primary notebook with outputs and its required project files. Include the deployed solar INT8 and light INT8 models and the FP32 and QAT comparison models. Keep raw Kaggle rows and the replay-bearing APK out of version control.
- Attach the three-minute video and deck of at most five slides. Acknowledge the Kaggle Solar Power Generation Data, NLR/NREL SRRL Baseline Measurement System, reused code, model sources, libraries and assistance in line with class rules. Credit the additional lux-to-power paper if used.
- Add the Git repository and video URLs to the provided class sheet as well. Open both with evaluator-equivalent access. Check the uploaded filenames, video audio, runtime and slides. Complete the Classroom submission action and verify its status.
- Bring the working system and local offline copies of the video, slides, code, models, phone benchmark and any approved hardware. Keep the approval message available.
