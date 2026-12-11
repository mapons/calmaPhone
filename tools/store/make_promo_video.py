#!/usr/bin/env python3
"""Promotional video for the Google Play listing (T-224), cut from the emulator clips.

  python3 tools/store/make_promo_video.py               # every language with clips
  python3 tools/store/make_promo_video.py --lang es

Inputs, all under build/store-capture/:
  clips/<lang>/*.mp4                  tools/store/emulator_capture.py --clips
  video/<lang>/*.png, layout.json     tools/store/capture_store_assets.sh (captions, end card)
  <lang>/phoneScreenshots/01_home.png tools/store/capture_store_assets.sh (opening shot)

Output: artwork/store/<Play locale>/promo_video.mp4, 1080x1920 portrait, H.264, 30 fps, silent.
Play does not take a file: upload it to YouTube (unlisted is fine, ads off) and paste the URL in
the store listing. Only the first 30 seconds autoplay, so the order puts calls first.
"""
import argparse
import json
import subprocess
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
CAPTURE = REPO / "build" / "store-capture"
PLAY_LOCALE = {"es": "es-ES", "ca": "ca", "en": "en-US"}

FPS = 30
FADE = 0.4
OPENING = 3.0
CLOSING = 3.5
# (clip, caption, start, length): the start skips the second of Home every clip opens on.
SCENES = [
    ("02_call", "02_phone", 1.6, 12.5),
    ("03_answer", "03_incoming_call", 1.6, 10.0),
    ("04_calma_wa", "04_calma_wa", 1.6, 6.0),
    ("05_photos", "05_photos", 1.6, 10.0),
    ("07_identity", "07_identity", 1.6, 5.0),
]
ENCODE = ["-an", "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p", "-r", str(FPS)]


def ffmpeg(*args):
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", *map(str, args)], check=True)


def still(image: Path, seconds: float, out: Path):
    ffmpeg("-loop", "1", "-framerate", FPS, "-t", seconds, "-i", image,
           "-vf", "scale=1080:1920,setsar=1", *ENCODE, out)


def scene(clip: Path, frame: Path, layout: dict, start: float, seconds: float, out: Path):
    w, h = round(layout["width"]), round(layout["height"])
    x, y = round(layout["x"]), round(layout["y"])
    graph = (
        # screenrecord writes frames only when the screen changes: fps= fills the gaps, tpad
        # holds the last frame if the clip is shorter than the scene.
        f"[0:v]fps={FPS},scale={w}:{h},setsar=1,tpad=stop_mode=clone:stop_duration={seconds}[screen];"
        f"color=c=0x0E1216:s=1080x1920:r={FPS}:d={seconds}[base];"
        f"[base][screen]overlay={x}:{y}:eof_action=repeat[phone];"
        f"[phone][1:v]overlay=0:0,trim=duration={seconds}"
    )
    ffmpeg("-ss", start, "-t", seconds, "-i", clip, "-loop", "1", "-framerate", FPS, "-t", seconds, "-i", frame,
           "-filter_complex", graph, *ENCODE, out)


def crossfade(segments: list[tuple[Path, float]], out: Path):
    inputs, graph, last, total = [], [], "0:v", segments[0][1]
    for path, _ in segments:
        inputs += ["-i", path]
    for i, (_, seconds) in enumerate(segments[1:], start=1):
        label = f"x{i}"
        graph.append(f"[{last}][{i}:v]xfade=transition=fade:duration={FADE}:offset={total - FADE:.3f}[{label}]")
        last, total = label, total + seconds - FADE
    ffmpeg(*inputs, "-filter_complex", ";".join(graph), "-map", f"[{last}]", *ENCODE, out)
    return total


def build(lang: str) -> Path:
    clips = CAPTURE / "clips" / lang
    frames = CAPTURE / "video" / lang
    layout = json.loads((frames / "layout.json").read_text())
    out = REPO / "artwork" / "store" / PLAY_LOCALE[lang] / "promo_video.mp4"
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        segments = [(tmp / "00.mp4", OPENING)]
        still(CAPTURE / lang / "phoneScreenshots" / "01_home.png", OPENING, segments[0][0])
        for i, (clip, caption, start, seconds) in enumerate(SCENES, start=1):
            path = tmp / f"{i:02d}.mp4"
            scene(clips / f"{clip}.mp4", frames / f"{caption}.png", layout, start, seconds, path)
            segments.append((path, seconds))
        closing = tmp / "99.mp4"
        still(frames / "end.png", CLOSING, closing)
        segments.append((closing, CLOSING))
        total = crossfade(segments, out)
    print(f"{out.relative_to(REPO)}  {total:.1f} s")
    return out


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--lang", choices=sorted(PLAY_LOCALE), action="append")
    args = p.parse_args()
    langs = args.lang or [lang for lang in PLAY_LOCALE if (CAPTURE / "clips" / lang).is_dir()]
    if not langs:
        raise SystemExit("no clips: run tools/store/emulator_capture.py --clips first")
    for lang in langs:
        build(lang)


if __name__ == "__main__":
    main()
