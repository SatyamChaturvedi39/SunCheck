import importlib.metadata
import platform

import numpy as np
import pandas as pd
from sklearn.linear_model import LinearRegression

from common import FEATURES, PARAMETERS, SEED, paths, read_json, sha256, standardize, write_json


def train(args):
    import tensorflow as tf

    tf.keras.utils.set_random_seed(SEED)
    tf.config.experimental.enable_op_determinism()
    meta = read_json(args.artifacts_dir / 'preprocessing.json')
    frames = [pd.read_csv(args.data_dir / f'{name}.csv', float_precision='round_trip').query('irradiation > 0')
              for name in ('train', 'validation')]
    datasets = []
    for index, frame in enumerate(frames):
        x = standardize(frame[FEATURES], meta)
        y = (frame.actual_dc_power / meta['p_scale']).to_numpy(np.float32)
        ds = tf.data.Dataset.from_tensor_slices((x, y[:, None]))
        if index == 0:
            ds = ds.shuffle(len(frame), seed=SEED)
        options = tf.data.Options()
        options.threading.private_threadpool_size = 1
        datasets.append(ds.batch(32).with_options(options))

    linear = LinearRegression().fit(frames[0][[FEATURES[0]]], frames[0].actual_dc_power / meta['p_scale'])
    model = tf.keras.Sequential([
        tf.keras.layers.Input(shape=(3,), dtype=tf.float32, name='weather'),
        tf.keras.layers.Dense(16, activation='relu'),
        tf.keras.layers.Dense(8, activation='relu'),
        tf.keras.layers.Dense(1),
    ])
    assert model.count_params() == PARAMETERS
    model.compile(optimizer=tf.keras.optimizers.Adam(learning_rate=1e-3),
                  loss=tf.keras.losses.Huber(delta=0.05), metrics=['mae'])
    stop = tf.keras.callbacks.EarlyStopping(patience=12, restore_best_weights=True)
    history = model.fit(datasets[0], validation_data=datasets[1], epochs=100, callbacks=[stop], verbose=2).history
    args.out_dir.mkdir(parents=True, exist_ok=True)
    model.save(args.out_dir / 'solar.keras')
    write_json(args.out_dir / 'training.json', {
        'seed': SEED, 'parameters': PARAMETERS, 'best_epoch': int(np.argmin(history['val_loss'])) + 1,
        'epochs': len(history['loss']), 'history': history, 'inverter_id': meta['inverter_id'],
        'linear': {'slope': float(linear.coef_[0]), 'intercept': float(linear.intercept_)},
        'python': platform.python_version(), 'versions': {
            name: importlib.metadata.version(name) for name in ('tensorflow', 'keras', 'numpy', 'pandas', 'scikit-learn')
        }, 'weights_sha256': sha256(args.out_dir / 'solar.keras'),
        'split_hashes': {name: sha256(args.data_dir / f'{name}.csv') for name in ('train', 'validation', 'test')},
        'preprocessing_sha256': sha256(args.artifacts_dir / 'preprocessing.json'),
    })


if __name__ == '__main__':
    train(paths('Train seeded linear and 209-parameter neural models').parse_args())
