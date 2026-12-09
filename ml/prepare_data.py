import re

import pandas as pd
import numpy as np

from common import ARTIFACTS, FEATURES, ROOT, SOURCE, paths, sha256, text_file, write_json

PLANT = '4135001'
GENERATION = 'Plant_1_Generation_Data.csv'
WEATHER = 'Plant_1_Weather_Sensor_Data.csv'
DATE = ['plant_id', 'timestamp']


def read_observations(path, rename, date_format, pattern, key):
    frame = pd.read_csv(path, dtype=str, keep_default_na=False)
    required = {'DATE_TIME', 'PLANT_ID', 'SOURCE_KEY', *rename}
    if missing := required.difference(frame.columns):
        raise ValueError(f'{path.name}: missing {sorted(missing)}')
    info = {'file': path.name, 'sha256': sha256(path), 'original_rows': len(frame)}
    original = frame[['DATE_TIME', 'PLANT_ID', 'SOURCE_KEY', *rename]].copy()
    original.columns = ['source_timestamp', 'plant_id', key, *rename.values()]
    if not original['source_timestamp'].str.fullmatch(re.compile(pattern)).all():
        raise ValueError(f'{path.name}: invalid timestamp format')
    original['timestamp'] = pd.to_datetime(original['source_timestamp'], format=date_format, errors='raise')
    timestamp = original['timestamp'].dt
    if not (timestamp.year.eq(2020) & timestamp.minute.mod(15).eq(0) & timestamp.second.eq(0)).all():
        raise ValueError(f'{path.name}: unsupported year or timestamp interval')
    if not original['plant_id'].eq(PLANT).all() or original[key].eq('').any():
        raise ValueError(f'{path.name}: expected Plant 1 and nonempty source keys')
    original = original.drop_duplicates()
    info['exact_duplicates'] = info['original_rows'] - len(original)
    identity = [*DATE, key] if key == 'inverter_id' else DATE
    if original.duplicated(identity).any():
        raise ValueError(f'{path.name}: conflicting readings for {identity}')
    numeric = list(rename.values())
    original[numeric] = original[numeric].apply(pd.to_numeric, errors='coerce')
    finite = np.isfinite(original[numeric]).all(axis=1)
    nonnegative = original[numeric[0]].ge(0)
    info['nonfinite_or_missing'] = int((~finite).sum())
    info['negative_power_or_irradiation'] = int((finite & ~nonnegative).sum())
    clean = original.loc[finite & nonnegative].copy()
    info['valid_rows'] = len(clean)
    info['first_date'] = str(original.timestamp.min().date())
    info['last_date'] = str(original.timestamp.max().date())
    return clean, info


def split_dates(dates):
    dates = sorted(set(dates))
    if len(dates) < 8:
        raise ValueError('At least eight distinct observation dates are required')
    return dict(zip(('train', 'validation', 'test'), np.split(dates, [int(.70 * len(dates)), int(.85 * len(dates))])))


def prepare(args):
    gen, gen_info = read_observations(args.data_dir / GENERATION, {'DC_POWER': 'actual_dc_power'},
                                     '%d-%m-%Y %H:%M', r'\d{2}-\d{2}-\d{4} \d{2}:\d{2}', 'inverter_id')
    weather, weather_info = read_observations(
        args.data_dir / WEATHER,
        {'IRRADIATION': FEATURES[0], 'AMBIENT_TEMPERATURE': FEATURES[1], 'MODULE_TEMPERATURE': FEATURES[2]},
        '%Y-%m-%d %H:%M:%S', r'\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}', 'sensor_id',
    )
    joined = gen.merge(weather, on=DATE, how='left', validate='many_to_one', indicator=True,
                       suffixes=('', '_weather'))
    unmatched_generation = int(joined['_merge'].ne('both').sum())
    unmatched_weather = len(weather.merge(gen[DATE].drop_duplicates(), on=DATE, how='left', indicator=True)
                            .query('_merge == "left_only"'))
    joined = joined.loc[joined['_merge'].eq('both')].drop(columns='_merge')
    joined['date'] = joined['timestamp'].dt.strftime('%Y-%m-%d')
    splits = split_dates(joined['date'])
    train_day = joined.loc[joined['date'].isin(splits['train']) & joined['irradiation'].gt(0)]
    coverage = train_day.groupby('inverter_id').size().rename('rows').reset_index()
    coverage = coverage.sort_values(['rows', 'inverter_id'], ascending=[False, True])
    inverter = getattr(args, 'inverter_id', None) or coverage.iloc[0].inverter_id
    if inverter not in set(coverage.inverter_id):
        raise ValueError(f'No training observations for inverter {inverter}')
    selected_day = train_day.loc[train_day.inverter_id.eq(inverter)]
    reference = float(selected_day.actual_dc_power.quantile(.99))
    if reference <= 0:
        raise ValueError('Training daylight reference must be positive')
    selected = joined.loc[joined.inverter_id.eq(inverter)].sort_values('timestamp').copy()
    selected['provenance'] = 'KAGGLE_PLANT_1'
    selected['timestamp'] = selected['timestamp'].dt.strftime('%Y-%m-%dT%H:%M:%S')
    args.out_dir.mkdir(parents=True, exist_ok=True)
    split_info = {}
    for name, dates in splits.items():
        subset = selected.loc[selected['date'].isin(dates)].drop(columns='date')
        if subset.empty:
            raise ValueError(f'No selected-inverter rows in {name}')
        subset.to_csv(args.out_dir / f'{name}.csv', index=False)
        split_info[name] = {'first': dates[0], 'last': dates[-1], 'dates': len(dates), 'rows': len(subset)}
    all_training = selected.loc[selected['timestamp'].str[:10].isin(splits['train'])]
    raw = all_training[FEATURES]
    fit = selected_day[FEATURES]
    std = fit.std(ddof=0)
    meta = {
        'schema_version': 1, 'provenance': 'KAGGLE_PLANT_1', 'source_url': SOURCE,
        'source_files': [gen_info, weather_info], 'license': 'Data files © Original Authors',
        'plant_id': PLANT, 'inverter_id': inverter, 'features': FEATURES,
        'power_unit': 'dataset power units', 'irradiation_unit': 'dataset irradiation units',
        'p_scale': reference, 'mean': fit.mean().tolist(), 'std': std.replace(0, 1).tolist(),
        'constant_features': std.index[std.eq(0)].tolist(), 'raw_min': raw.min().tolist(),
        'raw_max': raw.max().tolist(), 'splits': split_info,
        'unmatched_generation_rows': unmatched_generation, 'unmatched_weather_timestamps': unmatched_weather,
        'training_daylight_coverage': {row.inverter_id: row.rows for row in coverage.itertuples()},
        'sample_minutes': 15,
    }
    write_json(args.artifacts_dir / 'preprocessing.json', meta)
    files_text = '\n'.join(
        f"- {entry['file']}: {entry['original_rows']:,} source rows, {entry['valid_rows']:,} valid rows, "
        f"{entry['exact_duplicates']} duplicate rows, {entry['nonfinite_or_missing']} missing/nonfinite, "
        f"{entry['negative_power_or_irradiation']} negative. SHA-256 `{entry['sha256']}`."
        for entry in meta['source_files']
    )
    split_text = '\n'.join(f"- {name}: {s['first']} to {s['last']}, {s['dates']} calendar dates, {s['rows']} rows."
                           for name, s in split_info.items())
    text_file(args.reports_dir / 'data_card.md', f'''# Plant 1 data card

[Kaggle Solar Power Generation Data]({SOURCE}), dataset version 1. Kaggle lists the license as **Data files © Original Authors**. The raw files, replay rows, and replay-bearing APK are kept local.

{files_text}

Joined by plant and source-local timestamp, with no timezone conversion. {unmatched_generation:,} generation rows and {unmatched_weather:,} weather timestamps had no valid match. Generation timestamps use day-month-year and weather uses ISO. Original timestamp fields remain in the processed files.

{split_text}

Selected `{inverter}` by greatest valid daylight coverage ({len(selected_day)} rows), ties broken by inverter ID. The model represents typical operation for this inverter. No observations have verified fault or clean-panel labels.

Kaggle's generation column description lists kW. The pipeline preserves the recorded `DC_POWER` values and labels them dataset power units because their physical scale has not been independently reconciled. Irradiation stays in dataset irradiation units. The training daylight 99th-percentile power reference is {reference:.10g}. Daylight training means and standard deviations are recorded in preprocessing metadata. Manual input bounds use all training rows, including low light.
''')
    print(f'Plant {PLANT}, inverter {inverter}, {len(selected):,} joined selected rows; splits {split_info}')


if __name__ == '__main__':
    from common import PROCESSED

    prepare(paths('Validate and time-split the original Kaggle Plant 1 data', ROOT / 'data/raw', PROCESSED).parse_args())
