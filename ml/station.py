"""Acquire the pinned public SRRL station days, keeping original responses local."""
import hashlib
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.request import Request, urlopen

from common import ROOT

DAYS = [f'2024{month:02d}{day:02d}' for month in (1, 4, 7, 10) for day in (5, 6, 7)]
BASE = 'https://midcdmz.nlr.gov/apps/data_api.pl?site=BMS'
LUX = 'Global Photometric LI-210 [klux]'
GHI = 'Global CMP22 (vent/cor) [W/m^2]'


def acquire():
    folder = ROOT / 'data' / 'srrl'
    folder.mkdir(parents=True, exist_ok=True)

    def day_file(day):
        path = folder / (day + '.csv')
        if not path.exists():
            url = f'{BASE}&begin={day}&end={day}'
            request = Request(url, headers={'User-Agent': 'SunCheck-Research/4'})
            with urlopen(request, timeout=120) as response:
                data = response.read()
            header = data.splitlines()[0].decode()
            if LUX not in header or GHI not in header or len(data.splitlines()) < 1200:
                raise ValueError(f'Incomplete station data for {day}')
            temp = path.with_suffix('.part')
            temp.write_bytes(data)
            temp.replace(path)
        return path

    files = list(ThreadPoolExecutor(3).map(day_file, DAYS))
    manifest = Path(__file__).with_name('srrl_hashes.txt')
    hashes = ''.join(f'{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.name}\n' for p in files)
    if manifest.exists() and manifest.read_text() != hashes:
        raise ValueError('SRRL source hash changed. Review the source before retraining.')
    return files, hashes


if __name__ == '__main__':
    print(acquire()[1])
