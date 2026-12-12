# Lux-to-power training and the one-day bench trial

## Which data can we use today?

Lobato-Nostroza and colleagues published measured panel-plane illuminance and simultaneous electrical output with their 2023 *Metrology* study in Morelia, Mexico. The authors describe five-minute acquisition over approximately 15 days. Their OPT3001 light sensor used a calibrated optical arrangement. We used the raw `med.csv`. The repository also offers a night-filtered file and a subset used for plotting. The full source CSV is downloaded by the notebook and verified by SHA-256. [Authors’ dataset and schema](https://github.com/gmarxcc/On-Site-Environmental-Electrical-Measurements-PV) · [Instrumentation and study](https://doi.org/10.3390/metrology3040021)

| Raw audit | Finding |
|---|---|
| Records | 4,065 rows, 9 columns, zero missing cells or repeated day/hour/minute keys |
| Columns | luxes (lx), temp (°C), hum (% RH), curr (A), volt (V), power (W), dd, hh, mm |
| Time | Day-of-month values 14–29, including partial days. The file omits month, year and timezone. We sorted the recorded day/hour/minute keys and held out entire day IDs. |
| Measured range | 0–83,865.60 lx, 0–15.68 V, 0–0.77 A, 0–11.61 W. These are separate column extrema. |
| Splits | Day IDs 14–23 train (2,696 rows), 24–26 validation (864), 27–29 test (505). No interpolation. Nine test readings exceeded the training maximum of 44,933.12 lx. |
| Labels and scale | Published power is calculated from electrical readings. No coverage labels are present. Model target is that installation's typical output in mW. There is no demonstrated match to our 6 V, 80 mA mini panel and 100 Ω load. |
| Reuse | The notebook fetches the original authors’ file. We did not verify a separate dataset redistribution licence. Credit the authors and check terms before republishing raw rows. |

Another public experiment uses the **same BH1750 and INA219** as SunCheck. It reports lux, volts, mA, mW and cell voltage every five minutes. Its 6 V **100 mA** panel feeds a TP4056 battery charger. Changing battery charge state also changes the electrical operating point. Its published channel schema has no experimental cover label. This is a hardware comparator; we trained on the fixed, auditable academic CSV above. [Measurement firmware](https://github.com/W4KRL/SolarPowerMonitor) · [Channel 190041](https://thingspeak.mathworks.com/channels/190041)

## Run the notebook

1. Download [SunCheck_Lux_to_Power.ipynb](../SunCheck_Lux_to_Power.ipynb). In Google Colab choose **File → Upload notebook**, then select it. A CPU runtime is sufficient.
2. Leave `MODE = "public"` and run all cells. The only required dataset download is the original CSV. The output archive contains both TFLite variants, a C header and a JSON profile. Keep the scale factors, supported lux range and weights together.
3. To train for your physical bench, run the same notebook in a fresh session with `MODE = "bench"` and upload the CSVs described below. It additionally exports held-out trial predictions and residuals. The app’s existing alert uses the calibrated firmware reference. Treat the new model archive as a candidate for a future firmware build.

## Collect your own data in one day

You can complete the public training before the components arrive. Reserve about three hours of bench time for the pilot, ideally in three separated blocks across the day. A fixed lamp and a movable screen work if daylight is unreliable, provided the panel generates measurable power. Record the light source. A lamp-only experiment supports conclusions about that setup.

1. **Setup, 30–45 minutes.** Follow the [wiring guide](PANEL_BENCH.md). Keep the 100 Ω resistor, sensor position and panel orientation fixed. Confirm covering only the panel reduces mW while lux stays roughly steady. Check the resistor sanity relation against two steady readings. Keep the phone on Bench in the foreground and disable automatic screen lock for recording if needed.
2. **Training block, 30–45 minutes.** Select **Uncovered → Start recording**. Keep the panel entirely unobstructed. Give the whole assembly at least five repeatable illumination levels, e.g. move the lamp relative to both devices. Hold each for 60–90 seconds, then repeat in a different order. Include dim, medium and bright usable light. Avoid sensor saturation. Stop, export and rename the file `train__morning.csv`. Additional training runs can have other names starting with `train__`. Aim for repeated conditions, not thousands of identical rows.
3. **Validation block, 20–30 minutes, later.** Repeat several uncovered light levels in a new recording, including intermediate levels inside your training range. Export as `val__midday.csv`. You may add separate labelled shade/control validation runs if you want to choose alert settings. The notebook selects network width only on uncovered validation readings. Freeze choices before the final block.
4. **Blind test block, 30–45 minutes, last.** In a new session at familiar light levels, record uncovered → panel-only shade → uncovered → both dimmed → uncovered. Repeat at least three times with different shading amounts. Hold each state about 20–30 seconds. Change the app label at the action and note transition times separately. Keep the BH1750 exposed during panel-only shade. For the both-dimmed control, reduce light on both equally (for example, move the lamp farther away). Record which panel areas you covered and keep steady uncovered readings in the test file. Export as `test__afternoon.csv`. The physical intervention and your notes supply ground truth. The app’s automatic alert is a result, never a training label.
5. **Quality check and train, 20–30 minutes.** Export every session before leaving the bench. Confirm every split contains several distinct usable lux levels and at least eight valid uncovered readings. Check both lx and mW change, gaps and unavailable values, and the label order. Upload the original exports with the split prefixes. Bench timestamps should be sequential across blocks, with no duplicated exports. The notebook uses only lux as input and uncovered mW as the learning target. It reports coverage and leaves unsupported lux out of scoring.
6. **Score the experiment.** For held-out uncovered readings compare the linear, FP32 and INT8 power errors. On labelled trials review `test_trials.csv`: measured mW, expected mW and their difference. Count sustained dips during panel-only shading and unexpected alerts during stable uncovered runs. For both-dimmed runs record whether power tracked the lower light, comparison was suspended, or a nuisance alert occurred. Use each deliberate cover as one trial and record delay from cover to indication. First-day results measure same-day repeatability. Future days are required to claim broader performance.

If the light sensor saturates or records almost one value throughout a block, recollect that block while the kit is available. If time runs short, prioritize one clean file per split with several illumination levels and at least three labelled test cycles. Keep the public and home measurements in separate profiles.
