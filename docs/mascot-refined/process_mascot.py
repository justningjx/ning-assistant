#!/usr/bin/env python3
"""小白形象精修：闲置图去毛边/光晕、工作图灰圆圈头像、全身启动图标。颜色不变。
v0.4.6：禁止调色板量化（旧版 256 色量化造成灰底斑点/色带），全彩 PNG 输出，
尺寸加大，工作图背景中值去噪平滑渐变。"""
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance
from scipy import ndimage

ROOT = os.path.expanduser("~/workspace/ning-assistant")
SRC_IDLE = os.path.expanduser("~/workspace/user/files/664404_42_avmt.png")
SRC_WORK = os.path.join(ROOT, "docs/mascot-refined/media-generation-refine-the-character-in-the-fi-0-b303c6fd-9b14-4b53-9887-5a625d4d3038.webp")
ASSETS = os.path.join(ROOT, "android/app/src/main/assets")
RES = os.path.join(ROOT, "android/app/src/main/res")
DOCS = os.path.join(ROOT, "docs")
GRAY_BG = (232, 233, 235)      # 浅灰圆圈底（与 Ning 工作头像一致的灰）
CREAM_BG = (253, 248, 240)     # 启动图标奶油底


def border_background(rgb, thresh=240):
    """与画布边缘连通的近白区域 = 背景（角色白色毛发被边缘阴影围住，不会被吃掉）。"""
    mn = rgb.min(axis=2)
    cand = mn >= thresh
    lab, _ = ndimage.label(cand)
    border = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))) - {0}
    return np.isin(lab, list(border))


def refine_idle():
    src = Image.open(SRC_IDLE).convert("RGB")
    rgb = np.array(src).astype(np.float32)
    bg = border_background(rgb.astype(int), 240)
    fg = ~bg
    # 收缩边缘 3px（源图分辨率）去掉白边/毛边，再 1px 羽化
    fg = ndimage.binary_erosion(fg, iterations=3)
    fg = ndimage.binary_fill_holes(fg)
    alpha = ndimage.gaussian_filter(fg.astype(np.float32), sigma=1.1)
    alpha = np.clip((alpha - 0.08) / 0.84, 0, 1)  # 收紧半透明带，去光晕
    # 边缘去污染：半透明像素按白底反混合，消除白色光晕
    a = alpha[:, :, None]
    semi = (alpha > 0.03) & (alpha < 0.97)
    unblend = np.clip((rgb - (1 - a) * 255.0) / np.maximum(a, 0.03), 0, 255)
    out_rgb = np.where(semi[:, :, None], unblend, rgb)
    out = np.dstack([out_rgb, alpha * 255]).astype(np.uint8)
    img = Image.fromarray(out, "RGBA")
    # 轻微锐化 + 对比，颜色保持不变
    img = ImageEnhance.Contrast(img).enhance(1.03)
    img = img.filter(ImageFilter.UnsharpMask(radius=2, percent=68, threshold=2))
    bbox = img.getbbox()
    pad = 10
    bbox = (max(0, bbox[0] - pad), max(0, bbox[1] - pad),
            min(img.width, bbox[2] + pad), min(img.height, bbox[3] + pad))
    img = img.crop(bbox)
    # 输出宽 900，全彩不量化
    h = round(img.height * 900 / img.width)
    img = img.resize((900, h), Image.LANCZOS)
    return img


def circle_mask(size, ss=4):
    m = Image.new("L", (size * ss, size * ss), 0)
    ImageDraw.Draw(m).ellipse([0, 0, size * ss - 1, size * ss - 1], fill=255)
    return m.resize((size, size), Image.LANCZOS)


def idle_avatar(idle, size=768):
    """闲置头像：上半身（头+躯干）在浅灰圆圈底上，像 Ning 头像的构图。"""
    canvas = Image.new("RGBA", (size, size), GRAY_BG + (255,))
    upper = idle.crop((0, 0, idle.width, int(idle.height * 0.62)))
    # 上半身宽度铺满约 96%，底部对齐圆圈下沿
    scale = size * 0.98 / upper.width
    w, h = int(upper.width * scale), int(upper.height * scale)
    upper = upper.resize((w, h), Image.LANCZOS)
    canvas.alpha_composite(upper, ((size - w) // 2, size - h + int(size * 0.04)))
    canvas.putalpha(circle_mask(size))
    return canvas


def working_avatar(size=768):
    """工作头像：戴耳机敲笔记本，灰色圆圈背景，方形裁切（App 内再圆形裁切）。"""
    src = Image.open(SRC_WORK).convert("RGB")
    # 方形裁切：头顶到桌面，角色+笔记本居中
    box = (0, 60, 1360, 1420)
    img = src.crop(box)
    # 圆圈外白色角落填成与背景一致的灰，避免白角/光晕
    rgb = np.array(img).astype(int)
    bg = border_background(rgb, 246)
    gray = np.array([199, 203, 208])
    rgb[bg] = gray
    img = Image.fromarray(rgb.astype(np.uint8), "RGB")
    # 背景渐变去噪：中值滤波版与原图混合，抹掉灰底斑点/色带，保留角色细节
    smooth = img.filter(ImageFilter.MedianFilter(5)).filter(ImageFilter.GaussianBlur(1.2))
    arr = np.array(img).astype(np.float32)
    sm = np.array(smooth).astype(np.float32)
    # 低饱和中灰区域（背景）多用平滑版；角色/脸部/笔记本保留原图
    mx, mn = arr.max(axis=2), arr.min(axis=2)
    bg_like = ((mx - mn) < 18) & (mn > 150) & (mn < 238)
    w = ndimage.gaussian_filter(bg_like.astype(np.float32), 3)[:, :, None]
    out = arr * (1 - 0.85 * w) + sm * (0.85 * w)
    img = Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGB").convert("RGBA")
    img = img.resize((size, size), Image.LANCZOS)
    img.putalpha(circle_mask(size))
    return img


def launcher_icons(idle):
    # 自适应图标前景：全身透明图，高占 64%（遮罩安全区内）
    fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    h = int(432 * 0.64)
    w = int(idle.width * h / idle.height)
    fg.alpha_composite(idle.resize((w, h), Image.LANCZOS), ((432 - w) // 2, (432 - h) // 2))
    fg.save(os.path.join(RES, "drawable-nodpi/ic_launcher_foreground.png"), optimize=True)  # 全彩，禁止量化
    # 旧版各密度：奶油底 + 全身高占 76%
    for name, px in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
        canvas = Image.new("RGBA", (px, px), CREAM_BG + (255,))
        h = int(px * 0.76)
        w = max(1, int(idle.width * h / idle.height))
        canvas.alpha_composite(idle.resize((w, h), Image.LANCZOS), ((px - w) // 2, (px - h) // 2))
        canvas.convert("RGB").save(os.path.join(RES, f"mipmap-{name}/ic_launcher.png"), optimize=True)


def previews(idle, avatar, working):
    # 灰底 + 深底并排验边（毛边/光晕在深底最明显）
    w, h = 420, int(420 * idle.height / idle.width)
    small = idle.resize((w, h), Image.LANCZOS)
    sheet = Image.new("RGB", (w * 2 + 30, h + 20), (255, 255, 255))
    for i, bgc in enumerate([(200, 203, 208), (28, 28, 34)]):
        panel = Image.new("RGBA", (w, h), bgc + (255,))
        panel.alpha_composite(small)
        sheet.paste(panel.convert("RGB"), (10 + i * (w + 10), 10))
    sheet.save(os.path.join(DOCS, "mascot-refined/preview-idle-edges.png"), optimize=True)
    # 头像预览：闲置 vs 工作，灰圆圈
    sheet2 = Image.new("RGB", (512 * 2 + 30, 532), (255, 255, 255))
    for i, im in enumerate([avatar, working]):
        panel = Image.new("RGBA", (512, 512), (255, 255, 255, 255))
        panel.alpha_composite(im.resize((512, 512), Image.LANCZOS))
        sheet2.paste(panel.convert("RGB"), (10 + i * 522, 10))
    sheet2.save(os.path.join(DOCS, "mascot-refined/preview-avatars.png"), optimize=True)


def save_q(img, path):
    # 全彩 PNG：调色板量化会在灰色渐变背景上产生斑点/色带（v0.4.5 真机问题）
    img.convert("RGBA").save(path, optimize=True)


def main():
    idle = refine_idle()
    avatar = idle_avatar(idle)
    working = working_avatar()
    save_q(idle, os.path.join(ASSETS, "xiaobai.png"))
    save_q(avatar, os.path.join(ASSETS, "xiaobai_avatar.png"))
    save_q(working, os.path.join(ASSETS, "xiaobai_working.png"))
    idle.save(os.path.join(DOCS, "xiaobai-mascot.png"), optimize=True)
    working.save(os.path.join(DOCS, "xiaobai-working.png"), optimize=True)
    launcher_icons(idle)
    previews(idle, avatar, working)
    for p in ["android/app/src/main/assets/xiaobai.png",
              "android/app/src/main/assets/xiaobai_avatar.png",
              "android/app/src/main/assets/xiaobai_working.png",
              "android/app/src/main/res/drawable-nodpi/ic_launcher_foreground.png"]:
        fp = os.path.join(ROOT, p)
        print(p, Image.open(fp).size, os.path.getsize(fp))


if __name__ == "__main__":
    main()
