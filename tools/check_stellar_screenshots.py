"""Check actual isolated Minecraft screenshots, separately from shader-only diagnostics."""
import json
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SCREENSHOTS = ROOT / "_audit/preview-client/screenshots"


def pixels(name):
    image = np.asarray(Image.open(SCREENSHOTS / name).convert("RGB"), dtype=np.float32)
    assert image.shape == (800, 1280, 3), (name, image.shape)
    return image[240:560, 420:860]


def hot(image):
    r, g, b = image[..., 0], image[..., 1], image[..., 2]
    return (r > 180) & (g > 65) & (b < 155) & (r > g * 1.06) & (g > b * 1.15)


def main():
    counts = {}
    for phase in (1, 2, 3, 6, 8, 10):
        name = f"stellar-{phase}.png"
        counts[name] = int(hot(pixels(name)).sum())
        assert counts[name] > 1000, (name, "No visible central star", counts[name])
    stopped = int(hot(pixels("stellar-stopped.png")).sum())
    assert stopped < counts["stellar-3.png"] / 5, ("Stopped star remained", stopped)
    first, second = pixels("stellar-1.png"), pixels("stellar-2.png")
    mask = hot(first) | hot(second)
    animation = float(np.abs(first - second)[mask].mean())
    assert animation > 1, ("Static star", animation)
    report = {
        "source": "Actual Minecraft screenshots, production renderer and full 237842-block forge",
        "hot_pixel_counts": counts, "stopped_hot_pixels": stopped,
        "same_camera_animation_mean_difference": animation,
    }
    destination = ROOT / "build/reports/stellar-game-screenshots.json"
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report))


if __name__ == "__main__":
    main()
