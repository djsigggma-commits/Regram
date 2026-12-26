#!/usr/bin/env python3
"""Generate launcher icons from the supplied light/dark square artwork.

Keep the plane inside the adaptive icon's safe zone while extending the
background through the bleed area. Provide a matching -night adaptive icon
so Android does not select a legacy bitmap in dark mode. Notification artwork
uses only the clean logo's alpha mask, independent of theme.
"""
from pathlib import Path
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "TMessagesProj/src/branding/res"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
CANVAS = 432
# Android masks the center 72dp of a 108dp canvas (18dp bleed on each side).
ADAPTIVE_VIEWPORT = 288
# The clean 600x430 mark is positioned here in the supplied 1081x1081 artwork.
ART_MARK_OFFSET = (229, 343)
ADAPTIVE_MARK_WIDTH = 208
NOTIFICATION_SIZES = {"mdpi": 24, "hdpi": 36, "xhdpi": 48, "xxhdpi": 72, "xxxhdpi": 96}


def generate_notification_icons():
    with Image.open(ROOT / "logo/icon_clean_light.png") as source:
        alpha = source.convert("RGBA").getchannel("A")
        for density, size in NOTIFICATION_SIZES.items():
            width = round(size * 22 / 24)
            height = round(width * alpha.height / alpha.width)
            mask = Image.new("L", (size, size), 0)
            mask.paste(alpha.resize((width, height), Image.Resampling.LANCZOS),
                       ((size - width) // 2, (size - height) // 2))
            icon = Image.new("RGBA", (size, size), (255, 255, 255, 0))
            icon.putalpha(mask)
            directory = ROOT / "TMessagesProj/src/main/res" / f"drawable-{density}"
            directory.mkdir(parents=True, exist_ok=True)
            icon.save(directory / "regram_notification_mark.png", optimize=True)


def mark_layer(mark, width):
    height = round(width * mark.height / mark.width)
    assert width <= CANVAS and height <= CANVAS
    layer = Image.new("RGBA", (CANVAS, CANVAS), (0, 0, 0, 0))
    layer.alpha_composite(mark.resize((width, height), Image.Resampling.LANCZOS),
                          ((CANVAS - width) // 2, (CANVAS - height) // 2))
    return layer


def adaptive_layers(artwork, mark_alpha):
    # Rebuild the background under the plane, leaving the surrounding waves intact.
    mark_mask = Image.new("L", artwork.size)
    mark_mask.paste(mark_alpha, ART_MARK_OFFSET)
    background = artwork.copy()
    background.paste(artwork.getpixel((540, 250)), (0, 0, *artwork.size),
                     mark_mask.point(lambda value: 255 if value else 0).filter(ImageFilter.MaxFilter(7)))
    # Discard the thin export border before extending edge pixels into the bleed.
    tile = background.crop((1, 1, artwork.width - 1, artwork.height - 1)).resize(
        (ADAPTIVE_VIEWPORT, ADAPTIVE_VIEWPORT), Image.Resampling.LANCZOS)
    inset = (CANVAS - ADAPTIVE_VIEWPORT) // 2
    base = Image.new("RGBA", (CANVAS, CANVAS))
    base.paste(tile, (inset, inset))
    base.paste(tile.crop((0, 0, 1, tile.height)).resize((inset, tile.height)), (0, inset))
    base.paste(tile.crop((tile.width - 1, 0, tile.width, tile.height)).resize((inset, tile.height)),
               (inset + tile.width, inset))
    for edge, start in ((inset, 0), (inset + tile.height - 1, inset + tile.height)):
        row = base.crop((0, edge, CANVAS, edge + 1))
        base.paste(row.resize((CANVAS, inset)), (0, start))

    plane = Image.new("RGBA", artwork.size, artwork.getpixel((650, 365)))
    plane.putalpha(mark_mask)
    foreground = mark_layer(plane, ADAPTIVE_VIEWPORT)
    return base, foreground


def generate():
    for variant, qualifier in (("light", ""), ("dark", "-night")):
        with Image.open(ROOT / f"logo/icon_{variant}.png") as source, \
             Image.open(ROOT / "logo/icon_clean_light.png") as mono_source:
            artwork = source.convert("RGBA")
            base, foreground = adaptive_layers(artwork, mono_source.getchannel("A"))
            directory = RES / f"drawable{qualifier}-nodpi"
            directory.mkdir(parents=True, exist_ok=True)
            for name, image in (("regram_launcher_background", base),
                                ("regram_launcher_foreground", foreground),
                                ("regram_launcher_art", artwork.resize((CANVAS, CANVAS), Image.Resampling.LANCZOS)),
                                ("regram_launcher_monochrome", mark_layer(
                                    mono_source.convert("RGBA"), ADAPTIVE_MARK_WIDTH)),
                                ("regram_settings_mark", mark_layer(
                                    mono_source.convert("RGBA"), 324))):
                image.save(directory / f"{name}.png", optimize=True)
            for density, size in SIZES.items():
                directory = RES / f"mipmap{qualifier}-{density}"
                directory.mkdir(parents=True, exist_ok=True)
                icon = artwork.resize((size, size), Image.Resampling.LANCZOS)
                for name in ("ic_launcher_regram", "ic_launcher_regram_round"):
                    icon.save(directory / f"{name}.png", optimize=True)

    xml = '''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/regram_launcher_background"/>
    <foreground android:drawable="@drawable/regram_launcher_foreground"/>
    <monochrome android:drawable="@drawable/regram_launcher_monochrome"/>
</adaptive-icon>
'''
    # Night mode is matched before density: without a -night XML, a -night
    # legacy PNG can win over the default anydpi-v26 adaptive icon.
    for qualifier in ("", "-night"):
        directory = RES / f"mipmap{qualifier}-anydpi-v26"
        directory.mkdir(parents=True, exist_ok=True)
        for name in ("ic_launcher_regram", "ic_launcher_regram_round"):
            (directory / f"{name}.xml").write_text(xml, encoding="utf-8")

    generate_notification_icons()


if __name__ == "__main__":
    generate()
    print(f"Generated launcher icons in {RES}")
