# SunCheck Edge — Android TinyML Implementation Blueprint

## December 14, 2026 · Exam configuration for 5.3

Use the classic ESP32 and INA219 as a separate voltage experiment. Android's Home → ESP32 voltage demo runs the same signed INT8 model with simulated readings. The live firmware samples open-circuit voltage once per second and forecasts the next value from eight earlier accepted readings. Train locally using the voltage section of the notebook. The initial training data are synthetic. Evaluate against repeating the last value, then check on real, independently recorded days before claiming field performance.

Only calibrate under stable, uncovered conditions on a verified panel. Three consecutive deviations of at least 10% in the same direction trigger Inspect low or Inspect high. Two readings within 5% clear the alert. Show Serial Monitor and, where supported, the onboard LED. With an unverified panel leave it disconnected and declare the D command's simulated input. The separate weather model estimates power for one recorded inverter. Neither experiment determines the physical cause. The earlier ESP32-S3 design below is optional and uses different hardware.

**Original topic:** SunCheck: Is the solar panel dirty, or is it just cloudy?  
**Course:** TinyThink Sprint — MAI524B-5 | **SDG:** 7 — Clean Energy  
**New title:** SunCheck Edge: Offline INT8 Solar Power Prediction and Underperformance Detection on Android  
**Target:** Offline Android phone with an optional USB-powered ESP32-S3 mini panel bench
**Version:** 5.1, December 2026
**Cost:** Android-only ₹0. Bench parts budget under ₹500 as a target excluding ESP32 and delivery, assuming an existing data cable.
**December 12 evaluation update.** Keep the assigned project question on the title slide. Compare FP32, post-training INT8 and quantization-aware INT8 on identical held-out examples. Fit an early warning on validation pairs and show its matrix separately from persistent inspection. In Lab → Model, benchmark all three on the same CPU, report median and p95, preserve export and show the provenance and limitations. Keep the light classifier and panel reference separately identified. Use [the recording guide](docs/DEMO_SCRIPT.md) for a three-minute video and 20-minute slot. The pinout now excludes the buzzer.

**Current release scope.** The APK is the primary deployment. The notebook emits the ESP32-S3 panel monitor sketch and headers. Sections 0 through 15 document the original phone-only baseline. Where the baseline conflicts with this release overview, use this overview. Measured outcomes belong in [implementation status](IMPLEMENTATION_STATUS.md).

## Mini panel bench release

The Android app remains usable independently at ₹0. The optional physical bench adds BLE, an ESP32-S3 sketch, measurements and an onboard RGB indicator. This release overview supersedes the hardware and BLE exclusions in the original baseline below.

| Stage | Deliverable | Acceptance check |
|---|---|---|
| Assemble | ESP32-S3, BH1750, INA219 R100, 6 V 80 mA panel, 100 Ω 2 W resistor, breadboard and jumpers. Parts budget under ₹500 as a target excluding the board, existing USB cable and delivery. | In steady light the phone sees lux, positive current and load voltage. Measured current should approximately agree with load voltage divided by 100 Ω. |
| Acquire | Sample once per second. Run the station-trained INT8 brightness classifier on the ESP32. Send local BLE telemetry to the optional Bench tab. | Unplugging either sensor shows unavailable measurements and suppresses alerts. A disconnected board clears the live display. |
| Establish a reference | With the panel uncovered, capture eight stable bright readings. Estimate expected load power proportionally to lux within ±20% of reference light. The reference lasts until restart or successful recalibration. | Compare normal, panel-only shading, both dimmed and recovery. The red LED lights after three successive readings at least 30% below reference. Three readings at or above 90% of reference clear the alert. These are initial bench settings awaiting validation. |
| Collect | Save labelled sessions locally, step through their measurements, and export CSV including lux, voltage, current, measured power, reference estimate and state. | Check timestamps, units, missing values, labels and repeatability. Store the trial conditions and panel orientation alongside each export. |
| Train the panel profile after collection | Collect uncovered, panel-shaded and both-dimmed runs across multiple days and light levels using the same load and geometry. Hold out complete days. Fit expected mW on uncovered training data using lux only. Compare a simple calibrated baseline with a small fully INT8 regressor. | Select alert and recovery settings on validation days. On independent test days report mW error, false alerts, detection delay, size, RAM and target latency. Publish a separately identified power-model header and golden input/output fixtures only after evaluation. |
| Verify hardware | Flash the exact build to the target, run the four physical conditions, repeat after restart and disconnect/reconnect, and replay the captured sessions on Android. | Retain real CSVs, board timings, tested wiring and model version with the results. |

The inverter models continue to use their original three weather inputs and dataset units. The bench measures power delivered to a fixed resistor in milliwatts. The light classifier and the initial reference estimator serve different purposes. [Bench assembly and first trial](docs/PANEL_BENCH.md)

## Guided solar inspection

Open a public sample or import a compatible inverter CSV. Analyze every reading in chronological order and show expected and recorded power on a selectable chart. Group persistent shortfalls into inspection periods with onset, evidence, recovery, notes and reviewed status. Save recordings locally and export a readable PDF or evidence CSV. Unsupported inverter profiles and recordings without weather receive a raw trace and coverage report. Keep recorded, simulated and sensor observations identifiable.

Use a warm report background, dark ink, amber expected power, teal observed power, DM Sans, labeled navigation, line patterns and a textual reading timeline. The phone has four destinations: Report, Light meter, Lab and Bench. Keep historical replay, model comparison and manual measurements accessible inside the Lab.

## Two experiments in one reproducible notebook

Run **SunCheck_TinyML.ipynb** from the pinned local Python environment. Train and validate the inverter models on whole dates from Plant 1, report a second inverter separately, and benchmark signed INT8 against FP32 and a linear baseline. Train the independent light classifier from SRRL photometric illuminance, using measured horizontal irradiance for outdoor reference labels. Evaluate clear bright and dark periods separately from ambiguous twilight. Publish its threshold baseline, missed bright readings, dark false-ons and transition counts.

Generate Android model files, evidence fixtures and the SunCheckLight Arduino sketch and header from the same successful notebook execution. Verify byte equality between the Android light model and the C header. Preserve the previous deployment bundle on generation errors. See the [station instrument definitions](https://midcdmz.nlr.gov/srrl_bms/instruments.html).

## Portable indicator and release evidence

Use the same signed INT8 light model on Android and ESP32-S3. The phone uses TYPE_LIGHT or a labeled recorded day. The future board reads BH1750 illuminance and lights its RGB LED after two stable bright samples. Dark or unavailable input returns the indicator to off according to the shared transition rules. The phone and ESP32 require no backend. Local lux can respond to artificial lights.

Require golden vectors across Python, Android and a fixed-arena desktop Micro interpreter. Cross-compile the generated Arduino sketch and record the linker output. Keep host arena, target build resources and actual board measurements distinct. Upgrade-test the APK offline, preserve previous history, test missing inputs and file handling, and capture real report, inspection and recovery screens. Keep the APK and Kaggle rows out of version control.

## 0. Read this first — instructions to Codex

Implement this specification as a complete runnable Android application and reproducible ML experiment. This document supersedes the earlier ESP32/dual-panel SunCheck plan. Do not buy hardware, write firmware as a required deliverable, or require a solar panel, microcontroller, remote server, paid API, external weather feed, backend, cloud inference, account or continuous laptop connection. The Android phone is the inference device, not a display for laptop predictions.

- Inspect the workspace and installed tools. Create `AGENTS.md`, `README.md`, and `IMPLEMENTATION_STATUS.md`. Keep implementation status honest and update it after each milestone. Do not overwrite unrelated work.
- Prioritize a real dataset-trained model, fully integer-quantized model, working APK, offline inference and measured device benchmarks. UI polish comes after a vertical slice. Finish the MVP before adding optional features.
- Work autonomously on routine coding decisions. Ask only for unavoidable human inputs (dataset download, USB debugging approval, Android SDK installation approval, or ambiguous real data units). Continue unblocked tasks in the same session.
- Use reproducible seeds, pinned dependencies, tests, real build logs and explicit provenance. Never fabricate model accuracy, sensor observations, build success or Android benchmark measurements. If the dataset is unavailable, a clearly labeled synthetic development model is permitted temporarily, but must not be passed off as the final research model.
- No hardcoded prediction values, lookup-table pretending to be a model, or prerecorded prediction graph. Bundled replay data contains **inputs and observations**, and the app computes predictions at runtime on-device.
- Ship a debug APK that can be installed without publishing to Google Play. Do not claim release signing or store publishing.
- Avoid unsafe electrical work. No physical PV measurements are obtained from the phone's light sensor. Underperformance is an indicator, not a confirmed diagnosis of dirt, shading or an inverter fault.
- If the course mandates deployment specifically to a microcontroller, a phone alone does not fulfill that requirement. The instructor must approve this alternative. Describe it as resource-efficient Edge AI applying TinyML methods, not a completed microcontroller deployment.

## 1. Problem, rationale and research contribution

The uploaded `TinyThink Sprint – Project Title Selection (MAI524B-5) (1).xlsx`, first sheet, row 5 (project no. 4), gives the problem: “Predict expected output from weather readings and flag panels that underperform.” It names Kaggle Solar Power Generation Data and SDG 7 Clean Energy. This is the research scope to retain. The original dataset contains inverter-level generation and plant-level weather observations, so the new prototype flags underperforming monitored inverter channels rather than claiming to identify a specific individual panel.

Solar output naturally falls when sunlight is weak. A naive alert that triggers whenever power falls may wrongly recommend cleaning on a cloudy day. Instead, train a compact neural network on historical irradiation and temperature readings to estimate typical expected DC power. Compare measured (or clearly simulated) DC power to the expected value and warn only when the difference is substantial and persistent at adequate light.

**Research question:** Can a small fully quantized regression model estimate weather-conditioned solar output on a phone and detect differential power loss with fewer nuisance alerts than a fixed power threshold?

**Hypotheses to test, not claims:** The weather-conditioned detector should be less sensitive to normal low-light conditions than a fixed threshold. INT8 should reduce model storage while retaining useful prediction quality. The model should run with low latency on a physical Android phone without network access. A simple irradiance-based regression may perform as well as the neural network; report the comparison honestly.

**Contribution:** Real historical data + 209-parameter model + full INT8 quantization + interpretable residual-based detection + offline mobile digital twin + measured deployment metrics. This combines renewable-energy analytics and resource-efficient on-device computing.

**Limits:** No confirmed soil/fault labels in the named dataset are assumed. Historical measurements are not guaranteed clean or fault-free. The detector estimates underperformance relative to a learned typical baseline, not physical panel efficiency. Synthetic fault injections evaluate a defined simulation, not field diagnosis accuracy. The phone cannot measure PV electrical generation, module temperature or solar irradiance without external instrumentation or imported measurements. Never claim rooftop monitoring, energy savings or cleaning effectiveness validated in the field.

## 2. Deliverables and scope priorities

### P0 — mandatory for demo

1. Reproducible Python training pipeline from the real Kaggle CSVs, with temporal splits and baseline comparisons.
2. FP32 and fully INT8 `.tflite` models, model metadata, metrics and golden input/output tests.
3. Native Android app (Kotlin) running the bundled INT8 model using CPU inference in airplane mode.
4. Three modes: historical replay, interactive virtual solar lab, and single-reading manual analysis. Manual entry can accept imported/externally measured values but must never pretend phone readings are electrical data.
5. Clear state labels, expected vs observed generation plot, explainable loss percentage, and inspection guidance.
6. Model information and benchmark screen; local measurements of inference time, model byte size and memory where available; export actual results.
7. Installable APK, documentation, test suite, screenshots from an actual working app, and demo script.

### P1 — after P0 works

- Light Lab using the phone's real ambient-light sensor to drive a virtual weather experiment (described below).
- Import CSV via Android Storage Access Framework, local session history, CSV export.
- Optional host-built LiteRT Micro smoke test for portability, not a replacement for real microcontroller testing. Do not delay the APK to implement this.

### Explicitly out of scope

Physical ESP32 or Arduino deployment for the phone release, solar panel purchase, BLE, cloud sync, weather API, GPS, camera-based dirt classification, continuous background surveillance, login, ads, generative AI, payment, custom hardware, production IoT. No deep vision network is necessary. Keep it focused.

## 3. Technology and environment

| Component | Choice |
|---|---|
| Development | Windows + Antigravity/Codex; Android Studio for SDK, device manager and debugging |
| Training | Python 3.11 virtual environment; NumPy, pandas, scikit-learn, TensorFlow/Keras, matplotlib, pytest |
| Export | TensorFlow Lite converter, full signed INT8 input/activations/weights/output; INT32 biases as expected |
| Mobile | Kotlin, native Jetpack Compose (Material 3), min SDK 24, use an installed stable target/compile SDK |
| Runtime | Bundled standalone Google LiteRT Android runtime, CPU only; choose a verified compatible version |
| Storage | APK assets, in-memory bounded history; optional app-private files / SAF |
| Visualization | Compose Canvas or simple native chart; avoid heavy web/chart dependencies |
| Cost | Free tooling; one-time internet for dependencies/dataset only |

Google currently recommends its `CompiledModel` API for new Android inference. Inspect its supported signed INT8 I/O API in the chosen version first. If the signed INT8 buffer API is not practical or the integration blocks progress, use the standalone LiteRT `Interpreter` Java/Kotlin API (maintained for compatibility), which is simple for a tiny CPU-only dense model. A viable documented package is `com.google.ai.edge.litert:litert:2.3.0`; prefer a compatible stable version after checking release notes and Maven resolution. Do not mix multiple runtimes or require Play Services runtime download. Do not replace full INT8 with dynamic-range quantization and call it equivalent. For the deadline, a verified Interpreter-based implementation is preferable to a broken new API integration.

Create the Android project with a stable compatible AGP/Kotlin/Compose toolchain and Gradle wrapper, use the IDE's bundled JDK if compatible, verify `java -version`, `gradlew --version`, SDK and device ABI. Pin what actually builds; do not guess unsupported version combinations. Keep all dependencies local at runtime. If the phone is iOS, this Android APK will not install: user must use an Android device or explicitly choose a separate iOS implementation (not part of this plan).

## 4. Architecture and runtime contract

```mermaid
flowchart TD
    A[Kaggle weather and generation CSVs] --> B[Python clean join and split]
    B --> C[Train linear baseline and tiny MLP]
    C --> D[Convert FP32 and full INT8 LiteRT]
    D --> E[Bundle model and metadata inside APK]
    B --> F[Bundle held-out observed readings]
    F --> G[Phone: replay or virtual lab or manual input]
    E --> H[Phone: local CPU inference]
    G --> H
    H --> I[Expected DC power]
    G --> J[Observed or simulated actual DC power]
    I --> K[Residual and persistence detector]
    J --> K
    K --> L[Dashboard and explanation]
    H --> M[Benchmark and device evidence]
```

Training runs on the laptop once. Inference and fault rules run on the phone for every submitted observation. The installed APK is self-contained. No WebView calling localhost, no Python Flask API, no remote URL. The merged manifest should not include `android.permission.INTERNET`; inspect the built APK for that permission. No required storage permission, location permission, or camera permission. Keep the runtime private to the app. No telemetry.

Feature order is fixed: `[irradiation, ambient_temperature, module_temperature]`. Output is normalized expected power for one configured inverter, not a class label. The observed power must never be an input to the neural model. Actual power is used exclusively downstream for residual calculation.

## 5. Dataset and preprocessing

### Source and acquisition

Use https://www.kaggle.com/datasets/anikannal/solar-power-generation-data (two Indian solar plants, approximately 34 days, 15-minute observations). Use Plant 1 only for the initial release. The generation file is inverter-level (`SOURCE_KEY` identifies inverter); the weather file is plant-level (`SOURCE_KEY` there is a different sensor identity). Expected filenames:

- `Plant_1_Generation_Data.csv`
- `Plant_1_Weather_Sensor_Data.csv`

Download manually via Kaggle if authentication is necessary, place in `data/raw/`. Do not invent or scrape credentials. Check dataset license and redistribution terms before bundling raw rows or sharing an APK publicly. Record data source URL, file hashes, row counts and license in `reports/data_card.md`. If redistribution is unclear, keep raw CSVs and generated data assets local to the student build; share code and regeneration instructions instead. No fake Kaggle data.

### Clean/join algorithm

1. Assert required columns (`DATE_TIME`, `PLANT_ID`, `SOURCE_KEY`, `DC_POWER` for generation; weather keys and `IRRADIATION`, `AMBIENT_TEMPERATURE`, `MODULE_TEMPERATURE` for weather). Rename source fields to distinguish inverter vs sensor IDs.
2. Parse timestamps with explicit formats determined from the files (generation may be day-first, weather may be ISO). Reject ambiguous or unparsed values, verify year, date range, 15-minute alignment. Treat them as source-local timestamps; do not guess UTC conversion. Report duplicate and missing counts. Resolve exact duplicates, reject conflicting duplicates or document aggregation explicitly.
3. Join by `(PLANT_ID, DATE_TIME)`, not `SOURCE_KEY`; ensure weather has one row per plant/timestamp. Use validated many-to-one merge and report unmatched rows. Filter impossible negative generation or irradiation and non-finite values. Do not interpolate across split boundaries. Keep zero DC observations for evaluation.
4. Split chronologically by unique calendar dates before inverter selection, scaler fit, baseline fit or threshold selection: approximately first 70% train, next 15% validation, last 15% test. Store date bounds. Never random-split rows from the same timestamp across train/test.
5. Select one inverter with highest valid daylight coverage in **training only**, breaking ties deterministically by ID. Report chosen ID, coverage and raw unit evidence. Freeze for val/test/app. Alternative if training inverter is conspicuously faulty: establish a training-only documented peer consistency criterion, then choose; no test-driven selection. The resulting model is inverter-specific. Do not sum all inverters and call the result an individual panel measurement.
6. The training target is `DC_POWER` in the source's native power units. Verify metadata before applying W/kW labels or converting. If units remain unclear, use `dataset power units` or the normalized percentage of a training reference; never invent a watts conversion.
7. Define `P_scale = percentile_99(training selected inverter DC_POWER)` on valid daylight samples; must be positive. Target `y = DC_POWER / P_scale`. `P_scale` is a historical reference, not nameplate capacity. Record all normalization values with full precision. Permit target >1; don't silently cap observations at 100%.
8. Daylight for fitting: irradiation >0. For detection, use a minimum irradiance and minimum expected-power threshold chosen from train/validation (initial defaults 0.05 in dataset irradiation units and 0.10 × P_scale, subject to unit/range checks). Keep low-light samples for state evaluation.
9. Standardize three features using mean/std of training inputs only, replacing zero std with 1 and reporting constants. Record raw training min/max and realistic valid ranges. Reject out-of-domain manual inputs rather than extrapolate confidently. Do not silently clip and then show confident health status.
10. Use all valid daylight training observations as a *typical operation* baseline unless a transparent training-only outlier policy is justified; never claim known-clean data. Robust Huber regression loss helps limit extreme residuals. Report how the policy affects results. No derived features from actual/AC power, daily yield, future data or test statistics.

Outputs: `data/processed/train.csv`, `validation.csv`, `test.csv`, `reports/data_card.md`, `artifacts/preprocessing.json`. Preserve actual original timestamps and provenance.

## 6. ML design, training and comparison

### Baselines (fair comparison)

- B0: fixed DC-power threshold derived from validation/train, applied only during adequate light for a fair main comparison; also illustrate why a naive all-day fixed threshold fails during low light.
- B1: linear regression of normalized expected output on irradiation (optionally ambient/module temp in separate multiple-linear baseline). Fit only on train, clamp negative predictions to zero. Use same residual detector for ML vs linear to isolate expected-power model quality.
- M1: small neural network, architecture below. Choose thresholds on validation before final test; compare FP32/INT8 using the same MLP weights and fixed detector configuration.

### Tiny neural model

```python
model = tf.keras.Sequential([
    tf.keras.layers.Input(shape=(3,), dtype=tf.float32),
    tf.keras.layers.Dense(16, activation='relu'),
    tf.keras.layers.Dense(8, activation='relu'),
    tf.keras.layers.Dense(1, activation='linear'),
])
model.compile(optimizer=tf.keras.optimizers.Adam(learning_rate=1e-3),
              loss=tf.keras.losses.Huber(delta=0.05), metrics=['mae'])
```

Parameters = `(3*16+16) + (16*8+8) + (8*1+1) = 209`. FP32 parameter bytes = 836; INT8 weights plus INT32 biases, scales, metadata and operator tables mean the complete FlatBuffer will be larger than 209 bytes. Report measured actual file sizes, not a theoretical 4x file reduction. Only dense/fully-connected and ReLU (may be fused), minimal operation set. Avoid dropout/custom ops/Select TF ops. Seed Python/NumPy/TensorFlow (e.g. 42), use batch 32, up to 100 epochs, early stopping on validation loss (patience 12, restore best). Log real losses, chosen epoch, seed, dependency versions and selected ID. Train on standardized features, normalized output; use original unscaled units for reporting by multiplying by `P_scale`. Clamp negative predictions to zero consistently on all platforms.

### Full INT8 conversion

Use a representative set of standardized training features, deterministic selection stratified across irradiation bins, e.g. up to 256 rows. Do not calibrate on test data or synthetic fault scenarios. Export FP32 before quantization.

```python
float_converter = tf.lite.TFLiteConverter.from_keras_model(model)
float_bytes = float_converter.convert()
converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]
def representative_dataset():
    for row in representative_training_features:
        yield [np.asarray(row, dtype=np.float32).reshape(1, 3)]
converter.representative_dataset = representative_dataset
converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
converter.inference_input_type = tf.int8
converter.inference_output_type = tf.int8
int8_bytes = converter.convert()
```

Inspect input/output details and operators using an appropriate LiteRT/TFLite inspection tool. Assert signed INT8 I/O shape `[1,3]` and `[1,1]`; no float activation/weight execution fallback. INT32 biases and shape/index tensors are normal. If conversion fails, diagnose the actual ops/version, adjust model/export stack, and rerun. Do not silently use float model as final INT8.

Quantization formula `q = clamp(round(x / s) + z, -128, 127)`, where `s` = scale, `z` = zero point from tensor metadata. Dequantize `x = (q - z) * s`. Use a single rounding convention across Python and Kotlin, e.g. floor(value + 0.5), with float32 preprocessing; include ties in tests. The trained network is evaluated with signed bytes; Java/Kotlin bytes are signed. Validate finite values, tensor shape, scales >0, and no unhandled saturation. Mark out-of-domain inputs or quantization clipping as uncertain rather than producing a definitive alert; ordinary clipping behavior may be unavoidable at extremes, so report saturation frequency in evaluation. For raw feature validation apply the recorded raw range before quantization. FP32 model is available only for comparison, INT8 is default.

### Evaluation outputs

On held-out dates compute MAE, RMSE, R², and normalized MAE (`MAE/P_scale`) for B1, FP32 and INT8, with low-light/daylight results reported separately. Avoid MAPE near zero. Compute actual model file bytes, reduction %, FP32 vs INT8 prediction differences and held-out saturation rates. Plot true vs predicted time series, residual histogram, scatter plot and quantization comparison. Distinguish test regression accuracy from anomaly simulation detection metrics. Record all metrics in `reports/metrics.json` and a human-readable report.

Target (not guaranteed): INT8 file ≤16 KiB; relative or absolute test MAE change reported; aim for added normalized MAE ≤0.02 vs FP32; if missed, report and iterate using validation only. Don't tune on test. Compare against the linear baseline even if the latter wins. A microcontroller-compatible operator set is useful evidence but actual MCU memory and latency remain unmeasured.

## 7. Detector and alert contract

For a valid sample, `expected = max(0, predicted_normalized * P_scale)`. `actual = observed_dc_power`, nonnegative and finite. `loss_pct = 100 * max(0, expected - actual) / expected` only when adequate light and `expected >= min_expected`. For UI, performance ratio `100 * actual/expected` may exceed 100%; do not call it conversion efficiency. At night/low light or missing actual, show unavailable (not 0%). Example for explanation only: expected 80 units, actual 48 units, loss 40%. These numbers are not measured results.

State labels:

| State | Condition and display |
|---|---|
| INVALID / OUT_OF_RANGE | Missing/non-finite data, invalid actual, unknown model or unsupported input range; no diagnosis |
| LOW_LIGHT | Irradiation below threshold or expected below floor; insufficient sunlight to assess |
| NORMAL | Adequate light, valid readings, loss below alert threshold; no current underperformance evidence |
| WATCH | Loss exceeds threshold but persistence requirement is not yet met |
| INSPECT | Persistent underperformance; possible soiling, shade, electrical issue or model mismatch; inspect before cleaning |
| RECOVERING | An active alert has dropped below recovery threshold but not enough consecutive samples yet |

Initial proposed configuration: high threshold `0.25` (fraction), low recovery threshold `0.15`, alert after 3 valid consecutive high-loss samples, recover after 2 valid consecutive low-loss samples. Choose values from validation normal residuals and injected validation faults only, with frozen config. Use `loss_fraction >= high` for high condition, `loss_fraction <= low` for recovery. Before alert, any loss below high resets high counter and returns NORMAL. While alert active, a sample above low resets recovery counter and stays INSPECT; at/below low increments recovery count and returns RECOVERING until enough low samples then clears alert to NORMAL. Invalid, out-of-range, low light, source change, gap > 15 min for historical time, restart/seek/reset clears pending counters and active state; no old alert displayed as current. Log historical active episodes separately if desired. Test exact threshold equality. Only consecutive distinct observations count; repeated pressing Analyze on the same row must not satisfy persistence.

Historical data uses 15-minute observations; three readings span 30 minutes from first to third, not three seconds. Replay can accelerate display but preserve source-time and distinct samples. Virtual lab ticks are explicit simulated steps, labeled as such. Single manual reading can say NORMAL or WATCH only (or LOW_LIGHT/INVALID); never claim persistent INSPECT from one entry. Optional CSV mode can apply persistence if real timestamp sequence is available.

## 8. Mobile demo modes and user experience

### A. Historical replay (default)

Bundle a compact held-out chronological CSV sequence from the chosen inverter and weather readings, if dataset terms allow. Include useful high/low light examples, but default full contiguous test-day segment selected by a reproducible rule (e.g. first complete test date). A day chooser may be added. Rows: `timestamp,plant_id,inverter_id,irradiation,ambient_temperature,module_temperature,actual_dc_power,provenance`. No predicted power column. Provide Play/Pause, Step, Reset, speed 1x/2x/5x (define 1x as 1 replay observation per second, label as accelerated). Show historical timestamp, actual source, expected inference, graph and state. Compute each prediction on phone. Never show historical replay as live solar readings.

### B. Virtual Solar Lab (interactive wow factor)

Use a held-out observation or an independent irradiance-based baseline for simulated power; never use neural model's own prediction to generate all actual values and then claim its detection accuracy. The app should make the difference between weak sunlight and abnormal generation visually obvious.

- `Healthy` preset: unmodified held-out observed row/sequence, called `unmodified historical baseline`, not verified clean.
- `Cloudy` preset: pick real lower-light contiguous held-out samples (or explicit virtual irradiance with independent linear simulator) and let both expected and observed power fall. At very low light, app says LOW_LIGHT, not clean/dirty. No guaranteed NORMAL label for a selected historical sample.
- `Soiling scenario` preset: use adequate-light historical sequence, simulate 35% loss by multiplying original observed power by 0.65, keeping weather features unchanged. Label “Injected underperformance — soiling-like scenario (simulated).”
- `Partial shading scenario`: same mathematical mechanism with different user-chosen loss; do not claim it is distinguishable from dirt.
- `Clean / restore`: set injection factor back to 0 and resume original observed values; recovery depends on measured residual, not button label. `Reset` starts fresh and clears counters.
- A fault-severity slider 0–80% updates the injected observed power only; `Step` or autoplay generates distinct sequential rows so persistence is legitimate. Weather inputs and loss slider are separate controls. Do not force the state to match a scenario button. Charts and status are derived from detector output.
- Show a permanent `SIMULATED FAULT` label when injection is enabled and an explanation: “Weather is unchanged; observed power was reduced by the virtual fault.” On disable, label source accordingly. For fair evaluation use fault injection on independent held-out sequences with fixed seed, not handpicked demonstration success.

### C. Manual analysis

Three labeled input boxes for irradiation (dataset-native units), ambient °C, module °C; optional actual DC power (dataset-native power units). Display training ranges and monitored inverter ID. If actual is missing, return expected power only and “Actual power required for health assessment.” Reject invalid entries and show errors inline. Single valid sample can give a loss and immediate WATCH, not persistent inspection. Imported measurements must correspond to the model's units, same inverter and measurement conditions. No generic household panel prediction claims. Record source `MANUAL / USER PROVIDED`.

### D. Optional Light Lab — live phone sensor, virtual solar output

Implement only after core APK passes. This gives the evaluator a live physical interaction without external hardware. Android `SensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)` provides ambient lux where available. If absent, disable the sensor feature with an explanation; use manual brightness slider. Register on resume/start and unregister on stop; sample UI at ~1 Hz, smooth with EMA alpha 0.2; no extra dangerous permission. Ignore stale/non-finite sensor samples, clamp slider visually, avoid duplicate sequence IDs. Show real raw lux and normalized virtual light separately.

Provide a two-point “room dark / room bright” calibration; if the difference is too small, ask to retry or use slider. Map `v = clamp((lux-low)/(high-low),0,1)` to training-supported irradiation range (e.g. 5th–95th daylight percentiles). Pick a representative temperature pair from training within supported ranges, or choose nearest training weather tuple by target irradiation to avoid unrealistic combinations. Generate simulated actual from the independent linear baseline fitted in Python, clamped nonnegative, multiplied by `(1 - injected_loss)`. Feed mapped features into on-device INT8 network, display its own prediction and detector state. Distinguish “LIVE LUX SENSOR” and “VIRTUAL PV POWER” on every screen. Lux measures visible illumination, is not W/m² solar irradiance, and is not a calibrated substitute for PV output; never use lux-to-watts conversion. Use room light or cover the sensor gently; do not point phone at intense sunlight or heat the device. A live lux demo is an interactive simulator, not real solar monitoring. Do not count Light Lab results as field data or independent model test accuracy.

### UI layout (native Material 3, polished but simple)

Design a clean dark navy/solar amber palette with high contrast; accommodate light mode, font scaling and screen readers. No reliance on color alone. Single Activity with three/four bottom tabs: Overview, Lab, Model, optional History. Manual Analysis accessible in Lab or Overview. Clear offline/local inference indicator backed by actual architecture rather than fake connection status. Use Compose state and `ViewModel`; avoid recomposition triggering inference repeatedly.

Overview: SunCheck Edge logo/title, `HISTORICAL REPLAY` mode banner, monitored inverter, status text and icon, two expected/actual numeric cards, loss with clear units, weather context cards, line chart last 48 samples (bounded), playback controls and explanation. Display `—` for unavailable values. Chart legend, axes and timestamps. UI only formats numbers; inference and rules run in domain/data layer.

Lab: presets, separate observed loss slider, weather context, step/play/reset, result panel. Optional sensor card. Manual form shows dataset-unit help. Model: model hash/version, 209 parameters, real FP32/INT8 byte count, backend (CPU), real device model/OS, benchmark button, latency and accuracy report with distinct laptop/phone sections. Never insert impressive placeholder metrics; show `Not measured` until available. History: optional local session log and share CSV via SAF.

## 9. Android engineering details

Suggested interfaces (adapt to chosen API, keep names consistent):

```kotlin
data class WeatherFeatures(val irradiation: Float, val ambientC: Float, val moduleC: Float)
data class Observation(val id: String, val timestamp: String?, val weather: WeatherFeatures,
                       val actualPower: Float?, val source: DataSource)
interface PowerPredictor : AutoCloseable {
    fun predict(weather: WeatherFeatures): Prediction
}
// Prediction contains normalized and raw expected value, input validation status, latencyNs, model version.
// Detector takes Observation + Prediction and owns persistence state.
```

- `AssetModelLoader` loads actual `.tflite` assets as `ByteBuffer` (or file mapping; if `openFd` is used, make sure `.tflite` uncompressed). Read metadata and cross-check SHA-256, dimensions, dtype, tensor scales/zero points and model identifier. Fail visibly if assets missing or mismatch. Use no network initialization.
- `Preprocessor` validates raw finite values/ranges, standardizes in exact feature order, casts to float32 and applies signed quantization. `Int8PowerPredictor` wraps chosen LiteRT CPU engine with preallocated buffers. For standalone Interpreter use tensor introspection, `ByteBuffer.allocateDirect(3).order(ByteOrder.nativeOrder())` and output buffer of 1 byte (shapes confirmed), rewind before invocation, read signed output byte and dequantize. FP32 inputs/output need 12/4 bytes respectively. If using CompiledModel, consult actual version for signed-byte APIs; never call float buffers for INT8 tensors. Verify with golden vectors. Do not assume unsupported APIs exist.
- Default CPU single-thread benchmark for reproducibility; record runtime version, thread settings, delegates if enabled. No GPU/NPU requirement. Preallocate, reuse model/session, close resources on lifecycle cleanup. Use coroutine dispatcher/background executor with serialized inference; never run benchmark on UI thread. Ensure no overlapping interpreter calls and no closed model use.
- `UnderperformanceDetector` is pure Kotlin, independent of UI/runtime. `ReplayRepository` parses asset CSV, rejects malformed rows, preserves timestamp and order. `VirtualLab` injects faults without mutating original data. `SensorController` optional, lifecycle-aware. `DashboardViewModel` owns playback job and state flow; cancel on stop/reset; no accumulating background loops. Limit history to 48–96 entries; use chart simplification if needed.
- Build should fail on missing model assets for final APK. A development fallback is a separate `syntheticDev` label/build or explicit persistent synthetic provenance, never silently substituted. Use actual training outputs. `ModelInfoScreen` reads file bytes rather than hardcoded sizes and displays measured benchmark results.
- Unit test domain logic on JVM; instrument actual runtime on Android. Desktop interpreter/golden tests do not prove APK inference. Inspect merged manifest and APK; airplane-mode test must include cold start after force-stop and ideally fresh install while airplane mode is on (USB ADB can remain available). Unplug laptop for live demo.

## 10. Repository structure

```text
SunCheck-Edge/
  SunCheck_AI_Android_Implementation_Plan.md
  AGENTS.md
  README.md
  IMPLEMENTATION_STATUS.md
  .gitignore
  ml/
    requirements.txt
    requirements-lock.txt
    prepare_data.py
    train.py
    export_models.py
    evaluate.py
    generate_demo_assets.py
    generate_synthetic_dev.py  # optional, explicitly labeled
    common.py
    tests/
  data/raw/                   # gitignored raw Kaggle CSVs
  data/processed/             # reproducible, gitignored if needed
  artifacts/
    solar_fp32.tflite
    solar_int8.tflite
    model_meta.json
    golden_vectors.json
  reports/
    data_card.md
    metrics.json
    evaluation.md
    figures/
    android_benchmark.json    # measured phone export only
  android/
    gradlew, gradlew.bat, gradle/wrapper/
    settings.gradle.kts
    build.gradle.kts
    app/
      build.gradle.kts
      src/main/AndroidManifest.xml
      src/main/assets/
        solar_int8.tflite
        solar_fp32.tflite
        model_meta.json
        golden_vectors.json
        replay.csv
        metrics.json
      src/main/java/.../
        MainActivity.kt
        data/                 # assets, replay, simulation, local store
        domain/               # pure detector and models
        inference/            # LiteRT CPU, quantization
        ui/                   # screens and view models
        benchmark/
      src/test/               # JVM tests
      src/androidTest/        # actual device inference tests
  docs/
    DEMO_SCRIPT.md
    EVALUATOR_QA.md
    BUILD_AND_INSTALL_WINDOWS.md
    LIMITATIONS.md
  dist/SunCheck-Edge-debug.apk
```

Python scripts expose `--help` and root-relative `--data-dir`, `--out-dir` where needed; all paths portable. Use a single `generate_demo_assets.py` command to copy matching assets with hashes, provenance, replay rows, metrics and config into Android assets. No stale model/scaler mismatch. Store schema version, source plant/inverter, source hashes, splits, feature order, training raw ranges, normalization, target P_scale, unit label, model hashes, sizes, input/output dtype/shape/scale/zero point, detector config and independent simulation baseline coefficients in `model_meta.json`. Include enough precision for parity. Do not bundle credentials or raw training dataset unless permitted.

## 11. Build and install on Windows

Codex must implement the exact command interface below (or document the verified equivalent if it changes), not merely paste command suggestions. Use PowerShell in Antigravity.

```powershell
# Run from repository root; Python 3.11 installed
py -3.11 -m venv .venv
.\.venv\Scripts\python.exe -m pip install --upgrade pip
.\.venv\Scripts\python.exe -m pip install -r ml\requirements.txt
# Download the two Kaggle CSVs into data\raw manually if needed.
.\.venv\Scripts\python.exe ml\prepare_data.py --data-dir data\raw --out-dir data\processed
.\.venv\Scripts\python.exe ml\train.py
.\.venv\Scripts\python.exe ml\export_models.py
.\.venv\Scripts\python.exe ml\evaluate.py
.\.venv\Scripts\python.exe -m pytest ml\tests -q
.\.venv\Scripts\python.exe ml\generate_demo_assets.py
cd android
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
cd ..
New-Item -ItemType Directory -Force dist | Out-Null
Copy-Item android\app\build\outputs\apk\debug\app-debug.apk dist\SunCheck-Edge-debug.apk -Force
```

Use a compatible TensorFlow CPU wheel and NumPy/Python combo; on Windows, native CPU inference/training is sufficient. If Python install fails, inspect package errors, use a known supported version, record it; do not add CUDA/WSL unnecessarily. Use Android Studio setup wizard to install SDK platform, build-tools, platform-tools and compatible JDK, accept licenses. Use `local.properties` for SDK path, never commit user-specific paths. Set `JAVA_HOME` only to the verified JDK path if required. Gradle dependency setup requires internet once. If SDK not present, finish ML steps before asking user to install it.

On phone: Settings → About phone → tap Build number seven times (OEM path may differ); enable USB debugging in Developer options, connect a data-capable cable, approve RSA prompt. Use `adb` from SDK `platform-tools`; add it to PATH or invoke absolute path. Commands:

```powershell
adb devices
adb install -r dist\SunCheck-Edge-debug.apk
# actual instrumented tests while device connected
cd android
.\gradlew.bat :app:connectedDebugAndroidTest
cd ..
```

If `adb devices` is unauthorized, unlock phone and approve. If no device, check cable/USB mode/driver; emulator can validate UI but physical phone benchmarks are still pending. Alternatively send the APK to your phone, allow installation from the trusted file manager temporarily, install your own APK, then revoke that permission. If install signature mismatch occurs, explain that uninstalling deletes local data; do not uninstall without approval. Once installed, force-stop, enable airplane mode, reopen, run Replay and Lab, then unplug USB for live demonstration. No running server or laptop required.

## 12. Tests, benchmark and academic evaluation

### ML and domain test matrix

| Test | Expected |
|---|---|
| Generation/weather join | No accidental many-to-many; timestamp/source provenance maintained |
| Split | Disjoint dates; preprocessing fit only on train |
| Regression model | 209 parameters; finite predictions; reports actual MAE/RMSE/R² |
| INT8 conversion | Signed input/output, expected tensor shapes; no float op fallback |
| Golden vectors | Python vs Android identical signed output bytes or within 1 output quantization step (investigate deviations); same raw scaling/state |
| Input validation | NaN/Inf, invalid ranges, missing power do not produce false alerts |
| Low light | No divide-by-zero; LOW_LIGHT; no persistent inspection |
| Persistence | High, high, high => WATCH/WATCH/INSPECT; repeated identical ID ignored |
| Recovery | Two consecutive low losses clear active alert; gaps/seek reset |
| Simulation | Source actual untouched, injected actual equals original × factor, source label correct |
| UI & lifecycle | Pause/reset/navigation/background safe; no duplicate playback jobs |
| Offline | Fresh start with no network; model and replay function; no network permission in APK |
| APK | Gradle debug build, install, launch, real Android model inference |

Golden vectors: select representative train/validation/test points and edge/rounding examples; export raw inputs, standardized values, input int8 bytes, expected output int8 byte, dequantized normalized and raw outputs. Do not bundle final test predictions in replay; golden vectors are isolated testing fixtures only. Android compares actual runtime predictions to those fixtures. For boundary detector tests use synthetic normalized cases independently of model. Use tolerance based on output scale rather than arbitrary raw units; ensure small numeric differences near detector threshold are documented.

### Fault experiment design

Use held-out adequately illuminated contiguous windows, label injection status not verified disease. Construct matched original and injected copies with severity 10%, 20%, 35%, 50% and durations 1, 3, 6 or more consecutive samples, deterministic non-overlapping windows where feasible. Include unmodified low-light windows and legitimate normal fluctuations. Never use injected test results to select threshold. Freeze validation tuning. Report event-level recall, false alerts per replay day on unmodified samples (proxy, not verified false positives), detection delay in sample count and source minutes, plus precision/recall/F1 against **injection labels** with an explicit warning that unmodified data may already contain anomalies. Evaluate adequately illuminated samples separately; report skipped rows. Short/weak faults may be missed intentionally. Compare fixed threshold, linear residual and MLP residual. No claim that injection labels identify dirt versus shading.

### On-phone benchmark protocol

On model screen run both FP32 and INT8 models on same valid feature vectors with same CPU/thread policy. Initialize models once, measure cold load separately, then 20 warm-ups and 200 timed invocations per model; alternate order or repeat runs (at least 3 if time allows). Use `SystemClock.elapsedRealtimeNanos()` around actual inference call only for model latency; measure preprocess + inference + postprocess separately for end-to-end latency. Avoid UI updates during benchmark. Record median, p95, min/max, device model, Android version, runtime version, threads/delegates, sample count, date, model file bytes and APK bytes. Display real values after execution. Do not benchmark a constant/mock path. Keep outputs consumed; use same input batch. Target p95 <20 ms on phone, not a guarantee. Report if INT8 is slower (small workloads and runtime overhead can dominate).

For memory: use Android `Debug.MemoryInfo`/PSS or `adb shell dumpsys meminfo <package>` before loading and after steady inference; JVM heap values are not native model memory. Record whole-process PSS and approximate delta in separate comparable runs; do not claim exact model-only RAM or MCU RAM from Android measurement. If unstable or unavailable, show measured whole-process memory only and explain. Model input/output sizes and parameter storage are theoretical components separately. Energy/battery measurement is optional and out of deadline scope; don't invent power consumption or savings. Export benchmark JSON using SAF or debug test output, and store actual report after device run. If no physical device, label emulator evidence and physical metrics pending.

## 13. Deadline-first milestones / definition of done

| Priority | Work | Exit gate |
|---|---|---|
| 0 | Toolchain check and dataset acquisition | Real files or explicit blocker; Gradle/SDK detected |
| 1 | Preprocess/train/export/evaluate | Real reproducible metrics, two models, golden vectors |
| 2 | Minimal Android vertical slice | INT8 model loads, one prediction matches golden output; APK builds |
| 3 | Replay, detector, Lab and manual mode | Dynamic local inference and state transitions; labels accurate |
| 4 | Device install, offline test, benchmark | Actual phone evidence or clearly documented blocker |
| 5 | Polish, documentation, export APK | Demo-ready build and evaluator notes |
| Stretch | Light Lab, CSV import/history, optional MCU host test | Only if core complete |

If time is extremely short, ship a functional single-screen app containing Replay, Lab controls and model benchmark; omit navigation polish, history, sensors, and optional import first. Do not replace the actual model with dummy output to finish. If Kaggle download blocked, use synthetic development data only for integration; list real-data training as pending and instruct user exactly where to place files. If device unavailable, produce APK and emulator evidence where possible and leave physical tests pending. A host-model demo or browser simulator does not meet the phone deployment exit gate.

Completion checklist: training/evaluation reproducible; FP32 + INT8 inspected; APK loads correct INT8 asset; runtime golden tests pass; airplane-mode demo; chart updates from actual computed results; simulated and historical sources labeled; benchmark measured or explicitly pending; README + actual logs; APK file path verified. Stop only after reporting what succeeded/failed and remaining human steps. Do not claim the instructor has accepted the project unless user confirms.

## 14. Evaluator demonstration (2–3 minutes)

1. Turn on airplane mode before opening SunCheck Edge. Show offline, no laptop dependency. “The model was trained on historical solar weather and generation data. It is bundled inside the APK, so predictions happen on this phone.”
2. Play actual held-out historical replay. Show expected and recorded actual generation. “The model predicts what this inverter typically produces under the current weather conditions.”
3. Open Lab and choose cloudy/low-light example. Show that low output does not automatically indicate dirt. At inadequate sunlight the app reports LOW_LIGHT.
4. Apply 35–50% simulated loss during adequate irradiation, step through three distinct samples, show WATCH then INSPECT if threshold criteria met. “I am simulating a loss of output, not actually measuring a dusty panel. Weather remains the same, so the discrepancy suggests an inspection.”
5. Restore original values, demonstrate recovery if residuals meet recovery criteria. If an example fails to recover, explain why instead of changing rules live. Show explanation and graph.
6. If Light Lab built, cover/uncover phone sensor, show real lux changing and virtual irradiation/power reacting; explicitly say solar power is simulated. Otherwise skip.
7. Open Model screen. Show 209 parameters, full INT8 model's actual size, FP32 comparison and measured median/p95 latency. Run benchmark if time. “This is a small on-device ML model; I used quantization and measured actual inference performance. Phone hardware is our edge deployment target.”

For a final-year evaluation, bring architecture diagram, data split evidence, baseline comparison, quantization table, fault simulation results and phone screenshots. Explain limitations and future MCU deployment. Do not say 100% accuracy, real dirt classification, actual energy savings, or that a smartphone is a microcontroller.

### Suggested abstract

SunCheck Edge is an offline mobile application that applies TinyML model-optimization techniques to solar generation monitoring. A compact neural network learns the relationship between solar irradiation, ambient temperature, module temperature and inverter DC power using public historical data. The model is fully INT8-quantized and deployed directly on an Android phone. The application compares predicted and observed generation, suppresses alerts during inadequate sunlight, and flags persistent underperformance for inspection. Historical replay and controlled virtual fault scenarios demonstrate the approach without additional hardware. The project evaluates prediction error, model storage, inference latency and simulated anomaly detection, supporting resource-efficient renewable-energy monitoring under SDG 7.

### Likely questions

- Why not just use a fixed power threshold? Solar generation depends strongly on weather; compare against weather-conditioned expected output and show baseline results.
- Where is the ML? The three-feature neural regression model is trained on real historical data, converted to INT8 and invoked inside the Android CPU runtime for every reading. The alert is deterministic postprocessing, not a separate learned classifier.
- Is it TinyML? We use a very small model and full integer quantization with offline inference. The phone is a more capable edge device, not an MCU; the course must permit this deployment target. MCU compatibility is a future step, not demonstrated hardware validation.
- Is it actually detecting dirt? No unique diagnosis. It detects deviations from typical output at adequate light; fault injections simulate loss, and the dataset does not establish actual soiling labels. Inspection is recommended.
- Is it real-time? Inference runs locally in response to each input. Replay is accelerated historical data; Light Lab reads live lux but virtual generation. No live electrical measurement is claimed.
- Why INT8 if a phone supports float? It demonstrates model compression and portability toward smaller edge platforms. Measured comparison establishes the actual trade-off rather than assuming speed or battery benefits.

## 15. References (verified public documentation, 4 December 2026)

- Original project: uploaded TinyThink Sprint spreadsheet, project 4, SunCheck, SDG 7; earlier hardware blueprint superseded.
- Kaggle Solar Power Generation Data: https://www.kaggle.com/datasets/anikannal/solar-power-generation-data
- LiteRT Android runtime and supported APIs: https://developers.google.com/edge/litert/android
- Kotlin CompiledModel: https://developers.google.com/edge/litert/next/android_kotlin
- Full integer quantization: https://developers.google.com/edge/litert/conversion/tensorflow/quantization/post_training_quantization
- INT8 quantization specification: https://developers.google.com/edge/litert/quantization/quantization_spec
- LiteRT for Microcontrollers (scope and constraints): https://developers.google.com/edge/litert/microcontrollers/overview
- Android environment sensors: https://developer.android.com/develop/sensors-and-location/sensors/sensors_environment
- Android debugging bridge: https://developer.android.com/tools/adb
- OpenAI Codex model-selection guidance: https://developers.openai.com/api/docs/guides/model-selection

**Decision record:** Native Android is chosen to make offline inference and APK delivery independently verifiable. Historical replay replaces physical PV telemetry, and optional phone lux supplies a live interaction without falsely equating it to solar electrical measurement. The offline APK has been verified on an emulator. Physical-phone results, MCU deployment and field validation require separate evidence.
