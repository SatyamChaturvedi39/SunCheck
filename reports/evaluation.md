# SunCheck Edge evaluation

Plant 1 inverter `bvBOhCH3iADSZry`. Seed 42, best training epoch 40. Test dates 2020-06-12 to 2020-06-17. The fixed detector uses a validation-selected threshold of 70% of the training reference. Shared alert and recovery loss thresholds are 20% and 10%, selected on validation and frozen before test evaluation.

| Model | MAE | RMSE | R² |
| --- | ---: | ---: | ---: |
| LINEAR | 469.911 | 1338.666 | 0.8418 |
| FP32 | 380.310 | 1289.266 | 0.8533 |
| INT8 | 347.685 | 1267.726 | 0.8582 |

Errors are in dataset power units. FP32 is 2,664 bytes and INT8 is 2,456 bytes (7.8% smaller). Validation selected `per_tensor` Dense weight quantization. INT8 input saturation was 0.17%. See the JSON for low-light, adequate-light and supported-domain regression breakdowns.

| Test day | Linear MAE | FP32 MAE | INT8 MAE |
| --- | ---: | ---: | ---: |
| 2020-06-12 | 283.739 | 180.913 | 153.106 |
| 2020-06-13 | 346.101 | 261.446 | 232.701 |
| 2020-06-14 | 1368.808 | 1258.481 | 1221.874 |
| 2020-06-15 | 270.215 | 215.985 | 175.195 |
| 2020-06-16 | 257.497 | 165.254 | 136.438 |
| 2020-06-17 | 289.343 | 195.940 | 162.946 |

## Paired fault experiment

33 held-out six-reading windows selected reproducibly without overlapping injection intervals, reused across severities and durations. Each simulated window is paired with its original. Each variant has three original context readings. Per-row precision/recall/F1 count active alerts against injection labels. Unmodified readings may contain underperformance, so the original alert rate is a proxy. A naive all-day threshold would flag 305 low-light readings before persistence.

| Detector | Original alert onsets/day | Injection label F1 | Eligible original rows |
| --- | ---: | ---: | ---: |
| FIXED | 1.667 | 0.638 | 268 |
| LINEAR | 0.167 | 0.437 | 253 |
| FP32 | 0.167 | 0.437 | 249 |
| INT8 | 0.167 | 0.437 | 248 |

| INT8 loss | Samples | Eligible windows | New alerts | Injection-only onsets | Original onsets | Median source delay (min) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 10% | 1 | 28 | 0 | 0 | 0 | None |
| 10% | 3 | 28 | 0 | 0 | 0 | None |
| 10% | 6 | 27 | 1 | 0 | 1 | 45.0 |
| 20% | 1 | 28 | 0 | 0 | 0 | None |
| 20% | 3 | 28 | 4 | 4 | 0 | 30.0 |
| 20% | 6 | 27 | 4 | 3 | 1 | 30.0 |
| 35% | 1 | 28 | 0 | 0 | 0 | None |
| 35% | 3 | 28 | 26 | 26 | 0 | 30.0 |
| 35% | 6 | 27 | 26 | 25 | 1 | 30.0 |
| 50% | 1 | 28 | 0 | 0 | 0 | None |
| 50% | 3 | 28 | 27 | 27 | 0 | 30.0 |
| 50% | 6 | 27 | 26 | 25 | 1 | 30.0 |

The JSON includes all detector groups, skipped windows, already-active alerts and original daily counts. These tests measure responses to controlled power loss. Site-specific diagnoses and physical device timing require separate evidence.

[Test timeline](figures/held_out_timeline.png) · [Error comparison](figures/error_comparison.png) · [Full metrics](metrics.json)
