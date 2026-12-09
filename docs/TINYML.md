# Building and demonstrating SunCheck v4

## Android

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
5. Open **Lab → Model → Run device benchmark** to measure the solar INT8 and FP32 models on your device. Use **Fault lab** for the interactive three-trace simulation.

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

Run the notebook to generate `SunCheckLight/SunCheckLight.ino`, `suncheck_light_model.h` and `light_state.h`. Keep the three files together. The notebook extracts the model byte array and checks it against the Android model before publication.

The build target is ESP32-S3-DevKitC-1 v1.1, Espressif Arduino core **2.0.17**, Chirale_TensorFLowLite **2.0.0**, Arduino CLI **1.6.0**. From the project root with the CLI on PATH:

```powershell
arduino-cli compile --fqbn esp32:esp32:esp32s3 --build-path .cache/arduino-v4 --output-dir dist/esp32 SunCheckLight
```

For a future board trial, use a 3.3 V compatible BH1750 breakout configured for address 0x23. Connect 3V3, ground, SDA to GPIO8 and SCL to GPIO9. The v1.1 onboard RGB LED uses GPIO38. Change `SUNCHECK_RGB_PIN` to 48 for the original revision. Open the generated sketch in Arduino IDE, choose ESP32S3 Dev Module and your board's serial port, and upload. The sketch samples twice per second. Two consecutive confident bright or dark decisions switch the LED. A failed sensor transaction immediately turns it off. Board latency, sensor installation and physical LED behavior need a board trial. [Espressif board revision guide](https://docs.espressif.com/projects/esp-idf/en/v5.3/esp32s3/hw-reference/esp32s3/user-guide-devkitc-1.html)

The host parity test takes the installed Arduino library directory as its argument. From a Linux shell with GCC and Python, run `python3 ml/host/verify.py /path/to/Chirale_TensorFLowLite`. It builds a desktop Micro interpreter from that runtime revision and runs the notebook's fixtures with the generated header and transition logic. Host arena use, target global storage and physical-device memory are distinct measurements.
