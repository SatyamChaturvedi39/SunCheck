import argparse
import hashlib
import json
import os
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
PROCESSED = ROOT / 'data' / 'processed'
ARTIFACTS = ROOT / 'artifacts'
REPORTS = ROOT / 'reports'
SOURCE = 'https://www.kaggle.com/datasets/anikannal/solar-power-generation-data'
FEATURES = ['irradiation', 'ambient_temperature', 'module_temperature']
SEED = 42
PARAMETERS = 209

# Set before TensorFlow is imported in command entry points.
os.environ.setdefault('TF_CPP_MIN_LOG_LEVEL', '2')
os.environ.setdefault('TF_ENABLE_ONEDNN_OPTS', '0')
os.environ.setdefault('TF_NUM_INTRAOP_THREADS', '2')
os.environ.setdefault('TF_NUM_INTEROP_THREADS', '1')


def paths(description, data=PROCESSED, output=ARTIFACTS):
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument('--data-dir', type=Path, default=data)
    parser.add_argument('--out-dir', type=Path, default=output)
    parser.add_argument('--artifacts-dir', type=Path, default=ARTIFACTS)
    parser.add_argument('--reports-dir', type=Path, default=REPORTS)
    return parser


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix(path.suffix + '.tmp')
    temp.write_text(json.dumps(value, indent=2, allow_nan=False) + '\n', encoding='utf-8')
    temp.replace(path)


def text_file(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(value, encoding='utf-8')


def sha256(path):
    with path.open('rb') as file:
        return hashlib.file_digest(file, 'sha256').hexdigest()


def standardize(raw, meta):
    return ((np.asarray(raw, dtype=np.float64) - meta['mean']) / meta['std']).astype(np.float32)


def in_domain(raw, meta):
    raw = np.asarray(raw, dtype=np.float64)
    return np.all(np.isfinite(raw) & (raw >= meta['raw_min']) & (raw <= meta['raw_max']), axis=-1)


def quantize(values, scale, zero):
    rounded = np.floor(np.asarray(values, dtype=np.float64) / scale + 0.5) + zero
    return np.clip(rounded, -128, 127).astype(np.int8), np.any(
        (rounded < -128) | (rounded > 127), axis=-1
    )


def tflite_predictions(path, values):
    import tensorflow as tf

    interpreter = tf.lite.Interpreter(
        model_path=str(path), num_threads=1,
        experimental_op_resolver_type=tf.lite.experimental.OpResolverType.BUILTIN_WITHOUT_DEFAULT_DELEGATES,
    )
    interpreter.allocate_tensors()
    in_tensor = interpreter.get_input_details()[0]
    out_tensor = interpreter.get_output_details()[0]
    encoded, clipped = values, np.zeros(len(values), dtype=bool)
    is_int8 = in_tensor['dtype'] == np.int8
    if is_int8:
        encoded, clipped = quantize(values, *in_tensor['quantization'])
    outputs = np.empty(len(values), dtype=out_tensor['dtype'])
    for index, row in enumerate(encoded):
        interpreter.set_tensor(in_tensor['index'], row.reshape(1, 3))
        interpreter.invoke()
        outputs[index] = interpreter.get_tensor(out_tensor['index'])[0, 0]
    normalized = outputs.astype(np.float64)
    if is_int8:
        scale, zero = out_tensor['quantization']
        normalized = (normalized - zero) * scale
    return np.maximum(0, normalized), clipped, encoded, outputs
