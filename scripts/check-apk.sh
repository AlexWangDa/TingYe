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
import re, sys

apk, aapt, project = map(Path, sys.argv[1:])
def check(ok, message):
    if not ok:
        raise SystemExit(message)
info = check_output([aapt, 'dump', 'badging', apk], text=True)
for item in ["package: name='cn.tingye.wakeup'", "sdkVersion:'26'",
             "targetSdkVersion:'36'", "application-label:'听夜'",
             "versionCode='2'", "versionName='1.1.0'"]:
    check(item in info, '缺少发布标记 ' + item)
check('application-debuggable' not in info, '发布包允许调试')
permissions = set(re.findall(r"uses-permission[^:]*: name='([^']+)'", info))
needed = {'android.permission.' + p for p in (
    'RECORD_AUDIO', 'POST_NOTIFICATIONS', 'FOREGROUND_SERVICE',
    'FOREGROUND_SERVICE_MICROPHONE', 'FOREGROUND_SERVICE_MEDIA_PLAYBACK',
    'WAKE_LOCK', 'VIBRATE', 'SCHEDULE_EXACT_ALARM', 'RECEIVE_BOOT_COMPLETED')}
check(needed == permissions, '请检查权限变化 ' + repr(needed ^ permissions))
with ZipFile(apk) as z:
    check(z.testzip() is None, '安装包文件损坏')
    for name in ('assets/NotoSerifSC-SemiBold.ttf','assets/OFL.txt'):
        check(z.read(name) == (project / 'app/src/main' / name).read_bytes(),
              '内置字形或授权说明不一致 ' + name)
    audio = [e for e in z.infolist() if e.filename.endswith('.ogg')]
    check(len(audio) == 12, '内置铃声数量不符')
    check(all(e.compress_type == 0 for e in audio), '铃声需支持 openRawResourceFd')
    bundled = Counter(sha256(z.read(e)).digest() for e in audio)
    raw = project / 'app/src/main/res/raw'
    sources = Counter(sha256(f.read_bytes()).digest() for f in raw.glob('*.ogg'))
    check(bundled == sources and len(sources) == 12, '安装包和源码的铃声不一致')
print('发布包签名、对齐、应用信息、权限和 12 段音频全部通过检查。')
print('SHA-256', sha256(apk.read_bytes()).hexdigest())
PY
