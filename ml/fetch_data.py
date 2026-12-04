import argparse
import shutil
from pathlib import Path
from urllib.request import Request, urlopen
from zipfile import ZipFile

from common import ROOT
from prepare_data import GENERATION, WEATHER

URL = 'https://www.kaggle.com/api/v1/datasets/download/anikannal/solar-power-generation-data?datasetVersionNumber=1'


def download(folder):
    if all((folder / name).is_file() for name in (GENERATION, WEATHER)):
        print('Both Plant 1 CSVs are already present.')
        return
    folder.mkdir(parents=True, exist_ok=True)
    archive = folder / 'kaggle.zip'
    if not archive.is_file():
        staging = folder / 'kaggle.zip.part'
        try:
            with urlopen(Request(URL, headers={'User-Agent': 'SunCheck-Edge/1.0'}), timeout=60) as response:
                with staging.open('wb') as destination:
                    shutil.copyfileobj(response, destination)
            with ZipFile(staging) as received:
                if not {GENERATION, WEATHER}.issubset(received.namelist()):
                    raise ValueError('Kaggle returned an unexpected archive; supply the original CSVs manually.')
            staging.replace(archive)
        finally:
            staging.unlink(missing_ok=True)
    with ZipFile(archive) as bundle:
        for name in (GENERATION, WEATHER):
            if not (folder / name).exists():
                temporary = folder / (name + '.part')
                try:
                    with bundle.open(name) as source, temporary.open('wb') as destination:
                        shutil.copyfileobj(source, destination)
                    temporary.replace(folder / name)
                finally:
                    temporary.unlink(missing_ok=True)
    print(f'Original Plant 1 CSVs are in {folder}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description='Acquire public Kaggle Plant 1 training data')
    parser.add_argument('--out-dir', type=Path, default=ROOT / 'data/raw')
    download(parser.parse_args().out_dir)
