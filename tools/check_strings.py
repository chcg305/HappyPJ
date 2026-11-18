#!/usr/bin/env python3
"""번역 리소스를 원문과 비교한다. Gradle이나 외부 패키지는 사용하지 않는다."""
from pathlib import Path
from collections import Counter
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
FILES = ('strings.xml', 'strings_delay.xml', 'strings_doc.xml', 'strings_limits.xml')
LANGS = ('en', 'ja', 'zh-rCN', 'vi', 'in', 'es', 'it', 'de', 'ru', 'kk', 'mn', 'uz', 'ne', 'my')
PLACEHOLDER = re.compile(r'%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?(?:[tT][a-zA-Z]|[a-zA-Z%])')
SYMBOLS = re.compile('[▾▴♚✎＋·←→✓✕○●−×÷ⓘ›🔒👤👑]')

def read(path):
    return [e for e in ET.parse(path).getroot() if e.tag == 'string' and e.get('translatable') != 'false']

def check(lang):
    errors = []
    count = 0
    for filename in FILES:
        src = read(ROOT / 'app/src/main/res/values' / filename)
        path = ROOT / f'app/src/main/res/values-{lang}' / filename
        try:
            dst = read(path)
        except (ET.ParseError, OSError) as e:
            errors.append(f'{path}: {e}')
            continue
        names = [e.get('name') for e in dst]
        if names != [e.get('name') for e in src]:
            errors.append(f'{path}: 키/개수/순서 불일치')
        if len(names) != len(set(names)):
            errors.append(f'{path}: 중복 키')
        all_elements = ET.parse(path).getroot()
        if any(e.get('translatable') == 'false' for e in all_elements):
            errors.append(f'{path}: 번역 제외 항목 포함')
        target = {e.get('name'): e.text or '' for e in dst}
        for e in src:
            key, original = e.get('name'), e.text or ''
            if key not in target:
                continue
            value = target[key]
            prefix = f'{lang}/{filename}:{key}'
            if Counter(PLACEHOLDER.findall(original)) != Counter(PLACEHOLDER.findall(value)):
                errors.append(prefix + ': 자리표시자 불일치')
            if original.count(r'\n') != value.count(r'\n'):
                errors.append(prefix + ': 줄바꿈 불일치')
            if Counter(SYMBOLS.findall(original)) != Counter(SYMBOLS.findall(value)):
                errors.append(prefix + ': 기호 불일치')
            if re.search(r"(?<!\\)(?:\\\\)*['\"]", value):
                errors.append(prefix + ': 이스케이프 안 된 따옴표')
            if re.search(r'ZXQ|QXZ', value):
                errors.append(prefix + ': 임시 토큰 잔존')
        count += len(dst)
    for error in errors:
        print(error)
    print(f'{lang}: {count}개, 오류 {len(errors)}')
    return len(errors)

if __name__ == '__main__':
    langs = sys.argv[1:] or LANGS
    if any(lang not in LANGS for lang in langs):
        sys.exit('지원 언어: ' + ', '.join(LANGS))
    sys.exit(1 if sum(check(lang) for lang in langs) else 0)
