# Plant 1 data card

[Kaggle Solar Power Generation Data](https://www.kaggle.com/datasets/anikannal/solar-power-generation-data), dataset version 1. Kaggle lists the license as **Data files © Original Authors**. The raw files, replay rows, and replay-bearing APK are kept local.

- Plant_1_Generation_Data.csv: 68,778 source rows, 68,778 valid rows, 0 duplicate rows, 0 missing/nonfinite, 0 negative. SHA-256 `882f75f1c295946633617646cc92343ddb6fb821a2546c82f7e5cc737a13624e`.
- Plant_1_Weather_Sensor_Data.csv: 3,182 source rows, 3,182 valid rows, 0 duplicate rows, 0 missing/nonfinite, 0 negative. SHA-256 `91325041328745c288cb809aebd8b1b59cde54284500902ead1fb393499d6806`.

Joined by plant and source-local timestamp, with no timezone conversion. 4 generation rows and 25 weather timestamps had no valid match. Generation timestamps use day-month-year and weather uses ISO. Original timestamp fields remain in the processed files.

- train: 2020-05-15 to 2020-06-06, 23 calendar dates, 2101 rows.
- validation: 2020-06-07 to 2020-06-11, 5 calendar dates, 480 rows.
- test: 2020-06-12 to 2020-06-17, 6 calendar dates, 574 rows.

Selected `bvBOhCH3iADSZry` by greatest valid daylight coverage (1174 rows), ties broken by inverter ID. The model represents typical operation for this inverter. No observations have verified fault or clean-panel labels.

Kaggle's generation column description lists kW. The pipeline preserves the recorded `DC_POWER` values and labels them dataset power units because their physical scale has not been independently reconciled. Irradiation stays in dataset irradiation units. The training daylight 99th-percentile power reference is 12351.47321. Daylight training means and standard deviations are recorded in preprocessing metadata. Manual input bounds use all training rows, including low light.
