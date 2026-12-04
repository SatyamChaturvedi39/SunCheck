from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
import pandas as pd

from common import FEATURES, SEED, paths, read_json, sha256, standardize, tflite_predictions, write_json


def representative_rows(raw, limit=256):
    rng = np.random.default_rng(SEED)
    chosen = set(raw.argmin(axis=0)) | set(raw.argmax(axis=0))
    bins = np.array_split(np.argsort(raw[:, 0], kind='stable'), 16)
    quota = (limit - len(chosen)) // len(bins)
    for group in bins:
        eligible = sorted(set(group) - chosen)
        chosen.update(rng.choice(eligible, size=min(len(eligible), quota), replace=False))
    remaining = sorted(set(range(len(raw))) - chosen)
    chosen.update(rng.choice(remaining, size=min(len(remaining), limit - len(chosen)), replace=False))
    return raw[sorted(chosen)]


def inspect(path, integer):
    import tensorflow as tf
    from tensorflow.lite.python import schema_py_generated as schema

    model = schema.Model.GetRootAsModel(path.read_bytes())
    graph = model.Subgraphs(0)
    types = {graph.Tensors(i).Type() for i in range(graph.TensorsLength())}
    operators = [model.OperatorCodes(graph.Operators(i).OpcodeIndex()).BuiltinCode()
                 for i in range(graph.OperatorsLength())]
    if integer:
        assert types <= {schema.TensorType.INT8, schema.TensorType.INT32}, types
    assert operators and set(operators) <= {schema.BuiltinOperator.FULLY_CONNECTED, schema.BuiltinOperator.RELU}
    assert model.SubgraphsLength() == 1
    interpreter = tf.lite.Interpreter(model_path=str(path), num_threads=1)
    interpreter.allocate_tensors()
    info = {'file': path.name, 'sha256': sha256(path), 'bytes': path.stat().st_size,
            'operators': ['FULLY_CONNECTED' if code == schema.BuiltinOperator.FULLY_CONNECTED else 'RELU'
                          for code in operators]}
    for name, detail, shape in [('input', interpreter.get_input_details(), [1, 3]),
                                ('output', interpreter.get_output_details(), [1, 1])]:
        assert len(detail) == 1 and detail[0]['shape'].tolist() == shape
        tensor = detail[0]
        dtype = 'int8' if integer else 'float32'
        assert np.dtype(tensor['dtype']).name == dtype
        scale, zero = tensor['quantization']
        assert not integer or (scale > 0 and -128 <= zero <= 127)
        info[name] = {'shape': shape, 'dtype': dtype, 'scale': float(scale), 'zero_point': int(zero)}
    return info


def export(args):
    import tensorflow as tf

    meta = read_json(args.artifacts_dir / 'preprocessing.json')
    training = read_json(args.artifacts_dir / 'training.json')
    assert training['preprocessing_sha256'] == sha256(args.artifacts_dir / 'preprocessing.json')
    assert training['weights_sha256'] == sha256(args.artifacts_dir / 'solar.keras')
    args.out_dir.mkdir(parents=True, exist_ok=True)
    frames = {}
    for name in ('train', 'validation', 'test'):
        path = args.data_dir / f'{name}.csv'
        assert training['split_hashes'][name] == sha256(path), f'Stale model for {name}'
        frames[name] = pd.read_csv(path, float_precision='round_trip')
    raw_train = frames['train'][FEATURES].to_numpy()
    representative = standardize(representative_rows(raw_train), meta)
    keras = tf.keras.models.load_model(args.artifacts_dir / 'solar.keras', compile=False)
    files = {}
    comparison = {}
    with TemporaryDirectory(dir=args.out_dir) as saved:
        keras.export(saved, input_signature=[tf.TensorSpec(shape=(1, 3), dtype=tf.float32, name='weather')])
        float_path = args.out_dir / 'solar_fp32.tflite'
        float_path.write_bytes(tf.lite.TFLiteConverter.from_saved_model(saved).convert())
        files['fp32'] = inspect(float_path, False)
        validation = frames['validation']
        validation_x = standardize(validation[FEATURES], meta)
        validation_y = validation.actual_dc_power.to_numpy() / meta['p_scale']
        for mode in ('per_channel', 'per_tensor'):
            converter = tf.lite.TFLiteConverter.from_saved_model(saved)
            converter.optimizations = [tf.lite.Optimize.DEFAULT]
            converter.representative_dataset = lambda: ([row.reshape(1, 3)] for row in representative)
            converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
            converter.inference_input_type = tf.int8
            converter.inference_output_type = tf.int8
            converter._experimental_disable_per_channel_quantization_for_dense_layers = mode == 'per_tensor'
            path = Path(saved) / f'{mode}.tflite'
            path.write_bytes(converter.convert())
            inspect(path, True)
            predictions, saturation, _, _ = tflite_predictions(path, validation_x)
            comparison[mode] = {'bytes': path.stat().st_size, 'normalized_mae': float(np.abs(predictions - validation_y).mean()),
                                'saturation_rate': float(saturation.mean())}
        channel, tensor = comparison['per_channel'], comparison['per_tensor']
        choice = 'per_tensor' if (tensor['bytes'] < channel['bytes'] and
                                  tensor['normalized_mae'] <= channel['normalized_mae'] + .002 and
                                  tensor['saturation_rate'] <= channel['saturation_rate']) else 'per_channel'
        int_path = args.out_dir / 'solar_int8.tflite'
        int_path.write_bytes((Path(saved) / f'{choice}.tflite').read_bytes())
        files['int8'] = inspect(int_path, True)

    raw = np.vstack([frame[FEATURES].to_numpy()[np.linspace(0, len(frame) - 1, 12, dtype=int)]
                     for frame in frames.values()])
    x = standardize(raw, meta)
    normalized, clipped, encoded, outputs = tflite_predictions(args.out_dir / 'solar_int8.tflite', x)
    vectors = [{'raw': row.tolist(), 'standardized': features.tolist(), 'input_int8': quantized.tolist(),
                'output_int8': int(byte), 'normalized': float(norm), 'expected': float(norm * meta['p_scale']),
                'clipped': bool(saturated)}
               for row, features, quantized, byte, norm, saturated in zip(raw, x, encoded, outputs, normalized, clipped)]
    write_json(args.out_dir / 'golden_vectors.json', {'schema_version': 1, 'vectors': vectors})
    write_json(args.out_dir / 'models.json', {'models': files, 'representative_rows': len(representative),
               'dense_weight_quantization': choice, 'quantization_validation': comparison,
               'training_sha256': sha256(args.artifacts_dir / 'training.json'),
               'golden_sha256': sha256(args.out_dir / 'golden_vectors.json')})
    print({name: info['bytes'] for name, info in files.items()})
    print(f'Validation selected {choice}: {comparison}')


if __name__ == '__main__':
    export(paths('Export, inspect and compare FP32 and full signed INT8 models').parse_args())
