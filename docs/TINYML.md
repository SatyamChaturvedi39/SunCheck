# Building and demonstrating SunCheck 5.1

## Android

The full [notebook](../SunCheck_TinyML.ipynb) includes [quantization-aware fine-tuning](../ml/compare.py) and saves comparison.json plus solar_qat.tflite alongside the original exports. Run the entire notebook from the repository root. If you rebuild individual steps, run ml/compare.py after ml/generate_demo_assets.py to refresh the comparison hashes and keep the light assets. [Evaluation and rehearsal](DEMO_SCRIPT.md) explains why the active inspection and early warning have different scores.

Install the debug APK over the previous SunCheck installation using the same debug signing key. On Windows with USB debugging enabled and the phone authorized, run these commands from the project root.

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices -l
& $adb install -r .\dist\SunCheck-Edge-debug.apk
& $adb shell am start -n com.suncheck.edge/.MainActivity
```

You can also copy the APK to Downloads on an Android 7.0 or newer phone and open it in Files. The app works in airplane mode. The previous reading history remains available under Lab → Replay → Reading history.

1. Open **Report → Explore sample day → Historical recording**. The curve comes from a held-out day and every expected value is computed on the device. Select a time on the chart or use Previous/Next reading.
2. Open **Explore sample day → Simulated shading**. Six successive recorded outputs have been reduced by 50% with the original weather held fixed. Tap the shaded interval or the inspection period, review its evidence, enter a note and save. Use **Save PDF** for a readable summary or **Export CSV** for the source readings and model outputs.
3. Choose **Import recording** for local data. The minimum columns are `timestamp,plant_id,inverter_id,actual_dc_power`. Add `irradiation,ambient_temperature,module_temperature` for inference. The accepted primary profile is Plant 4135001, inverter bvBOhCH3iADSZry, with the source dataset units. Use ordered ISO local timestamps on quarter-hour boundaries. Use one plant and inverter per file. See the full [CSV format](CSV_FORMAT.md). Unknown inverters support recorded output and coverage review.
4. Open **Light meter** and choose **Phone sensor** or **Recorded day**. The recorded example is real SRRL illuminance sampled every half hour on 7 October 2024 and replayed rapidly. The same classifier processes either input. The light indicator measures local brightness. A bright lamp can activate it.
5. Open **Lab → Model → Speed → Run device benchmark** to measure FP32, PTQ and QAT on your device. Use **Fault lab** for the interactive three-trace simulation.

## Training and export

For an interactive Jupyter session, install the kernel in the project environment and register it once. Then open the notebook in Jupyter and select **SunCheck (pinned)**.

```powershell
.\.venv\Scripts\python.exe -m pip install -c ml\requirements-lock.txt ipykernel==7.1.0
.\.venv\Scripts\python.exe -m ipykernel install --user --name suncheck --display-name "SunCheck (pinned)"
```

Use the pinned Python 3.12 environment and start Jupyter in the repository root. Select that environment's kernel for `SunCheck_TinyML.ipynb` and choose **Restart Kernel and Run All Cells**. The notebook contains plain Python, so the headless runner below executes the same cells with the same interpreter. The first acquisition requires internet for the public datasets. Subsequent runs verify cached files. Android needs no network.

```powershell
.\.venv\Scripts\python.exe ml\run_notebook.py
powershell -ExecutionPolicy Bypass -File .\build.ps1 -SkipTraining
```

For training and APK assembly in one command, run `.\build.ps1` without the switch. The notebook verifies source hashes, independently fits two inverter profiles and publishes only the primary inverter model to Android. The light classifier learns log-odds from log-transformed lux. Its input and output tensors are signed INT8. The training labels come from an independent irradiance channel. Thresholds of ≤2 and ≥25 W/m² select dark and bright examples. Review the unclassified twilight and fixed lux baseline in [light evaluation](../reports/light_evaluation.json). [SRRL instrument definitions](https://midcdmz.nlr.gov/srrl_bms/instruments.html)

## ESP32-S3

Run the notebook to generate the panel sketch, the INT8 light model header, light-state rules and panel-monitor header in `SunCheckLight/`. Keep all four files together. See the [wiring and recording guide](PANEL_BENCH.md).

The build target is ESP32-S3-DevKitC-1 v1.1, Espressif Arduino core **2.0.17**, Chirale_TensorFLowLite **2.0.0**, Arduino CLI **1.6.0**. From the project root with the CLI on PATH:

```powershell
arduino-cli compile --fqbn esp32:esp32:esp32s3 --build-path .cache/arduino-v4 --output-dir dist/esp32 SunCheckLight
```

The bench firmware samples once a second and publishes measurements over Bluetooth LE. Use the board revision and RGB pin specified in the wiring guide. Physical board measurements require a bench trial.

The host parity test takes the installed Arduino library directory as its argument. From a Linux shell with GCC and Python, run `python3 ml/host/verify.py /path/to/Chirale_TensorFLowLite`. It builds a desktop Micro interpreter from that runtime revision and runs the notebook's fixtures with the generated header and transition logic. Host arena use, target global storage and physical-device memory are distinct measurements.
