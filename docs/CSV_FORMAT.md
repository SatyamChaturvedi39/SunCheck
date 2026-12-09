# SunCheck reading CSV format

Open **Report → Import recording** to preview and analyze a UTF-8 CSV. Required fields are `timestamp`, `plant_id`, `inverter_id` and `actual_dc_power`. Weather fields enable model inference for a matching profile. Missing weather and unfamiliar inverters still produce a recorded trace. Use decimal points, comma separators, source-local timestamps and increasing 15-minute boundaries. Blank lines are permitted. Gaps interrupt an inspection. Report import supports 10,000 readings and 3,000,000 bytes. Supply plain unquoted input fields without embedded commas.

```csv
timestamp,plant_id,inverter_id,irradiation,ambient_temperature,module_temperature,actual_dc_power,provenance
2020-06-12T10:00:00,4135001,bvBOhCH3iADSZry,0.40,30.0,40.0,4000,USER_PROVIDED
2020-06-12T10:15:00,4135001,bvBOhCH3iADSZry,0.42,30.5,41.0,4050,USER_PROVIDED
```

These two rows are examples for the field format. Replace them with your own compatible observations. Use the plant and inverter IDs displayed in SunCheck Edge and the same units as the original dataset. The app checks IDs, numeric values, and timestamp order. Readings outside the model’s weather range appear as Out of range.

For the older step-by-step workflow, select **Lab → Replay → Import CSV** and supply the full eight-column format shown above, up to 2 MiB. The report’s **Export CSV** includes the source row number, measurements, expected power, loss, state, episode, reviewed flag, note and model profile. The exported evidence has its own schema.
