from dataclasses import asdict, replace
from itertools import product

import numpy as np
import pandas as pd
from sklearn.metrics import r2_score

from common import FEATURES, SEED, in_domain, paths, read_json, sha256, standardize, text_file, tflite_predictions, write_json
from detector import Detector, DetectorConfig

SEVERITIES = (.1, .2, .35, .5)
DURATIONS = (1, 3, 6)
MODELS = ('fixed', 'linear', 'fp32', 'int8')


def regression(actual, expected, scale):
    if not len(actual):
        return {'rows': 0, 'mae': None, 'rmse': None, 'r2': None, 'normalized_mae': None}
    residual = actual - expected
    mae = float(np.abs(residual).mean())
    return {'rows': len(actual), 'mae': mae, 'rmse': float(np.sqrt(np.square(residual).mean())),
            'r2': float(r2_score(actual, expected)) if len(actual) > 1 and np.ptp(actual) > 0 else None,
            'normalized_mae': mae / scale}


def contiguous_windows(eligible, minutes, seed):
    """Choose six-sample blocks once and reuse them for each severity/duration."""
    rng = np.random.default_rng(seed)
    length = max(DURATIONS)
    candidates = [i for i in range(3, len(minutes) - length + 1)
                  if eligible[i:i + length].all() and np.all(np.diff(minutes[i - 3:i + length]) == 15)]
    windows = []
    for i in rng.permutation(candidates):
        if all(abs(i - used) >= length for used in windows):
            windows.append(int(i))
    return sorted(windows)


def infer(frame, meta, training, artifacts):
    raw = frame[FEATURES].to_numpy()
    x = standardize(raw, meta)
    parsed = pd.to_datetime(frame.timestamp)
    minutes = parsed.to_numpy(dtype='datetime64[m]').astype(np.int64)
    power_ref = meta['p_scale']
    prediction = {'linear': np.maximum(0, training['linear']['slope'] * raw[:, 0] + training['linear']['intercept'])}
    for name in ('fp32', 'int8'):
        prediction[name], clips, _, _ = tflite_predictions(artifacts / f'solar_{name}.tflite', x)
    return {'prediction': prediction, 'power_ref': power_ref, 'actual': frame.actual_dc_power.to_numpy() / power_ref,
            'supported': in_domain(raw, meta), 'clipped': clips, 'irradiation': raw[:, 0], 'minutes': minutes,
            'dates': parsed.dt.strftime('%Y-%m-%d').to_numpy(), 'timestamp': parsed}


def decisions(data, name, config, fixed, actual, selection):
    supported = data['supported'][selection] & ~data['clipped'][selection]
    eligible = supported & (data['irradiation'][selection] >= config.min_irradiation)
    if name == 'fixed':
        high, low = actual <= fixed, actual >= fixed * 1.15
    else:
        expected = data['prediction'][name][selection]
        eligible &= expected >= config.min_expected_normalized
        loss = np.divide(np.maximum(0, expected - actual), expected, out=np.zeros_like(expected), where=expected > 0)
        high, low = loss >= config.high_loss, loss <= config.recovery_loss
    time = data['minutes'][selection]
    gaps = np.r_[False, np.diff(time) != 15] if len(time) else []
    model = Detector(config)
    active = np.asarray([model.step(v, h, l, g) for v, h, l, g in zip(eligible, high, low, gaps)], dtype=bool)
    starts = active & (~np.r_[False, active[:-1]] | gaps)
    return active, starts, eligible


def ratio(numerator, denominator):
    return float(numerator / denominator) if denominator else None


def fault_experiment(data, name, config, fixed, windows):
    normal, starts, eligible = decisions(data, name, config, fixed, data['actual'], slice(None))
    day_alerts = {day: int(starts[data['dates'] == day].sum()) for day in sorted(set(data['dates']))}
    groups = []
    tp = fp = fn = 0
    for severity, duration in product(SEVERITIES, DURATIONS):
        delays = []
        original_onsets = active_before = attributable = count = 0
        for begin in windows:
            end = begin + duration
            if not eligible[begin:end].all():
                continue
            count += 1
            selection = slice(begin - 3, end)
            original = data['actual'][selection]
            injected = original.copy()
            injected[3:] *= 1 - severity
            control_active, control_starts, _ = decisions(data, name, config, fixed, original, selection)
            active, events, _ = decisions(data, name, config, fixed, injected, selection)
            control_event = bool(control_starts[3:].any())
            original_onsets += int(control_event)
            active_before += int(normal[begin - 1])
            new_events = np.flatnonzero(events[3:]) if not normal[begin - 1] else []
            if len(new_events):
                delays.append(int(new_events[0]))
                attributable += int(not control_event)
            tp += int(active[3:].sum())
            fn += int((~active[3:]).sum())
            fp += int(control_active[3:].sum())
        groups.append({'severity': severity, 'duration': duration, 'windows': count,
                       'skipped_windows': len(windows) - count, 'new_alerts': len(delays),
                       'original_onsets': original_onsets, 'already_active': active_before,
                       'injection_only_onsets': attributable, 'recall': ratio(len(delays), count),
                       'delay_samples_median': float(np.median(delays)) if delays else None,
                       'delay_source_minutes_median': float(15 * np.median(delays)) if delays else None})
    return {'eligible_rows': int(eligible.sum()), 'skipped_rows': int((~eligible).sum()), 'groups': groups,
            'alerts_by_original_day': day_alerts, 'alerts_per_original_day': float(np.mean(list(day_alerts.values()))),
            'precision_labeled': ratio(tp, tp + fp), 'recall_labeled': ratio(tp, tp + fn),
            'f1_labeled': ratio(2 * tp, 2 * tp + fp + fn)}


def tune(validation, windows):
    default = DetectorConfig()

    def score(result):
        attribution = sum(group['injection_only_onsets'] for group in result['groups'])
        windows = sum(group['windows'] for group in result['groups'])
        return (attribution / max(windows, 1) - .05 * result['alerts_per_original_day'],
                result['f1_labeled'] or 0)

    candidates = [replace(default, high_loss=high, recovery_loss=low)
                  for high, low in product((.20, .25, .30), (.10, .15, .20)) if low < high]
    config = max(candidates, key=lambda c: (*score(fault_experiment(validation, 'int8', c, 0, windows)),
                                             -abs(c.high_loss - .25) - abs(c.recovery_loss - .15)))
    fixed = max((.2, .3, .4, .5, .6, .7, .8), key=lambda t: (
        *score(fault_experiment(validation, 'fixed', config, t, windows)), -abs(t - .5)))
    return config, fixed


def plots(data, reports):
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt

    actual = data['actual'] * data['power_ref']
    forecasts = {key: value * data['power_ref'] for key, value in data['prediction'].items()}
    figures = reports / 'figures'
    figures.mkdir(parents=True, exist_ok=True)
    fig, ax = plt.subplots(figsize=(10, 4))
    ax.plot(data['timestamp'], actual, label='Observed', linewidth=1.2)
    for key in ('linear', 'int8'):
        ax.plot(data['timestamp'], forecasts[key], label=key.upper(), alpha=.75)
    ax.set(ylabel='Dataset power units', title='Plant 1 held-out inverter trace')
    ax.legend()
    fig.autofmt_xdate()
    fig.tight_layout()
    fig.savefig(figures / 'held_out_timeline.png', dpi=150)
    plt.close(fig)
    fig, axes = plt.subplots(1, 3, figsize=(12, 3.5))
    for key, values in forecasts.items():
        axes[0].hist(actual - values, bins=35, histtype='step', label=key.upper())
    axes[0].set(xlabel='Observed − expected', ylabel='Samples', title='Residual distribution')
    axes[0].legend()
    axes[1].scatter(actual, forecasts['int8'], s=5, alpha=.35)
    extent = max(actual.max(), forecasts['int8'].max())
    axes[1].plot([0, extent], [0, extent], color='black', linewidth=.7)
    axes[1].set(xlabel='Observed', ylabel='INT8 expected', title='Held-out INT8 predictions')
    axes[2].hist(forecasts['int8'] - forecasts['fp32'], bins=35)
    axes[2].set(xlabel='INT8 − FP32', ylabel='Samples', title='Quantization error')
    fig.tight_layout()
    fig.savefig(figures / 'error_comparison.png', dpi=150)
    plt.close(fig)


def evaluate(args):
    artifacts = args.artifacts_dir
    meta, training, models = [read_json(artifacts / f'{name}.json') for name in ('preprocessing', 'training', 'models')]
    assert models['training_sha256'] == sha256(artifacts / 'training.json')
    for key, details in models['models'].items():
        assert details['sha256'] == sha256(artifacts / f'solar_{key}.tflite')

    def load(name):
        path = args.data_dir / f'{name}.csv'
        assert training['split_hashes'][name] == sha256(path)
        return infer(pd.read_csv(path, float_precision='round_trip'), meta, training, artifacts)

    def windows(data, seed):
        return contiguous_windows(data['supported'] & ~data['clipped'] & (data['irradiation'] >= .05), data['minutes'], seed)

    validation = load('validation')
    config, fixed = tune(validation, windows(validation, SEED))
    write_json(artifacts / 'detector.json', {**asdict(config), 'fixed_normalized': fixed,
              'fitted_on': 'validation', 'selection': 'Maximize paired onset rate minus 0.05 per original daily alert; then label F1 and defaults'})
    test = load('test')
    scale = test['power_ref']
    masks = {'all': np.ones(len(test['actual']), dtype=bool), 'adequate_irradiation': test['irradiation'] >= config.min_irradiation,
             'low_irradiation': test['irradiation'] < config.min_irradiation, 'in_domain_unclipped': test['supported'] & ~test['clipped']}
    regression_metrics = {model: {name: regression(test['actual'][mask] * scale, prediction[mask] * scale, scale)
                                  for name, mask in masks.items()} for model, prediction in test['prediction'].items()}
    sizes = {key: details['bytes'] for key, details in models['models'].items()}
    difference = np.abs(test['prediction']['int8'] - test['prediction']['fp32'])
    test_windows = windows(test, SEED + 1)
    fault = {name: fault_experiment(test, name, config, fixed, test_windows) for name in MODELS}
    daily = {day: {name: regression(test['actual'][test['dates'] == day] * scale,
                                    prediction[test['dates'] == day] * scale, scale)
                   for name, prediction in test['prediction'].items()}
             for day in sorted(set(test['dates']))}
    metrics = {'schema_version': 1, 'provenance': meta['provenance'], 'inverter_id': meta['inverter_id'],
               'model_hashes': {name: model['sha256'] for name, model in models['models'].items()},
               'test_dates': meta['splits']['test'], 'regression': regression_metrics, 'daily_regression': daily, 'fault': fault,
               'fault_windows': len(test_windows), 'model_bytes': sizes,
               'size_reduction_percent': 100 * (1 - sizes['int8'] / sizes['fp32']),
               'quantization': {'normalized_mean_abs_difference': float(difference.mean()),
                                'normalized_max_abs_difference': float(difference.max()),
                                'input_saturation_rate': float(test['clipped'].mean()),
                                'out_of_domain_rate': float((~test['supported']).mean()),
                                'dense_weight_quantization': models['dense_weight_quantization'],
                                'validation_candidates': models['quantization_validation']},
               'naive_low_light_threshold_readings': int((masks['low_irradiation'] & (test['actual'] <= fixed)).sum())}
    write_json(args.out_dir / 'metrics.json', metrics)
    plots(test, args.out_dir)
    regress_rows = '\n'.join(f"| {name.upper()} | {m['all']['mae']:.3f} | {m['all']['rmse']:.3f} | {m['all']['r2']:.4f} |"
                              for name, m in regression_metrics.items())
    fault_rows = '\n'.join(f"| {name.upper()} | {m['alerts_per_original_day']:.3f} | {m['f1_labeled'] or 0:.3f} | {m['eligible_rows']} |"
                            for name, m in fault.items())
    onset_rows = '\n'.join(f"| {row['severity']:.0%} | {row['duration']} | {row['windows']} | {row['new_alerts']} | "
                           f"{row['injection_only_onsets']} | {row['original_onsets']} | {row['delay_source_minutes_median']} |"
                           for row in fault['int8']['groups'])
    daily_rows = '\n'.join(f"| {day} | {r['linear']['mae']:.3f} | {r['fp32']['mae']:.3f} | {r['int8']['mae']:.3f} |"
                           for day, r in daily.items())
    change = metrics['size_reduction_percent']
    size_description = f'{abs(change):.1f}% {"smaller" if change >= 0 else "larger"}'
    text_file(args.out_dir / 'evaluation.md', f'''# SunCheck Edge evaluation

Plant 1 inverter `{meta['inverter_id']}`. Seed {SEED}, best training epoch {training['best_epoch']}. Test dates {meta['splits']['test']['first']} to {meta['splits']['test']['last']}. The fixed detector uses a validation-selected threshold of {fixed:.0%} of the training reference. Shared alert and recovery loss thresholds are {config.high_loss:.0%} and {config.recovery_loss:.0%}, selected on validation and frozen before test evaluation.

| Model | MAE | RMSE | R² |
| --- | ---: | ---: | ---: |
{regress_rows}

Errors are in dataset power units. FP32 is {sizes['fp32']:,} bytes and INT8 is {sizes['int8']:,} bytes ({size_description}). Validation selected `{models['dense_weight_quantization']}` Dense weight quantization. INT8 input saturation was {metrics['quantization']['input_saturation_rate']:.2%}. See the JSON for low-light, adequate-light and supported-domain regression breakdowns.

| Test day | Linear MAE | FP32 MAE | INT8 MAE |
| --- | ---: | ---: | ---: |
{daily_rows}

## Paired fault experiment

{len(test_windows)} held-out six-reading windows selected reproducibly without overlapping injection intervals, reused across severities and durations. Each simulated window is paired with its original. Each variant has three original context readings. Per-row precision/recall/F1 count active alerts against injection labels. Unmodified readings may contain underperformance, so the original alert rate is a proxy. A naive all-day threshold would flag {metrics['naive_low_light_threshold_readings']} low-light readings before persistence.

| Detector | Original alert onsets/day | Injection label F1 | Eligible original rows |
| --- | ---: | ---: | ---: |
{fault_rows}

| INT8 loss | Samples | Eligible windows | New alerts | Injection-only onsets | Original onsets | Median source delay (min) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
{onset_rows}

The JSON includes all detector groups, skipped windows, already-active alerts and original daily counts. These tests measure responses to controlled power loss. Site-specific diagnoses and physical device timing require separate evidence.

[Test timeline](figures/held_out_timeline.png) · [Error comparison](figures/error_comparison.png) · [Full metrics](metrics.json)
''')
    print(f"Test rows {len(test['actual'])}, paired windows {len(test_windows)}, sizes {sizes}")
    print({name: entry['all']['mae'] for name, entry in regression_metrics.items()})


if __name__ == '__main__':
    from common import REPORTS

    evaluate(paths('Tune on validation and report held-out prediction and paired fault results', output=REPORTS).parse_args())
