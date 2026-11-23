#!/usr/bin/env python3
"""약관 · 개인정보처리방침을 인터넷에 올릴 HTML 로 만든다 (11/23 출시 준비).

앱 안의 본문(app/src/main/res/raw/legal_*.txt)이 정본이다. 본문이나 문의 메일을 고치면 이 스크립트를 다시 돌려
공개 저장소(상준님 GitHub 의 happyproject-policy)에 올린다 — 앱과 인터넷의 내용이 달라지지 않게.

쓰는 법:  python3 tools/build_policy_site.py <내보낼 폴더>
"""
import html, os, re, sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, 'app', 'src', 'main', 'res')
PAGES = [('legal_privacy', 'privacy.html', '개인정보처리방침'),
         ('legal_terms', 'terms.html', '이용약관'),
         ('legal_licenses', 'licenses.html', '오픈소스 라이선스')]
CSS = """body{font-family:-apple-system,'Apple SD Gothic Neo','Noto Sans KR',sans-serif;line-height:1.7;color:#191B1F;
background:#F4F5FB;margin:0}main{max-width:720px;margin:0 auto;padding:24px 16px 64px;background:#fff;min-height:100vh}
h1{font-size:24px;margin:8px 0 16px}h2{font-size:17px;margin:28px 0 8px}p{margin:8px 0;white-space:pre-wrap}
li{margin:4px 0}a{color:#4B5CF2}nav{font-size:14px;margin-bottom:8px}nav a{margin-right:12px}
@media(prefers-color-scheme:dark){body{background:#111318;color:#F0F1F6}main{background:#1C1F27}a{color:#A8B1FF}}"""


def values():
    out = {}
    for e in ET.parse(os.path.join(RES, 'values', 'strings_legal.xml')).getroot():
        out[e.get('name')] = e.text or ''
    return out


def render(text, title):
    parts, items = [], []

    def flush():
        if items:
            parts.append('<ul>' + ''.join('<li>%s</li>' % i for i in items) + '</ul>')
            items.clear()

    for line in text.split('\n'):
        esc = re.sub(r'(https?://[^\s<]+)', r'<a href="\1">\1</a>', html.escape(line))
        if line.startswith('# '):
            flush(); parts.append('<h2>%s</h2>' % html.escape(line[2:]))
        elif line.startswith('- '):
            items.append(esc[2:])
        elif line.strip():
            flush(); parts.append('<p>%s</p>' % esc)
        else:
            flush()
    flush()
    nav = ''.join('<a href="%s">%s</a>' % (f, t) for _, f, t in PAGES)
    return ('<!doctype html><html lang="ko"><head><meta charset="utf-8">'
            '<meta name="viewport" content="width=device-width,initial-scale=1">'
            '<title>해피 프로젝트 %s</title><style>%s</style></head><body><main><nav>%s</nav><h1>%s</h1>%s'
            '</main></body></html>' % (title, CSS, nav, title, ''.join(parts)))


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    v = values()
    if 'example.invalid' in v.get('legal_contact_email', ''):
        sys.exit('문의 메일이 아직 자리표시예요. strings_legal.xml 의 legal_contact_email 을 먼저 고치세요.')
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    for raw, name, title in PAGES:
        with open(os.path.join(RES, 'raw', raw + '.txt'), encoding='utf-8') as f:
            text = f.read()
        for token, key in (('{OPERATOR}', 'legal_operator'), ('{CONTACT_EMAIL}', 'legal_contact_email'),
                           ('{EFFECTIVE_DATE}', 'legal_effective_date')):
            text = text.replace(token, v[key])
        with open(os.path.join(out, name), 'w', encoding='utf-8') as f:
            f.write(render(text, title))
    with open(os.path.join(out, 'index.html'), 'w', encoding='utf-8') as f:
        f.write(render('해피 프로젝트의 약관과 방침입니다.\n\n' + '\n'.join('- %s: %s' % (t, n) for _, n, t in PAGES), '해피 프로젝트'))
    print('만들었어요:', out)


if __name__ == '__main__':
    main()
