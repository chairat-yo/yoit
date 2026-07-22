from pathlib import Path

from PIL import Image


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "assets" / "branding" / "yoit-logo.png"
RES = ROOT / "android-companion" / "app" / "src" / "main" / "res"
BRANDING = ROOT / "assets" / "branding"
BACKGROUND = (242, 143, 128, 255)

LEGACY_SIZES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

FOREGROUND_SIZES = {
    "mdpi": 108,
    "hdpi": 162,
    "xhdpi": 216,
    "xxhdpi": 324,
    "xxxhdpi": 432,
}


def resized(source: Image.Image, size: int) -> Image.Image:
    return source.resize((size, size), Image.Resampling.LANCZOS)


def save_png(image: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, format="PNG", optimize=True)


def main() -> None:
    source = Image.open(SOURCE).convert("RGBA")

    for density, size in LEGACY_SIZES.items():
        foreground = resized(source, size)
        icon = Image.new("RGBA", (size, size), BACKGROUND)
        icon.alpha_composite(foreground)
        directory = RES / f"mipmap-{density}"
        save_png(icon, directory / "ic_launcher.png")
        save_png(icon, directory / "ic_launcher_round.png")

    for density, size in FOREGROUND_SIZES.items():
        save_png(resized(source, size), RES / f"mipmap-{density}" / "ic_launcher_foreground.png")

    store_icon = Image.new("RGBA", (512, 512), BACKGROUND)
    store_icon.alpha_composite(resized(source, 512))
    save_png(store_icon, BRANDING / "yoit-play-store-icon.png")

    alpha = source.getchannel("A")
    corners = [alpha.getpixel((0, 0)), alpha.getpixel((source.width - 1, 0)),
               alpha.getpixel((0, source.height - 1)), alpha.getpixel((source.width - 1, source.height - 1))]
    if any(corners):
        raise RuntimeError(f"Logo corners must be transparent, got {corners}")

    print(f"Generated launcher icons from {SOURCE}")
    print(f"Transparent source: {source.width}x{source.height}; corners={corners}")


if __name__ == "__main__":
    main()
