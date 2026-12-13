# -*- coding: utf-8 -*-
"""寸图 品牌图标生成器。

同一个矢量设计，一次生成全平台所需的所有位图：
- Android：各密度 mipmap（ic_launcher / round / foreground）、Play 商店 512
- Windows：多尺寸 .ico
- Web：favicon（ico + png）、PWA 192/512

运行：python branding/build_icons.py
依赖：Pillow
"""
import os
from PIL import Image, ImageDraw

# ---------- 设计令牌（与网页 UI 一致） ----------
PRIMARY = (79, 70, 229)       # 靛蓝 #4F46E5
PRIMARY_DARK = (67, 56, 202)  # #4338CA
ACCENT = (240, 106, 91)       # 珊瑚 #F06A5B
WHITE = (255, 255, 255, 255)

S = 4  # 超采样倍数，先大后缩，边缘更平滑
BASE = 512 * S


def _canvas(size=BASE):
    return Image.new("RGBA", (size, size), (0, 0, 0, 0))


def _sc(v, size=BASE):
    return int(v / 512 * size)


def _rounded_rect(d, box, radius, fill=None, outline=None, width=1, size=BASE):
    d.rounded_rectangle(
        tuple(_sc(x, size) for x in box), radius=_sc(radius, size),
        fill=fill, outline=outline, width=_sc(width, size) if width else 1)


def _gradient_bg(size=BASE):
    """左上浅、右下深的靛蓝对角渐变，铺满圆角方块。"""
    img = _canvas(size)
    d = ImageDraw.Draw(img)
    # 背景圆角方块
    _rounded_rect(d, (0, 0, 512, 512), 112, fill=PRIMARY + (255,), size=size)
    # 渐变叠层：从透明到深色的斜向渐变
    grad = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gp = grad.load()
    for y in range(size):
        for x in range(size):
            t = (x + y) / (2 * size)
            gp[x, y] = PRIMARY_DARK + (int(120 * t),)
    mask = Image.new("L", (size, size), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle(tuple(_sc(v, size) for v in (0, 0, 511, 511)),
                         radius=_sc(112, size), fill=255)
    img.paste(grad, (0, 0), mask)
    return img


def foreground(size=BASE):
    """前景图形：相框 + 山 + 太阳 + 珊瑚压缩点，透明背景。"""
    img = _canvas(size)
    d = ImageDraw.Draw(img)
    # 相框
    _rounded_rect(d, (150, 138, 362, 350), 26, outline=WHITE, width=22, size=size)
    # 太阳
    r = 20
    d.ellipse([_sc(286 - r, size), _sc(214 - r, size),
               _sc(286 + r, size), _sc(214 + r, size)], fill=WHITE)
    # 山（两座）
    d.polygon([(_sc(176, size), _sc(300, size)),
               (_sc(238, size), _sc(232, size)),
               (_sc(300, size), _sc(300, size))], fill=WHITE)
    d.polygon([(_sc(262, size), _sc(300, size)),
               (_sc(312, size), _sc(250, size)),
               (_sc(352, size), _sc(300, size))], fill=WHITE)
    # 右下角珊瑚圆点 + 向内压缩箭头
    cx, cy, cr = 356, 360, 74
    d.ellipse([_sc(cx - cr, size), _sc(cy - cr, size),
               _sc(cx + cr, size), _sc(cy + cr, size)], fill=ACCENT + (255,))
    # 相向箭头：上端箭头朝下、下端箭头朝上（压缩意象）
    d.polygon([(_sc(356, size), _sc(322, size)),
               (_sc(338, size), _sc(344, size)),
               (_sc(374, size), _sc(344, size))], fill=WHITE)
    d.polygon([(_sc(356, size), _sc(398, size)),
               (_sc(338, size), _sc(376, size)),
               (_sc(374, size), _sc(376, size))], fill=WHITE)
    d.rectangle([_sc(352, size), _sc(340, size),
                 _sc(360, size), _sc(382, size)], fill=WHITE)
    return img


def full(size=BASE):
    """完整图标：渐变底 + 前景。"""
    img = _gradient_bg(size)
    img.alpha_composite(foreground(size))
    return img


def round_icon(size=BASE):
    """圆形图标：完整图标裁成圆形。"""
    img = full(size)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size - 1, size - 1], fill=255)
    img.putalpha(mask)
    return img


def adaptive_foreground(size=BASE):
    """Android 自适应图标前景：安全区内的图形（108dp 中的中心 66dp）。"""
    fg = foreground(size)
    # 自适应图标可视安全区为中心 66/108 ≈ 61%，把整体图形缩放到安全区内
    safe = int(size * 0.60)
    fg = fg.resize((safe, safe), Image.LANCZOS)
    canvas = _canvas(size)
    canvas.alpha_composite(fg, ((size - safe) // 2, (size - safe) // 2))
    return canvas


def adaptive_background(size=BASE):
    """Android 自适应图标背景：纯靛蓝（系统按形状裁切）。"""
    img = _canvas(size)
    ImageDraw.Draw(img).rectangle([0, 0, size - 1, size - 1], fill=PRIMARY + (255,))
    return img


ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
RES = os.path.join(ROOT, "app", "src", "main", "res")
WEB = os.path.join(ROOT, "web")
BRAND = os.path.join(ROOT, "branding")

DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE_SIZES = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}


def save(img, path, size, fmt):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    out = img.resize((size, size), Image.LANCZOS)
    if fmt == "WEBP":
        out.save(path, "WEBP", quality=95, method=6)
    else:
        out.save(path, fmt)
    return path


def main():
    made = []

    # Android legacy 图标
    for density, px in DENSITIES.items():
        d = os.path.join(RES, "mipmap-" + density)
        made.append(save(full(), os.path.join(d, "ic_launcher.webp"), px, "WEBP"))
        made.append(save(round_icon(), os.path.join(d, "ic_launcher_round.webp"), px, "WEBP"))

    # Android 自适应图标前景/背景（PNG，供 adaptive-icon XML 引用）
    for density, px in ADAPTIVE_SIZES.items():
        d = os.path.join(RES, "mipmap-" + density)
        made.append(save(adaptive_foreground(), os.path.join(d, "ic_launcher_foreground.png"), px, "PNG"))
        made.append(save(adaptive_background(), os.path.join(d, "ic_launcher_background.png"), px, "PNG"))

    # Play 商店高分辨率图标
    made.append(save(full(), os.path.join(BRAND, "icon-512.png"), 512, "PNG"))

    # Windows 多尺寸 ico
    ico = full().resize((256, 256), Image.LANCZOS).convert("RGBA")
    ico.save(os.path.join(WEB, "favicon.ico"), format="ICO",
             sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    made.append(os.path.join(WEB, "favicon.ico"))

    # Web / PWA
    made.append(save(full(), os.path.join(WEB, "icon-192.png"), 192, "PNG"))
    made.append(save(full(), os.path.join(WEB, "icon-512.png"), 512, "PNG"))
    made.append(save(full(), os.path.join(BRAND, "preview.png"), 256, "PNG"))

    print("生成 %d 个图标文件：" % len(made))
    for p in made:
        print("  ", os.path.relpath(p, ROOT))


if __name__ == "__main__":
    main()
