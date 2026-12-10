"""Publish notebook outputs together and restore previous files on write errors."""
import hashlib
from pathlib import Path
import re
import shutil
from tempfile import TemporaryDirectory

from common import ROOT, sha256, write_json


def firmware(model, dest, on, off):
    dest.mkdir(parents=True, exist_ok=True)
    raw = model.read_bytes()
    lines = [', '.join(f'0x{b:02x}' for b in raw[i:i+16]) for i in range(0, len(raw), 16)]
    header = dest / 'suncheck_light_model.h'
    header.write_text('#pragma once\n#include <stdint.h>\nalignas(16) const uint8_t suncheck_light_model[] = {\n'
                      + ',\n'.join(lines) + '\n};\n')
    assert bytes(int(x, 16) for x in re.findall(r'0x([0-9a-f]{2})', header.read_text())) == raw
    templates = ROOT / 'ml/firmware'
    shutil.copyfile(templates / 'SunCheckLight.ino.in', dest / 'SunCheckLight.ino')
    shutil.copyfile(templates / 'panel_monitor.h.in', dest / 'panel_monitor.h')
    state = (templates / 'light_state.h.in').read_text().replace('@ON@', str(on)).replace('@OFF@', str(off))
    (dest / 'light_state.h').write_text(state)


def publish(entries, staging):
    files = [(p, target / p.relative_to(source)) for source, target in entries
             for p in sorted(source.rglob('*')) if p.is_file()]
    manifest = {dst.relative_to(ROOT).as_posix(): sha256(src) for src, dst in files}
    write_json(staging / 'manifest.json', manifest)
    files.append((staging / 'manifest.json', ROOT / 'reports/notebook_manifest.json'))
    with TemporaryDirectory(dir=staging) as tmp:
        changed = []
        try:
            for index, (src, dst) in enumerate(files):
                dst.parent.mkdir(parents=True, exist_ok=True)
                backup = Path(tmp) / str(index) if dst.exists() else None
                if backup:
                    shutil.copyfile(dst, backup)
                changed.append((dst, backup))
                candidate = Path(tmp) / 'next'
                shutil.copyfile(src, candidate)
                candidate.replace(dst)
        except BaseException:
            for dst, backup in reversed(changed):
                if backup:
                    backup.replace(dst)
                else:
                    dst.unlink(missing_ok=True)
            raise
