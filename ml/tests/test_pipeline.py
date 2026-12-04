import numpy as np
import pandas as pd
import pytest

from common import ARTIFACTS, FEATURES, PROCESSED, REPORTS, in_domain, quantize, read_json, sha256, standardize, tflite_predictions
from detector import Detector, DetectorConfig
from evaluate import contiguous_windows, regression
from export_models import inspect, representative_rows
from generate_demo_assets import ASSETS, COLUMNS
from prepare_data import read_observations, split_dates


def test_source_parser_reports_exact_duplicates_and_rejects_conflicts(tmp_path):
    path = tmp_path / 'test.csv'
    header = 'DATE_TIME,PLANT_ID,SOURCE_KEY,DC_POWER\n'
    row = '15-05-2020 00:00,4135001,inverter,0\n'
    path.write_text(header + row * 2, encoding='utf-8')
    args = ({'DC_POWER': 'actual_dc_power'}, '%d-%m-%Y %H:%M', r'\d{2}-\d{2}-\d{4} \d{2}:\d{2}', 'inverter_id')
    cleaned, info = read_observations(path, *args)
    assert len(cleaned) == info['exact_duplicates'] == 1
    assert cleaned.iloc[0].actual_dc_power == 0
    path.write_text(header + row + row.replace(',0', ',1'), encoding='utf-8')
    with pytest.raises(ValueError, match='conflicting'):
        read_observations(path, *args)


def test_split_never_reuses_dates():
    dates = [date.strftime('%Y-%m-%d') for date in pd.date_range('2020-05-15', periods=34)]
    folds = list(split_dates(dates * 3).values())
    assert [len(fold) for fold in folds] == [23, 5, 6]
    assert folds[0][-1] < folds[1][0] and folds[1][-1] < folds[2][0]


def test_quantization_uses_signed_rounding_and_reports_clipping():
    output, clipping = quantize([[-1.5, 1.5, 127.5], [-128.49, -128.5, 126.9]], 1, 0)
    assert output.dtype == np.int8
    assert output.tolist() == [[-1, 2, 127], [-128, -128, 127]]
    assert clipping.tolist() == [True, False]


def test_calibration_keeps_training_extrema_and_is_repeatable():
    training = np.random.default_rng(7).normal(size=(1000, 3))
    sample = representative_rows(training)
    assert len(sample) == 256
    assert np.array_equal(sample.min(axis=0), training.min(axis=0))
    assert np.array_equal(sample.max(axis=0), training.max(axis=0))
    assert np.array_equal(sample, representative_rows(training))


def test_invalid_and_gap_reset_alert_and_recovery():
    detector = Detector(DetectorConfig())
    assert [detector.step(True, True, False) for _ in range(3)] == [False, False, True]
    assert [detector.step(True, False, True) for _ in range(2)] == [True, False]
    assert not detector.step(False, True, False)
    assert [detector.step(True, True, False, gap=i == 1) for i in range(3)] == [False, False, False]


def test_fault_windows_are_non_overlapping_and_time_contiguous():
    minutes = np.arange(48) * 15
    minutes[20:] += 15
    eligible = np.ones(len(minutes), dtype=bool)
    eligible[10:14] = False
    windows = contiguous_windows(eligible, minutes, 42)
    assert windows
    assert all(b - a >= 6 for a, b in zip(windows, windows[1:]))
    assert all(eligible[i:i + 6].all() and (np.diff(minutes[i - 3:i + 6]) == 15).all() for i in windows)


def test_metrics_are_finite_and_handle_constant_target():
    result = regression(np.array([0., 0.]), np.array([.25, .5]), 1)
    assert result['mae'] == .375 and result['r2'] is None


def test_real_preprocessing_fits_only_its_training_dates():
    metadata = read_json(ARTIFACTS / 'preprocessing.json')
    train, validation, test = [pd.read_csv(PROCESSED / f'{name}.csv', float_precision='round_trip')
                               for name in ('train', 'validation', 'test')]
    assert train.timestamp.max() < validation.timestamp.min() < validation.timestamp.max() < test.timestamp.min()
    assert train.inverter_id.nunique() == validation.inverter_id.nunique() == test.inverter_id.nunique() == 1
    assert np.allclose(train.query('irradiation > 0')[FEATURES].mean(), metadata['mean'])
    assert np.allclose(train.query('irradiation > 0').actual_dc_power.quantile(.99), metadata['p_scale'])
    assert in_domain(train[FEATURES], metadata).all()


def test_real_models_are_integer_and_match_golden():
    meta = read_json(ARTIFACTS / 'model_meta.json')
    assert meta['parameters'] == 209
    assert inspect(ARTIFACTS / 'solar_int8.tflite', True) == meta['models']['int8']
    assert inspect(ARTIFACTS / 'solar_fp32.tflite', False) == meta['models']['fp32']
    vectors = read_json(ARTIFACTS / 'golden_vectors.json')['vectors']
    x = standardize([item['raw'] for item in vectors], meta)
    actual, clipped, encoded, output = tflite_predictions(ARTIFACTS / 'solar_int8.tflite', x)
    assert encoded.tolist() == [item['input_int8'] for item in vectors]
    assert output.tolist() == [item['output_int8'] for item in vectors]
    assert clipped.tolist() == [item['clipped'] for item in vectors]
    assert np.allclose(actual * meta['p_scale'], [item['expected'] for item in vectors])


def test_packaged_replay_has_held_out_inputs_and_original_observations():
    meta = read_json(ASSETS / 'model_meta.json')
    package = pd.read_csv(ASSETS / 'replay.csv')
    assert list(package) == COLUMNS
    assert package.timestamp.is_monotonic_increasing and package.timestamp.is_unique
    assert package.timestamp.min()[:10] >= meta['splits']['test']['first']
    assert package.provenance.eq('KAGGLE_PLANT_1').all()
    assert all(sha256(ASSETS / name) == value for name, value in meta['asset_hashes'].items())
    metrics = read_json(REPORTS / 'metrics.json')
    assert set(metrics['fault']) == {'fixed', 'linear', 'fp32', 'int8'}
    assert metrics['regression']['int8']['all']['rows'] == len(package)
