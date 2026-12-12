from pathlib import Path
import json
import numpy as np

from compare import matrix, warnings


def test_signals_and_counts():
    counts = matrix(np.array([False, False, True]), np.array([True, False, True]))
    assert [counts[k] for k in ('tn', 'fp', 'fn', 'tp')] == [2, 1, 1, 2]
    assert counts['accuracy'] == 2/3
    data = dict(prediction={'int8': np.array([1., 1., .03, 1.])},
                actual=np.array([.929, .931, .0, 1.]), minimum=.1)
    result = warnings(data, (np.arange(4), np.array([.10, .20, .35, .50])), 'int8', .07)
    assert result['fp'] == 1 and result['tp'] == 3
    assert result['abstentions_per_class'] == 1


def test_paired_experiment_preserves_legacy_denominator():
    root = Path(__file__).resolve().parents[2]
    report = json.loads((root / 'reports/comparison.json').read_text())
    assert report['windows'] == 33 and report['pairs'] == 1096
    assert report['inspection']['tp'] == 321
    assert report['models']['qat']['input']['dtype'] == 'int8'
    for item in report['models'].values():
        c = item['warning']
        assert c['tn'] + c['fp'] == c['tp'] + c['fn'] == report['pairs']
        assert np.isclose(c['accuracy'], (c['tn']+c['tp']) / (2*report['pairs']))
        assert c['abstentions_per_class'] == 0
