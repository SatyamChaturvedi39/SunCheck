# SunCheck reading CSV format

Save as UTF-8 with the following header. Use decimal points, comma separators, source-local timestamps, and increasing 15-minute boundaries. Blank lines are permitted. Gaps reset the detector. The file can contain up to 10,000 readings and 2 MiB.

```csv
timestamp,plant_id,inverter_id,irradiation,ambient_temperature,module_temperature,actual_dc_power,provenance
2020-06-12T10:00:00,4135001,bvBOhCH3iADSZry,0.40,30.0,40.0,4000,USER_PROVIDED
2020-06-12T10:15:00,4135001,bvBOhCH3iADSZry,0.42,30.5,41.0,4050,USER_PROVIDED
```

These two rows are examples for the field format. Replace them with your own compatible observations. Use the plant and inverter IDs displayed in SunCheck Edge and the same units as the original dataset. The app checks IDs, numeric values, and timestamp order. Readings outside the model’s weather range appear as Out of range.

Select **Replay → Import CSV → Choose CSV file**, then **Step** or **Play**. **Replay → Reading history → Export history CSV** writes derived results with source, model hash, expected and observed power, loss, and status. That results file has a different schema from the input format above.
