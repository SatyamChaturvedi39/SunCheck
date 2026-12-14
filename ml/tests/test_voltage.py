import json
import re
from hashlib import sha256
from voltage import ROOT, ASSETS, codes, predictor, Monitor


def test_int8_voltage_golden():
    report = json.loads((ROOT/'reports/voltage.json').read_text())
    buf = (ASSETS/'voltage_int8.tflite').read_bytes()
    assert sha256(buf).hexdigest() == report['sha256']
    assert report == json.loads((ASSETS/'voltage.json').read_text())
    assert buf == bytes(int(h,16) for h in re.findall(r'0x([a-f0-9]{2})',
                        (ROOT/'SunCheckVoltage/voltage_model.h').read_text()))
    assert codes([0, 511, 513, 1300], 512) == [-128, 0, 1, 127]
    m = Monitor(predictor(buf))
    for v, *expected in report['golden']:
        assert list(m.step(v)) == expected


def test_freeze_direction_and_recovery():
    m = Monitor(lambda _: (0, 0.))
    def states(values):
        return [m.step(v)[0] for v in values]
    assert states([500, 4500]*8) == ['Calibrating']*16
    assert states([5000]*8)[-1] == 'Ready'
    assert states([4500, 5500, 4500, 0, 0]) == [
        'Watch low','Watch high','Watch low','Watch low','Inspect low']
    assert m.history == [5000]*8
    assert states([4749, 4750, 4749, 5000, 5000]) == [
        'Inspect low','Recovering','Inspect low','Recovering','Normal']
    assert states([5500]*3)[-1] == 'Inspect high'
    assert states([-1,0,5100]) == ['Sensor error','Need light','Calibrating']
