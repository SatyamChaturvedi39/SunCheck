# SunCheck Edge

An offline Android solar inspection report and a portable light detector. Open **Report → Explore sample day** for real inverter data or the labeled shading example. Tap a highlighted period to inspect readings, save notes and export a PDF or CSV. **Light meter** runs the same signed INT8 model as the generated ESP32-S3 sketch. **Lab** includes replay, manual analysis, fault injection and a timed benchmark.

## ESP32 mini panel bench

SunCheck 5.1 adds **Lab → Model → Speed, Accuracy and Matrix**. See [the rehearsal guide](docs/DEMO_SCRIPT.md) for the 20-minute evaluation and [results](reports/comparison.json) for the reproducible FP32, PTQ and QAT comparison.

SunCheck 5 adds the **Bench** tab for offline measurements from the mini panel, BH1750 and INA219. Use the [wiring and first-run guide](docs/PANEL_BENCH.md) for the generated sketch, RGB indicator, reference capture, Android connection and session export.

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
4. In the Lab, reduce each recorded observation without changing its weather. Compare the original, simulated, and predicted power on the same trace. On the Model screen, measure both inference runtimes and export the results.

## More local tools

- **Lab → Open Light Lab** maps room light to virtual weather after two-point calibration. Use the brightness slider on devices without an ambient-light sensor. The displayed PV power is simulated.
- **Replay → Import CSV** runs the same model on timestamped readings for the configured inverter. **Reading history** saves the latest 96 results privately and can export them to CSV. See the [CSV format](docs/CSV_FORMAT.md).

The source lists the data as copyrighted by the original authors. Raw and processed rows, generated app assets, and the replay-bearing APK stay in the local workspace. The repository includes code and [the data card](reports/data_card.md) to reproduce them. See [limitations](docs/LIMITATIONS.md) and [evaluator questions](docs/EVALUATOR_QA.md) for the limits of the evidence.
