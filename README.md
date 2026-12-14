# SunCheck Edge

An offline Android app for checking when a solar inverter’s output falls below the model estimate. In SunCheck 5.3, choose **Home → Open June 14 report** to see a recorded midday drop. Tap the chart to inspect any time, then open the flagged interval to review readings, add a note or export a PDF or CSV.

- **Home → ESP32 voltage demo** runs the same voltage forecast as the [classic ESP32](SunCheckVoltage/SunCheckVoltage.ino). The phone supplies example readings. The board uses INA219 bus voltage, or simulated readings when explicitly selected with D. See [voltage training](ml/voltage.py) and [synthetic test results](reports/voltage.json). The open-circuit reading cannot establish power or fault cause.
- **Light** classifies phone brightness with a separate signed INT8 model. **Try a virtual panel** maps brightness to example weather and simulates output.
- **Simulate → Guided test** halves three recorded outputs and restores two. The app runs its regular model and alert rules. **Custom test** lets you change the reduction.
- **Models** compares speed, accuracy and confusion matrices. See [test results](reports/comparison.json).
- **Home** also offers replay, single-reading estimates, CSV import, history and the optional [Bluetooth panel monitor](docs/PANEL_BENCH.md). This monitor requires the ESP32-S3 setup. The classic ESP32 voltage demonstration uses USB serial separately.

- [Installation and rebuild instructions](docs/BUILD_AND_INSTALL_WINDOWS.md)
- [Notebook, light model and ESP32 guide](docs/TINYML.md)
- [Verified release results](IMPLEMENTATION_STATUS.md)

## Original inverter experiment


SunCheck Edge predicts typical DC power for one inverter using three weather readings and a 209-parameter neural network. The Android app runs a fully signed INT8 model on its own CPU. It replays held-out Kaggle measurements, simulates a reduction in observed power, analyzes manual entries, and benchmarks the INT8 and FP32 models. Features, models, and results stay on the device during use.

## Install or build

- Install the [debug APK](dist/SunCheck-Edge-debug.apk) on Android 7.0 or later. See the [Windows install guide](docs/BUILD_AND_INSTALL_WINDOWS.md) for USB and file-manager installation.
- From PowerShell, run `powershell -ExecutionPolicy Bypass -File .\build.ps1` to fetch the original CSVs, run the locked Python pipeline and tests, and build the APK. Run with `-Connected` to include Android instrumentation. Internet access is used for build dependencies and initial dataset acquisition.
- Use the [demo script](docs/DEMO_SCRIPT.md) for the offline demonstration. See the [implementation status](IMPLEMENTATION_STATUS.md) for measured results and the [evaluation](reports/evaluation.md) for the model and fault experiments.

## How it works

1. Join Plant 1 generation and weather by plant and timestamp. Choose one inverter by coverage on training dates. Standardize irradiation, ambient temperature, and module temperature using training data.
2. Fit a linear baseline and a dense 3→16→8→1 network. Export two LiteRT models from the same neural weights. Calibrate INT8 on training weather. Keep validation and final test dates separate.
3. Run INT8 on the phone for each submitted observation. Compare expected and observed power only at adequate light. Distinct consecutive readings move an alert through Watch, Inspect, and Recovering.
4. In Simulate, reduce each recorded observation without changing its weather. Compare the original, simulated, and predicted power on the same trace. On the Models screen, measure all three inference runtimes and export the results.

## More local tools

- **Light → Try a virtual panel** maps room light to virtual weather after two-point calibration. Use the brightness slider on devices without an ambient-light sensor. The displayed PV power is simulated.
- **Home → Import CSV** runs the same model on timestamped readings for the configured inverter. **Reading history** saves the latest 96 results privately and can export them to CSV. See the [CSV format](docs/CSV_FORMAT.md).

The source lists the data as copyrighted by the original authors. Raw and processed rows, generated app assets, and the replay-bearing APK stay in the local workspace. The repository includes code and [the data card](reports/data_card.md) to reproduce them. See [limitations](docs/LIMITATIONS.md) and [evaluator questions](docs/EVALUATOR_QA.md) for the limits of the evidence.
