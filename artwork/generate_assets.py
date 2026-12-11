#!/usr/bin/env python3
"""
CalmaPhone Asset Generation Script.

Generates all launcher icons, adaptive layers, legacy mipmaps, website icon, and intro screen
assets from the master brand geometry in artwork/svg/.

Prefers Inkscape + Pillow when available, and automatically falls back to the zero-dependency
JDK 17 vector renderer (artwork/RenderAssets.java) so asset generation works out of the box in
any Android build container.

Usage:
    python3 artwork/generate_assets.py
"""

import shutil
import subprocess
import sys
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = SCRIPT_DIR.parent
SVG_DIR = SCRIPT_DIR / "svg"
RES_DIR = PROJECT_ROOT / "app" / "src" / "main" / "res"
WEBSITE_ICON = PROJECT_ROOT / "website" / "assets" / "icon-512.png"

SVG_BACKGROUND = SVG_DIR / "calma_background.svg"
SVG_FOREGROUND = SVG_DIR / "calma_logo_front.svg"
SVG_COMBINED = SVG_DIR / "calma_icon_combined.svg"

INKSCAPE_PATH = shutil.which("inkscape")
JAVA_PATH = shutil.which("java")


def render_with_java_fallback():
    """Delegates full asset generation to the zero-dependency JDK 17 RenderAssets.java renderer."""
    if not JAVA_PATH:
        raise RuntimeError("Neither Inkscape+Pillow nor JDK 'java' is available to render icons.")
    renderer = SCRIPT_DIR / "RenderAssets.java"
    subprocess.run([JAVA_PATH, str(renderer)], cwd=str(PROJECT_ROOT), check=True)


def render_svg_with_inkscape(svg_path: Path, output_png: Path, width: int, height: int):
    """Renders an SVG file to PNG at the exact dimensions using Inkscape."""
    cmd = [
        INKSCAPE_PATH,
        str(svg_path),
        "-o",
        str(output_png),
        "-w",
        str(width),
        "-h",
        str(height),
    ]
    result = subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    if result.returncode != 0:
        raise RuntimeError(f"Inkscape failed: {result.stderr.decode('utf-8')}")


def generate_all():
    try:
        from PIL import Image, ImageDraw  # noqa: PLC0415
    except ImportError:
        render_with_java_fallback()
        return

    if not INKSCAPE_PATH:
        render_with_java_fallback()
        return

    print("=" * 60)
    print("CalmaPhone Asset Generator (Inkscape + Pillow)")
    print("=" * 60)

    drawable_nodpi = RES_DIR / "drawable-nodpi"
    drawable_nodpi.mkdir(parents=True, exist_ok=True)

    # 1. Android Adaptive Icon Layers (432x432)
    print("Rendering adaptive icon layers (432x432)...")
    bg_adaptive_png = drawable_nodpi / "ic_launcher_background.png"
    fg_adaptive_png = drawable_nodpi / "ic_launcher_foreground.png"
    render_svg_with_inkscape(SVG_BACKGROUND, bg_adaptive_png, 432, 432)
    Image.open(bg_adaptive_png).convert("RGB").save(bg_adaptive_png)
    render_svg_with_inkscape(SVG_FOREGROUND, fg_adaptive_png, 432, 432)
    print(" -> ic_launcher_background.png & ic_launcher_foreground.png created")

    # 2. Combined Master Icon (512x512 and 1024x1024, opaque RGB for Google Play)
    print("Rendering master branding icons...")
    master_512 = SCRIPT_DIR / "calma_icon_512.png"
    master_1024 = SCRIPT_DIR / "calma_icon_1024.png"
    render_svg_with_inkscape(SVG_COMBINED, master_512, 512, 512)
    render_svg_with_inkscape(SVG_COMBINED, master_1024, 1024, 1024)
    Image.open(master_512).convert("RGB").save(master_512)
    Image.open(master_1024).convert("RGB").save(master_1024)
    print(f" -> {master_512.name} & {master_1024.name} created (opaque RGB)")

    if WEBSITE_ICON.parent.is_dir():
        shutil.copy2(master_512, WEBSITE_ICON)
        print(" -> website/assets/icon-512.png updated")

    # 3. Legacy Launcher Mipmaps (Square & Round)
    print("Rendering legacy mipmaps (mdpi to xxxhdpi)...")
    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }

    master_img = Image.open(master_1024).convert("RGBA")

    mask_c = Image.new("L", (1024, 1024), 0)
    draw_c = ImageDraw.Draw(mask_c)
    draw_c.ellipse((38, 38, 986, 986), fill=255)
    round_img = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
    round_img.paste(master_img, (0, 0), mask_c)

    for folder, size in densities.items():
        folder_path = RES_DIR / folder
        folder_path.mkdir(parents=True, exist_ok=True)

        sq_icon = master_img.convert("RGB").resize((size, size), Image.Resampling.LANCZOS)
        sq_icon.save(folder_path / "ic_launcher.png")

        rd_icon = round_img.resize((size, size), Image.Resampling.LANCZOS)
        rd_icon.save(folder_path / "ic_launcher_round.png")
        print(f" -> {folder}: ic_launcher.png & ic_launcher_round.png ({size}x{size})")

    # 4. Intro Screen Assets (see note in git history: background is pure XML/Compose gradient)
    print("Rendering Intro screen assets...")
    fg_1024_temp = SCRIPT_DIR / "temp_fg_1024.png"
    render_svg_with_inkscape(SVG_FOREGROUND, fg_1024_temp, 1024, 1024)
    fg_img = Image.open(fg_1024_temp)
    bbox = fg_img.getbbox()

    side = max(bbox[2] - bbox[0], bbox[3] - bbox[1])
    cx = (bbox[0] + bbox[2]) // 2
    cy = (bbox[1] + bbox[3]) // 2
    pad = int(side * 0.04)
    crop_box = (cx - side // 2 - pad, cy - side // 2 - pad, cx + side // 2 + pad, cy + side // 2 + pad)

    intro_logo_png = drawable_nodpi / "ic_calma_intro_logo.png"
    logo_cropped = fg_img.crop(crop_box).resize((1024, 1024), Image.Resampling.LANCZOS)
    logo_cropped.save(intro_logo_png)
    if fg_1024_temp.exists():
        fg_1024_temp.unlink()
    print(" -> ic_calma_intro_logo.png (1024x1024 cropped) created")

    print("=" * 60)
    print("Asset generation completed successfully!")
    print("=" * 60)


if __name__ == "__main__":
    generate_all()
