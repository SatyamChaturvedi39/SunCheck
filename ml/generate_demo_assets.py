import shutil
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
import pandas as pd

from common import FEATURES, ROOT, in_domain, paths, read_json, sha256, write_json

COLUMNS = ['timestamp', 'plant_id', 'inverter_id', *FEATURES, 'actual_dc_power', 'provenance']
ASSETS = ROOT / 'android/app/src/main/assets/suncheck'


def longest_runs(mask, timestamps):
    runs = []
    for index in np.flatnonzero(mask):
        if runs and index == runs[-1][-1] + 1 and timestamps[index] - timestamps[index - 1] == 15:
            runs[-1].append(index)
        else:
            runs.append([index])
    return runs


def generate(args):
    artifacts = args.artifacts_dir
    meta, training, models, detector = [read_json(artifacts / f'{name}.json')
                                         for name in ('preprocessing', 'training', 'models', 'detector')]
    metrics = read_json(args.reports_dir / 'metrics.json')
    assert training['preprocessing_sha256'] == sha256(artifacts / 'preprocessing.json')
    assert models['training_sha256'] == sha256(artifacts / 'training.json')
    assert models['golden_sha256'] == sha256(artifacts / 'golden_vectors.json')
    assert metrics['inverter_id'] == meta['inverter_id'] and metrics['provenance'] == 'KAGGLE_PLANT_1'
    assert meta['provenance'] == 'KAGGLE_PLANT_1' and meta['inverter_id'] == training['inverter_id']

    def split(name):
        path = args.data_dir / f'{name}.csv'
        assert training['split_hashes'][name] == sha256(path)
        return pd.read_csv(path, float_precision='round_trip')

    test = split('test')
    assert test.inverter_id.eq(meta['inverter_id']).all() and test.timestamp.is_monotonic_increasing
    dates = test.timestamp.str[:10]
    counts = dates.value_counts(sort=False)
    complete = counts[counts == 96]
    day = complete.index[0] if not complete.empty else counts.idxmax()
    raw = test[FEATURES].to_numpy()
    timestamp = pd.to_datetime(test.timestamp).to_numpy(dtype='datetime64[m]').astype(np.int64)
    supported = in_domain(raw, meta)
    min_light = detector['min_irradiation']
    adequate = supported & (raw[:, 0] >= max(.25, min_light)) & (test.actual_dc_power.to_numpy() > meta['p_scale'] * .15)
    adequate_runs = longest_runs(adequate, timestamp)
    lab = next((run for run in adequate_runs if len(run) >= 12), max(adequate_runs, key=len, default=[]))
    cloudy = max(longest_runs(supported & (raw[:, 0] < min_light), timestamp), key=len, default=[])
    if len(lab) < 3 or not cloudy:
        raise ValueError('Replay lacks a supported daylight or low-light sequence')

    train_daylight = split('train').query('irradiation > 0').sort_values('irradiation')
    indices = (np.linspace(.05, .95, 41) * (len(train_daylight) - 1)).round().astype(int)
    virtual_weather = train_daylight.iloc[indices][FEATURES].to_numpy().tolist()
    selected = {
        **meta, 'models': models['models'], 'detector': detector, 'linear': training['linear'],
        'parameters': training['parameters'], 'replay_day': day, 'lab_start': test.timestamp.iloc[lab[0]],
        'cloudy_start': test.timestamp.iloc[cloudy[0]], 'virtual_weather': virtual_weather,
        'training_sha256': models['training_sha256'], 'representative_rows': models['representative_rows'],
    }
    args.out_dir.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=args.out_dir.parent) as staging:
        staging = Path(staging)
        for key, model in models['models'].items():
            path = artifacts / model['file']
            assert sha256(path) == model['sha256'] == metrics['model_hashes'][key]
            shutil.copyfile(path, staging / model['file'])
        shutil.copyfile(artifacts / 'golden_vectors.json', staging / 'golden_vectors.json')
        shutil.copyfile(args.reports_dir / 'metrics.json', staging / 'metrics.json')
        test[COLUMNS].to_csv(staging / 'replay.csv', index=False, lineterminator='\n')
        selected['asset_hashes'] = {file.name: sha256(file) for file in sorted(staging.iterdir())}
        write_json(staging / 'model_meta.json', selected)
        write_json(artifacts / 'model_meta.json', selected)
        args.out_dir.mkdir(parents=True, exist_ok=True)
        for file in sorted(staging.iterdir(), key=lambda item: item.name == 'model_meta.json'):
            file.replace(args.out_dir / file.name)
    print(f'{len(test)} held-out observations packaged, default replay {day}, lab starts {selected["lab_start"]}')


if __name__ == '__main__':
    generate(paths('Package a consistent real model, metrics and held-out recordings', output=ASSETS).parse_args())
