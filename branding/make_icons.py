"""사용자가 고른 아이콘 원본(흰 배경 + 그림자 위의 둥근 초록 사각형)에서 앱 아이콘 일체를 만든다.

사용: python -I branding/make_icons.py branding/app-icon-source.png <출력 폴더>  (Pillow·numpy 필요)
출력물 배치: icon-*.png·apple-touch-icon.png → frontend/public/icons/, favicon.svg → frontend/public/ 와 frontend/public/landing/,
          kakao-icon-128.png·store-icon-512.png → branding/ (카카오 앱 등록·플레이스토어용)
- rounded-*.png : 둥근 사각형 바깥이 투명 (manifest purpose=any, 화면 로고, 파비콘)
- full-*.png    : 모서리까지 초록으로 채운 정사각형 (아이폰·카카오·플레이스토어 — 각자 모양을 잘라 씀)
- maskable-512  : 안드로이드 원형·물방울 마스크에서도 잘리지 않게 그림을 줄여 가운데 안전 영역에 둠
"""
import base64
import io
import sys
from collections import deque

import numpy as np
from PIL import Image, ImageFilter

src, out = sys.argv[1], sys.argv[2]
im = Image.open(src).convert('RGB')
a = np.asarray(im).astype(np.float32)

# 1) 초록 사각형 범위: 가운데 가로·세로줄에서 초록 픽셀의 처음과 끝
def green(px):
    r, g, b = px[..., 0], px[..., 1], px[..., 2]
    return (g > r + 20) & (g > b + 20)

h, w, _ = a.shape
row = np.where(green(a[h // 2]))[0]
col = np.where(green(a[:, w // 2]))[0]
x0, x1, y0, y1 = row[0], row[-1] + 1, col[0], col[-1] + 1
crop = a[y0:y1, x0:x1]
ch, cw, _ = crop.shape

# 2) 아이콘 모양 마스크: 바깥 모서리에서 "초록이 아닌 픽셀"을 채워 나가 배경(흰 바탕·그림자)을 찾는다.
#    안쪽의 흰 그림(집·사람·지갑)은 초록에 둘러싸여 있어 바깥과 이어지지 않는다
notgreen = ~green(crop)
bg = np.zeros((ch, cw), bool)
q = deque()
for sx, sy in [(0, 0), (cw - 1, 0), (0, ch - 1), (cw - 1, ch - 1)]:
    if notgreen[sy, sx]:
        bg[sy, sx] = True
        q.append((sx, sy))
while q:
    x, y = q.popleft()
    for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
        if 0 <= nx < cw and 0 <= ny < ch and not bg[ny, nx] and notgreen[ny, nx]:
            bg[ny, nx] = True
            q.append((nx, ny))
shape = Image.fromarray(((~bg) * 255).astype(np.uint8))
# 가장자리 1~2px 의 흰빛 번짐을 걷어내고 부드럽게
shape = shape.filter(ImageFilter.MinFilter(5)).filter(ImageFilter.GaussianBlur(1.2))

# 3) 바탕 초록 그라데이션을 평면(r,g,b = c0 + c1·x + c2·y)으로 근사 — 가장자리 띠의 초록 픽셀로 맞춘다
yy, xx = np.mgrid[0:ch, 0:cw]
edge = (np.minimum.reduce([xx, yy, cw - 1 - xx, ch - 1 - yy]) < 70) & green(crop) & ~bg
A = np.stack([np.ones(edge.sum()), xx[edge] / cw, yy[edge] / ch], 1)
coef = np.linalg.lstsq(A, crop[edge], rcond=None)[0]

def plane(size):
    gy, gx = np.mgrid[0:size, 0:size] / size
    p = coef[0] + gx[..., None] * coef[1] + gy[..., None] * coef[2]
    return Image.fromarray(np.clip(p, 0, 255).astype(np.uint8))

S = max(cw, ch)
art = Image.fromarray(crop.astype(np.uint8)).resize((S, S), Image.LANCZOS)
mask = shape.resize((S, S), Image.LANCZOS)

rounded = art.convert('RGBA')
rounded.putalpha(mask)
# 원본 사각형 가장자리에는 밝은 테두리가 있어, 채운 바탕과 섞을 때는 경계를 안쪽으로 들이고 넓게 번지게 한다
blend = shape.filter(ImageFilter.MinFilter(45)).filter(ImageFilter.GaussianBlur(14)).resize((S, S), Image.LANCZOS)
full = plane(S)
full.paste(art, (0, 0), blend)

# 안드로이드 안전 영역(지름 80% 원) 안에 들도록 그림을 줄인다. 바탕은 같은 그라데이션
SCALE = 0.82
maskable = plane(S)
inner = int(S * SCALE)
off = (S - inner) // 2
edge_fade = Image.new('L', (inner, inner), 0)
edge_fade.paste(255, (24, 24, inner - 24, inner - 24))
maskable.paste(full.resize((inner, inner), Image.LANCZOS), (off, off), edge_fade.filter(ImageFilter.GaussianBlur(12)))

def save(img, name, size):
    img.resize((size, size), Image.LANCZOS).save(f'{out}/{name}', optimize=True)

save(rounded, 'icon-192.png', 192)
save(rounded, 'icon-512.png', 512)
save(maskable, 'icon-maskable-512.png', 512)
save(full.convert('RGB'), 'apple-touch-icon.png', 180)
save(full.convert('RGB'), 'kakao-icon-128.png', 128)
save(full.convert('RGB'), 'store-icon-512.png', 512)

# 파비콘·화면 로고: 기존 경로(favicon.svg)를 그대로 쓰도록 SVG 안에 64px PNG 를 담는다 (화면 로고는 최대 32px, 고해상도 화면 2배)
buf = io.BytesIO()
rounded.resize((64, 64), Image.LANCZOS).save(buf, 'PNG', optimize=True)
b64 = base64.b64encode(buf.getvalue()).decode()
with open(f'{out}/favicon.svg', 'w', encoding='utf-8') as f:
    f.write(f'<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 64 64">'
            f'<image width="64" height="64" href="data:image/png;base64,{b64}" xlink:href="data:image/png;base64,{b64}"/></svg>')
print('crop', (x0, y0, x1, y1), 'size', S, 'plane', np.round(coef, 1).tolist())
