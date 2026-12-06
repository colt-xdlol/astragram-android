import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile

apk=Path(sys.argv[1]);sdk=Path(sys.argv[2])
readelf=sdk/'ndk/21.4.7075529/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf'
with zipfile.ZipFile(apk) as archive,tempfile.TemporaryDirectory() as temporary:
    assert archive.testzip() is None
    libraries=[name for name in archive.namelist() if name.startswith('lib/') and name.endswith('.so')]
    abis={name.split('/')[1] for name in libraries}
    assert {'arm64-v8a','armeabi-v7a','x86','x86_64'} <= abis, abis
    for name in libraries:
        if '/arm64-v8a/' not in name and '/x86_64/' not in name: continue
        target=Path(temporary)/Path(name).name
        target.write_bytes(archive.read(name))
        output=subprocess.check_output([str(readelf),'-lW',str(target)],text=True)
        loads=[line.split()[-1] for line in output.splitlines() if line.strip().startswith('LOAD ')]
        assert loads and all(int(value,16)>=16384 for value in loads), f'16 KB ELF page alignment missing: {name}: {loads}'
    print('Verified APK archive, 4 ABIs and 16 KB ELF LOAD alignment for 64-bit libraries')

import json
config = json.loads((Path(__file__).resolve().parents[1] / 'TMessagesProj_App/google-services.json').read_text())
with zipfile.ZipFile(apk) as archive:
    resources = archive.read('resources.arsc')
    for value in (config['project_info']['project_id'], config['project_info']['project_number'], config['client'][0]['client_info']['mobilesdk_app_id']):
        assert value.encode('utf-8') in resources or value.encode('utf-16le') in resources, 'Firebase configuration was not packaged: ' + value
print('Verified packaged AstraGram Firebase configuration')

with zipfile.ZipFile(apk) as archive:
    dex = [archive.read(name) for name in archive.namelist() if re.fullmatch(r'classes[0-9]*\.dex', name)]
    assert dex and any(b'Lorg/telegram/ui/NewsActivity;' in data for data in dex), 'Original News screen missing from APK'
print('Verified original News screen is packaged in the APK')
