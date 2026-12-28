#!/usr/bin/env bash
# Validate the signed package and compare packaged sounds to this source tree.
set -euo pipefail
project="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk" ]]; then
  printf '请设置 ANDROID_HOME。\n' >&2
  exit 1
fi
build_tools="$sdk/build-tools/${BUILD_TOOLS_VERSION:-35.0.0}"
apk="${1:-$project/app/build/outputs/apk/release/app-release.apk}"
"$build_tools/apksigner" verify --verbose --print-certs "$apk"
"$build_tools/zipalign" -c 4 "$apk"
python3 - "$apk" "$build_tools/aapt" "$project" <<'PY'
from collections import Counter
from hashlib import sha256
from pathlib import Path
from subprocess import check_output
from zipfile import ZipFile
from xml.etree import ElementTree
import re, sys

apk, aapt, project = map(Path, sys.argv[1:])
def check(ok, message):
    if not ok:
        raise SystemExit(message)
info = check_output([aapt, 'dump', 'badging', apk], text=True)
for item in ["package: name='cn.tingye.wakeup'", "sdkVersion:'26'",
             "targetSdkVersion:'36'", "application-label:'TingYe'", "application-label-zh:'听夜'",
             "versionCode='4'", "versionName='1.3.0'"]:
    check(item in info, '缺少发布标记 ' + item)
check('application-debuggable' not in info, '发布包允许调试')
permissions = set(re.findall(r"uses-permission[^:]*: name='([^']+)'", info))
needed = {'android.permission.' + p for p in (
    'RECORD_AUDIO', 'POST_NOTIFICATIONS', 'FOREGROUND_SERVICE', 'USE_FULL_SCREEN_INTENT',
    'FOREGROUND_SERVICE_MICROPHONE', 'FOREGROUND_SERVICE_MEDIA_PLAYBACK',
    'WAKE_LOCK', 'VIBRATE', 'SCHEDULE_EXACT_ALARM', 'RECEIVE_BOOT_COMPLETED')}
check(needed == permissions, '请检查权限变化 ' + repr(needed ^ permissions))
def resources(folder):
    tree = ElementTree.parse(project / 'app/src/main/res' / folder / 'strings.xml')
    result = {}
    for entry in tree.getroot():
        key = (entry.tag, entry.attrib['name'])
        check(key not in result, '重复的翻译 ' + str(key))
        values = [e.text for e in entry] if len(entry) else [entry.text]
        signatures = [sorted(re.findall(r'%\d+\$[ds]', value)) for value in values]
        check(all(x == signatures[0] for x in signatures), '复数格式不一致 ' + str(key))
        result[key] = signatures[0]
    return result

check(resources('values') == resources('values-zh'), '请检查中英文资源和格式占位符')
with ZipFile(apk) as z:
    check(z.testzip() is None, '安装包文件损坏')
    for name in ('assets/NotoSerifSC-SemiBold.ttf','assets/OFL.txt', 'assets/LICENSE.txt'):
        check(z.read(name) == (project / 'app/src/main' / name).read_bytes(),
              '内置字形或授权说明不一致 ' + name)
    check(z.read('assets/LICENSE.txt') == (project / 'LICENSE').read_bytes(), 'MIT 许可证不一致')
    audio = [e for e in z.infolist() if e.filename.endswith('.ogg')]
    check(len(audio) == 16, '内置铃声数量不符')
    check(all(e.compress_type == 0 for e in audio), '铃声需支持 openRawResourceFd')
    bundled = Counter(sha256(z.read(e)).digest() for e in audio)
    raw = project / 'app/src/main/res/raw'
    sources = Counter(sha256(f.read_bytes()).digest() for f in raw.glob('*.ogg'))
    check(bundled == sources and len(sources) == 16, '安装包和源码的铃声不一致')
print('发布包签名、对齐、应用信息、权限和 16 段音频全部通过检查。')
print('SHA-256', sha256(apk.read_bytes()).hexdigest())
PY
