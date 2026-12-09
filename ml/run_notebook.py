"""Execute SunCheck's plain Python notebook cells in order with the pinned interpreter."""
import json
from pathlib import Path

if __name__ == '__main__':
    path = Path(__file__).resolve().parents[1] / 'SunCheck_TinyML.ipynb'
    scope = {'__name__': '__main__'}
    for index, cell in enumerate(json.loads(path.read_text(encoding='utf-8'))['cells']):
        if cell['cell_type'] == 'code':
            print(f'Executing notebook cell {index}', flush=True)
            exec(compile(''.join(cell['source']), f'{path.name}:cell-{index}', 'exec'), scope)
