"""Fine-tune the same network with simulated quantization and score paired losses."""
from itertools import product
from tempfile import TemporaryDirectory
from pathlib import Path
from shutil import copyfile

import numpy as np
import pandas as pd

from common import FEATURES, SEED, ROOT, standardize, sha256, read_json, write_json, tflite_predictions
from detector import DetectorConfig
from evaluate import (infer, contiguous_windows, decisions, regression, DURATIONS, SEVERITIES)
from export_models import representative_rows, inspect


def fine_tune(folder, meta, train, validation):
    import tensorflow as tf
    tf.keras.utils.set_random_seed(SEED)
    tf.config.experimental.enable_op_determinism()
    net = tf.keras.models.load_model(folder / 'solar.keras', compile=False)
    optimizer = tf.keras.optimizers.Adam(learning_rate=0.00025)
    loss = tf.keras.losses.Huber(delta=.05)
    rep = standardize(representative_rows(train[FEATURES].to_numpy()), meta)
    # Freeze activation ranges from training only. Match per-tensor signed dense weights.
    h = tf.constant(rep)
    bounds = []
    for layer in [None, *net.layers]:
        if layer is not None:
            h = layer(h)
        bounds.append((tf.minimum(0., tf.reduce_min(h)), tf.maximum(0., tf.reduce_max(h))))

    def forward(x):
        fq = tf.quantization.fake_quant_with_min_max_vars
        x = fq(x, *bounds[0])
        for i, layer in enumerate(net.layers):
            limit = tf.stop_gradient(tf.reduce_max(tf.abs(layer.kernel)))
            kernel = fq(tf.convert_to_tensor(layer.kernel), -limit, limit, narrow_range=True)
            x = fq(layer.activation(x @ kernel + layer.bias), *bounds[i+1])
        return x

    @tf.function
    def step(x, y):
        with tf.GradientTape() as tape:
            objective = loss(y, forward(x))
        optimizer.apply_gradients(zip(tape.gradient(objective, net.trainable_weights), net.trainable_weights))

    def xy(df):
        day = df[df.irradiation > 0]
        return standardize(day[FEATURES], meta), (day.actual_dc_power / meta['p_scale']).to_numpy('float32')[:, None]

    x, y = xy(train)
    vx, vy = xy(validation)
    rng = np.random.default_rng(SEED)
    history = []
    for epoch in range(24):
        order = rng.permutation(len(y))
        for start in range(0, len(y), 32):
            ids = order[start:start+32]
            step(x[ids], y[ids])
        score = float(loss(vy, forward(vx)))
        if not history or score < min(history):
            best = net.get_weights()
        history.append(score)
    net.set_weights(best)
    path = folder / 'solar_qat.tflite'
    with TemporaryDirectory(dir=folder) as saved:
        net.export(saved, input_signature=[tf.TensorSpec((1, 3), tf.float32, name='weather')])
        converter = tf.lite.TFLiteConverter.from_saved_model(saved)
        converter.optimizations = [tf.lite.Optimize.DEFAULT]
        converter.representative_dataset = lambda: ([row.reshape(1, 3)] for row in rep)
        converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
        converter.inference_input_type = converter.inference_output_type = tf.int8
        converter._experimental_disable_per_channel_quantization_for_dense_layers = True
        path.write_bytes(converter.convert())
    return inspect(path, True), {'best_epoch': int(np.argmin(history))+1, 'validation_huber': history}


def matrix(actual, injected):
    tn, fp = int((~actual).sum()), int(actual.sum())
    fn, tp = int((~injected).sum()), int(injected.sum())
    return dict(tn=tn, fp=fp, fn=fn, tp=tp, accuracy=(tn+tp)/(tn+fp+fn+tp),
                precision=tp/max(tp+fp, 1), recall=tp/(tp+fn), specificity=tn/(tn+fp),
                f1=2*tp/max(2*tp+fn+fp, 1))


def pairs(data, config, seed):
    # Keep original PTQ cohort even when a competing model abstains.
    ok = data['supported'] & ~data['clipped'] & (data['irradiation'] >= config.min_irradiation)
    windows = contiguous_windows(ok, data['minutes'], seed)
    ids, losses, original, simulated = [], [], [], []
    for severity, duration, start in product(SEVERITIES, DURATIONS, windows):
        stop = start+duration
        if np.any(data['prediction']['int8'][start:stop] < config.min_expected_normalized):
            continue
        ids.extend(range(start, stop))
        losses.extend([severity]*duration)
        for scale, values in [(1., original), (1.-severity, simulated)]:
            selection = slice(start-3, stop)
            observed = data['actual'][selection].copy()
            observed[3:] *= scale
            values.extend(decisions(data, 'int8', config, 0, observed, selection)[0][3:])
    return np.array(ids), np.array(losses), matrix(np.array(original), np.array(simulated)), len(windows)


def warnings(data, cohort, name, threshold):
    ids, severity = cohort[:2]
    expected = data['prediction'][name][ids]
    actual = data['actual'][ids]
    usable = expected >= data['minimum']
    def screen(power):
        return usable & (np.maximum(0., expected-power) >= threshold*expected)
    baseline, injected = screen(actual), screen(actual*(1-severity))
    return {**matrix(baseline, injected), 'abstentions_per_class': int((~usable).sum()),
            'recall_by_loss': {str(round(100*s)): float(injected[severity == s].mean()) for s in SEVERITIES}}


def compare(folder, data_dir, reports, assets):
    meta = read_json(folder/'preprocessing.json')
    training = read_json(folder/'training.json')
    assert sha256(folder/'solar.keras') == training['weights_sha256']
    models = read_json(folder/'models.json')['models']
    for name, spec in models.items():
        assert sha256(folder/spec['file']) == spec['sha256'] == sha256(assets/spec['file'])
    detector = read_json(folder/'detector.json')
    config = DetectorConfig(**{k: detector[k] for k in vars(DetectorConfig())})

    def load(split):
        path = data_dir/f'{split}.csv'
        assert sha256(path) == training['split_hashes'][split]
        return pd.read_csv(path, float_precision='round_trip')

    val = load('validation')
    models['qat'], fit = fine_tune(folder, meta, load('train'), val)
    validation = infer(val, meta, training, folder)
    validation['minimum'] = config.min_expected_normalized
    cohort = pairs(validation, config, SEED)
    # Lock one validation-selected cutoff before using any test targets.
    candidates = [(warnings(validation, cohort, 'int8', p/100)['accuracy'], p/100) for p in range(3, 31)]
    score, threshold = max(candidates)
    validation_pairs = len(cohort[0])
    test = load('test')
    data = infer(test, meta, training, folder)
    data['minimum'] = config.min_expected_normalized
    preds, clips, _, _ = tflite_predictions(folder/'solar_qat.tflite', standardize(test[FEATURES], meta))
    assert np.array_equal(clips, data['clipped'])
    data['prediction']['qat'] = preds
    cohort = pairs(data, config, SEED+1)
    scale = meta['p_scale']
    for name, spec in models.items():
        spec['regression'] = regression(data['actual']*scale, data['prediction'][name]*scale, scale)
        spec['warning'] = warnings(data, cohort, name, threshold)
        print(name, spec['regression'], spec['warning'])
    result = dict(schema=1, threshold=threshold, validation_accuracy=score, validation_pairs=validation_pairs,
                  qat_training=fit, windows=cohort[3], pairs=len(cohort[0]), inspection=cohort[2], models=models)
    print('cutoff', threshold, 'inspection', cohort[2])
    write_json(reports/'comparison.json', result)
    copyfile(folder/'solar_qat.tflite', assets/'solar_qat.tflite')
    copyfile(reports/'comparison.json', assets/'comparison.json')
    manifest = read_json(assets/'model_meta.json')
    for filename in ['comparison.json', 'solar_qat.tflite']:
        manifest['asset_hashes'][filename] = sha256(assets/filename)
    write_json(assets/'model_meta.json', manifest)
    write_json(folder/'model_meta.json', manifest)
    return result


if __name__ == '__main__':
    compare(ROOT/'artifacts', ROOT/'data/processed', ROOT/'reports', ROOT/'android/app/src/main/assets/suncheck')
