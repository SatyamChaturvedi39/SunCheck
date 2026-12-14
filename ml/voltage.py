"""Train, quantize and replay the short-horizon voltage monitor. No field data implied."""
import hashlib
import json
from pathlib import Path
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT/'android/app/src/main/assets/suncheck'
N = 8
# One signed input step = 1/256 of the current reference voltage.
def codes(history, base):
    return [max(-128, min(127, ((v-base)*512 + base)//(2*base))) for v in history]


def windows(seed, n):
    """Independent synthetic near-baseline ramps with drift and short measurement glitches."""
    rng = np.random.default_rng(seed)
    t = np.arange(-N, 1)
    clean = rng.uniform(-50, 50, (n, 1)) + rng.normal(0, 1.3, (n, 1))*t
    clean += rng.normal(0, .05, (n, 1))*t**2
    noise = rng.normal(0, 1.7, (n, N))
    noise += (rng.random((n, N)) < .04)*rng.normal(0, 7, (n, N))
    return np.rint(clean[:, :N]+noise).clip(-128,127).astype('int8'), clean[:, N]


def train(x, y):
    import tensorflow as tf
    # Fit a bias-free linear layer. Zero deviation should predict zero deviation.
    weights = np.linalg.lstsq(x.astype('float64'), y, rcond=None)[0].astype('float32')
    model = tf.keras.Sequential([tf.keras.Input(shape=(N,), batch_size=1),
                                 tf.keras.layers.Dense(1, use_bias=False)])
    model.set_weights([weights[:, None]])
    cv = tf.lite.TFLiteConverter.from_keras_model(model)
    cv.optimizations = [tf.lite.Optimize.DEFAULT]
    calibration = np.vstack([x[:512], [-128]*N, [127]*N]).astype('float32')
    cv.representative_dataset = lambda: ([r[None, :]] for r in calibration)
    cv.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
    cv.inference_input_type = cv.inference_output_type = tf.int8
    return cv.convert(), weights


def predictor(buf):
    import tensorflow as tf
    model = tf.lite.Interpreter(model_content=buf, num_threads=1)
    model.allocate_tensors()
    inp, out = model.get_input_details()[0], model.get_output_details()[0]
    assert inp['quantization'] == (1., 0) and inp['dtype'] == out['dtype'] == np.int8
    assert list(inp['shape']) == [1, N] and list(out['shape']) == [1, 1]
    scale, zero = out['quantization']
    def predict(row):
        model.set_tensor(inp['index'], np.array([row], 'int8'))
        model.invoke()
        value = int(model.get_tensor(out['index'])[0, 0])
        return value, (value-zero)*scale
    return predict


class Monitor:
    """Reference for both targets. Hold a suspect window until two good readings."""
    def __init__(self, predict):
        self.predict = predict
        self.history = []
        self.base = self.direction = self.streak = self.good = self.alert = 0

    def step(self, mv):
        if mv < 0 or mv > 26000:
            self.__init__(self.predict)
            return 'Sensor error', 0, 0
        if not self.base:
            if mv < 500:
                self.history.clear()
                return 'Need light', 0, 0
            self.history = (self.history + [mv])[-N:]
            if len(self.history) < N or (max(self.history)-min(self.history))*20 > min(self.history):
                return 'Calibrating', 0, 0
            self.base = (sum(self.history)+4)//8
            return 'Ready', 0, 0
        q, deviation = self.predict(codes(self.history, self.base))
        expected = int(self.base*(1+deviation/256)+.5)
        delta = mv-expected
        direction = (1 if delta > 0 else -1) if abs(delta)*10 >= expected else 0
        if direction:
            self.good = 0
            self.streak = min(3, self.streak+1) if direction == self.direction else 1
            if self.streak >= 3:
                self.alert = direction
        else:
            self.streak = 0
            if self.alert:
                self.good = self.good+1 if abs(delta)*20 <= expected else 0
                if self.good >= 2:
                    self.alert = self.good = 0
            if not self.alert:
                self.history = self.history[1:]+[mv]
                # Recenter after slow changes. No adaptation from flagged values.
                if abs(mv-self.base)*5 > self.base:
                    self.base = max(500, (sum(self.history)+4)//8)
        self.direction = direction
        if self.alert:
            state = 'Recovering' if self.good else ('Inspect low' if self.alert < 0 else 'Inspect high')
        else:
            state = ('Watch low' if direction < 0 else 'Watch high') if direction else 'Normal'
        return state, expected, q


def generate():
    x, y = windows(524, 16000)
    buf, w = train(x, y)
    predict = predictor(buf)
    test, target = windows(525, 4000)
    def mae(pred):
        return round(float(np.abs(target-pred).mean())*100/256, 4)
    metrics = dict(training='Synthetic voltage ramps only. No field accuracy claim.',
                   train_windows=len(x), test_windows=len(test), weights=w.tolist(),
                   bytes=len(buf), sha256=hashlib.sha256(buf).hexdigest(),
                   mae_percent_of_reference=dict(int8=mae([predict(r)[1] for r in test]),
                       fp32=mae(test@w), last_sample=mae(test[:, -1]), mean8=mae(test.mean(1))))
    print(json.dumps(metrics,indent=2))
    sequence = [-1,0,200,800,5200]+[5000,5004,4996,5008,4992,5004,5000,5000]+[
        5000,4900,4800,4740,4700,2780,2600,2520,0,4680,4680,6000,6000,6000,4700,4700,-1]
    sequence += [5000]*8+[4500,4500,4500,5250,5250,5500,5500,5500,5000,5000,26001]
    monitor = Monitor(predict)
    rows = [[mv, *monitor.step(mv)] for mv in sequence]
    assert {'Inspect high','Inspect low','Recovering','Normal'} <= {r[1] for r in rows}
    for root in [ASSETS,ROOT/'artifacts',ROOT/'dist/ETE']:
        root.mkdir(parents=True,exist_ok=True)
        (root/'voltage_int8.tflite').write_bytes(buf)
    (ASSETS/'voltage.json').write_text(json.dumps(dict(**metrics, golden=rows),indent=2)+'\n')
    (ROOT/'reports/voltage.json').write_text(json.dumps(dict(**metrics,golden=rows),indent=2)+'\n')
    header = '#pragma once\n#include <stdint.h>\n// Generated by ml/voltage.py. '+metrics['sha256']+'\n'
    header += 'alignas(16) const uint8_t voltageModel[] = {\n'
    header += '\n'.join('  '+', '.join(f'0x{b:02x}' for b in buf[i:i+16])+',' for i in range(0,len(buf),16))
    (ROOT/'SunCheckVoltage/voltage_model.h').write_text(header+'\n};\n')


if __name__ == '__main__':
    generate()
