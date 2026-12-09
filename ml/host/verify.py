"""Build Chirale_TensorFLowLite 2.0.0 with GCC and run the notebook fixtures."""
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[2]
library = Path(sys.argv[1]).resolve()
assert 'version=2.0.0' in (library/'library.properties').read_text()
src = library/'src'
build = root/'.cache/host-v4'
build.mkdir(exist_ok=True, parents=True)
patterns = [
    'tensorflow/lite/core/api/*.cpp','tensorflow/lite/core/c/common.cpp',
    'tensorflow/lite/kernels/internal/*.cpp','tensorflow/lite/kernels/kernel_util.cpp',
    'tensorflow/lite/schema/schema_utils.cpp','tensorflow/lite/micro/arena_allocator/*.cpp',
    'tensorflow/lite/micro/memory_planner/*.cpp','tensorflow/lite/micro/tflite_bridge/*.cpp',
    'tensorflow/lite/micro/flatbuffer_utils.cpp','tensorflow/lite/micro/memory_helpers.cpp',
    'tensorflow/lite/micro/micro_*.cpp','tensorflow/lite/micro/kernels/kernel_util.cpp',
    'tensorflow/lite/micro/kernels/fully_connected_common.cpp','tensorflow/lite/micro/kernels/cmsis_nn/fully_connected.cpp',
    'third_party/cmsis_nn/Source/FullyConnectedFunctions/*.c','third_party/cmsis_nn/Source/NNSupportFunctions/*.c',
    'third_party/cmsis_nn/Source/ConvolutionFunctions/*.c',
]
sources = sorted({p for pat in patterns for p in src.glob(pat) if p.stem != 'micro_time'})
sources.append(root/'ml/host/parity.cpp')
flags = ['-Os','-DNDEBUG','-DTF_LITE_STRIP_ERROR_STRINGS','-ffunction-sections','-fdata-sections',
         '-I'+str(src),'-I'+str(root/'SunCheckLight'),'-I'+str(src/'third_party/cmsis_nn/Include'),
         '-I'+str(src/'third_party/flatbuffers/include'),'-I'+str(src/'third_party/gemmlowp')]
def compile_file(path):
    c = path.suffix == '.c'
    obj = build/(path.stem + '-' + hashlib.sha256((str(path)+str(flags)).encode()).hexdigest()[:8] + '.o')
    if obj.exists() and obj.stat().st_mtime > max(path.stat().st_mtime,(root/'SunCheckLight/light_state.h').stat().st_mtime,(root/'SunCheckLight/suncheck_light_model.h').stat().st_mtime):
        return obj
    mode = ['gcc','-std=c99'] if c else ['g++','-std=c++17','-fno-rtti','-fno-exceptions']
    if path.name == 'fully_connected.cpp':
        mode.append('-DARDUINO')
    subprocess.run([*mode,*flags,'-c',str(path),'-o',str(obj)],check=True)
    return obj
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as workers:
    objects=list(workers.map(compile_file,sources))
exe=build/('parity.exe' if os.name=='nt' else 'parity')
subprocess.run(['g++','-Wl,--gc-sections',*map(str,objects),'-o',str(exe)],check=True)
meta=json.loads((root/'android/app/src/main/assets/suncheck/light.json').read_text())
fixtures=''.join(f"{v['lux'] if v['lux'] is not None else -1} {v.get('input',0)} {v.get('output',0)} {int(v['on'])}\n" for v in meta['vectors'])
result=subprocess.run([str(exe)],input=fixtures,text=True,capture_output=True,check=True)
print('Chirale_TensorFLowLite 2.0.0',meta['sha256'],result.stdout.strip())
