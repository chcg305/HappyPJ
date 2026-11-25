#!/usr/bin/env python3
"""고른 1024 아이콘 그림 한 장으로 안드로이드 런처 아이콘 · 원스토어 아이콘 · 그래픽 이미지를 만든다 (11/26).

쓰는 법: python3 make_icons.py <고른 아이콘.png> <app/src/main/res 폴더> <스토어등록물 폴더>

- 적응형 아이콘(안드로이드 8 이상)은 배경 층 하나에 그림을 넣는다. 층은 108dp 이고 실제로 보이는 곳은
  가운데 72dp 이므로, 그림을 72dp 크기로 가운데에 두고 바깥 18dp 는 같은 그림을 크게 깔아 메운다.
  이렇게 해야 원형 · 둥근 사각형 어느 모양으로 잘려도 그림이 원래 비율 그대로 보인다.
- 안드로이드 7(minSdk 24) 은 적응형을 못 쓰므로 둥근 사각형 · 원 모양 PNG 를 크기별로 둔다.
- 색은 그림에 박혀 있어 어두운 화면에서 뒤집히지 않는다(예전 체크는 on_primary 를 따라 뒤집힐 수 있었다).
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

DENSITY = {'mdpi': 1.0, 'hdpi': 1.5, 'xhdpi': 2.0, 'xxhdpi': 3.0, 'xxxhdpi': 4.0}
FONT_DIR = os.path.expanduser('~/Library/Fonts')


def rounded_mask(size, radius_ratio, margin_ratio):
    m = Image.new('L', (size, size), 0)
    pad = round(size * margin_ratio)
    ImageDraw.Draw(m).rounded_rectangle([pad, pad, size - 1 - pad, size - 1 - pad],
                                        radius=round(size * radius_ratio), fill=255)
    return m, pad


def circle_mask(size, margin_ratio):
    m = Image.new('L', (size, size), 0)
    pad = round(size * margin_ratio)
    ImageDraw.Draw(m).ellipse([pad, pad, size - 1 - pad, size - 1 - pad], fill=255)
    return m, pad


def shaped(art, size, mask_fn):
    """옛 기기용: 그림을 모양 안에 꽉 채우고 모양 밖은 투명하게."""
    mask, pad = mask_fn(size)
    inner = art.resize((size - 2 * pad, size - 2 * pad), Image.LANCZOS)
    out = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    out.paste(inner, (pad, pad))
    out.putalpha(mask)
    return out


def adaptive_layer(art, size):
    """108dp 층: 가운데 72dp 에 그림 전체, 바깥은 같은 그림을 크게 깔아 메운다."""
    out = art.resize((size, size), Image.LANCZOS).convert('RGBA')
    inner = round(size * 72 / 108)
    off = (size - inner) // 2
    out.paste(art.resize((inner, inner), Image.LANCZOS).convert('RGBA'), (off, off))
    return out


def graphic(art, path):
    """원스토어 그래픽 1024x578: 예전 판과 같은 배치에 새 아이콘만 바꿔 넣는다."""
    w, h = 1024, 578
    top, bottom = (0x4B, 0x5C, 0xF2), (0x2F, 0x3B, 0xC2)
    g = Image.new('RGB', (w, h))
    px = g.load()
    for y in range(h):
        t = y / (h - 1)
        c = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = c
    icon = shaped(art.convert('RGBA'), 176, lambda s: rounded_mask(s, 0.23, 0.0))
    g.paste(icon, (222, 201), icon)
    # 아이콘도 파란 바탕이라 그래픽의 파란 배경에 묻힌다. 옅은 흰 테두리로 둘레를 살린다.
    ring = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(ring).rounded_rectangle([220, 199, 399, 378], radius=42, outline=(255, 255, 255, 110), width=3)
    g = Image.alpha_composite(g.convert('RGBA'), ring).convert('RGB')
    d = ImageDraw.Draw(g)
    bold = ImageFont.truetype(os.path.join(FONT_DIR, 'NotoSansKR-Bold.ttf'), 62)
    reg = ImageFont.truetype(os.path.join(FONT_DIR, 'NotoSansKR-Regular.ttf'), 30)
    small = ImageFont.truetype(os.path.join(FONT_DIR, 'NotoSansKR-Regular.ttf'), 20)
    d.text((442, 214), '해피 프로젝트', font=bold, fill=(255, 255, 255))
    d.text((444, 292), '흩어진 팀플을 한 앱에', font=reg, fill=(255, 255, 255))
    d.text((444, 342), '대화 · 할 일 나누기 · 문서 · 일정', font=small, fill=(0xC9, 0xCE, 0xFF))
    g.save(path, optimize=True)


def main(src, res, store):
    art = Image.open(src).convert('RGB')
    if art.size[0] != art.size[1]:
        sys.exit('정사각형 그림이 아니에요: %s' % (art.size,))
    for name, k in DENSITY.items():
        folder = os.path.join(res, 'mipmap-' + name)
        os.makedirs(folder, exist_ok=True)
        legacy = round(48 * k)
        shaped(art, legacy, lambda s: rounded_mask(s, 0.22, 2 / 48)).save(os.path.join(folder, 'ic_launcher.png'), optimize=True)
        shaped(art, legacy, lambda s: circle_mask(s, 2 / 48)).save(os.path.join(folder, 'ic_launcher_round.png'), optimize=True)
        adaptive_layer(art, round(108 * k)).save(os.path.join(folder, 'ic_launcher_art.png'), optimize=True)
    art.resize((512, 512), Image.LANCZOS).save(os.path.join(store, '아이콘_512.png'), optimize=True)
    graphic(art, os.path.join(store, '그래픽_1024x578.png'))
    print('만들었어요: 크기별 런처 아이콘 15개, 아이콘_512.png, 그래픽_1024x578.png')


if __name__ == '__main__':
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
