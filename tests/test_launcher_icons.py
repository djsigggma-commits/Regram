"""Launcher artwork comes from the supplied logo, not an upstream icon."""
from pathlib import Path
import hashlib
import xml.etree.ElementTree as ET

import pytest

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "TMessagesProj/src/branding/res"


def test_adaptive_icons_use_supplied_artwork():
    android_drawable = "{http://schemas.android.com/apk/res/android}drawable"
    for suffix in ("", "-night"):
        for name in ("ic_launcher_regram", "ic_launcher_regram_round"):
            root = ET.parse(RES / f"mipmap{suffix}-anydpi-v26" / f"{name}.xml").getroot()
            assert root.tag == "adaptive-icon"
            for layer in ("background", "foreground", "monochrome"):
                assert root.find(layer).get(android_drawable) == f"@drawable/regram_launcher_{layer}"
    for variant in ("drawable-nodpi", "drawable-night-nodpi"):
        for name in ("art", "background", "foreground", "monochrome"):
            assert (RES / variant / f"regram_launcher_{name}.png").is_file()
    for density in ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"):
        for suffix in ("", "-night"):
            for name in ("ic_launcher_regram", "ic_launcher_regram_round"):
                assert (RES / f"mipmap{suffix}-{density}" / f"{name}.png").is_file()


def test_other_launcher_variants_reference_existing_monochrome_art():
    icons = ROOT / 'TMessagesProj/src/main/res/mipmap-anydpi-v26'
    assert (ROOT / 'TMessagesProj/src/main/res/drawable/regram_icon_monochrome.xml').is_file()
    for name in ('go', 'hand', 'mono', 'nothing', 'plus'):
        for suffix in ('', '_round'):
            xml = (icons / f'ic_launcher_{name}{suffix}.xml').read_text()
            assert '@drawable/regram_icon_monochrome' in xml
            assert 'exteraless_icon_monochrome' not in xml


def test_light_and_dark_icons_are_exactly_the_supplied_artwork():
    image = pytest.importorskip("PIL.Image")
    for theme, qualifier in (("light", ""), ("dark", "-night")):
        with image.open(ROOT / f"logo/icon_{theme}.png") as original:
            artwork = original.convert("RGBA")
            expected = artwork.resize((432, 432), image.Resampling.LANCZOS)
            with image.open(RES / f"drawable{qualifier}-nodpi" / "regram_launcher_art.png") as icon:
                assert icon.convert("RGBA").tobytes() == expected.tobytes()
            for density, size in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96),
                                  ("xxhdpi", 144), ("xxxhdpi", 192)):
                with image.open(RES / f"mipmap{qualifier}-{density}" / "ic_launcher_regram.png") as icon:
                    assert icon.convert("RGBA").tobytes() == artwork.resize(
                        (size, size), image.Resampling.LANCZOS).tobytes()


def test_adaptive_layers_fill_mask_without_a_square_foreground():
    image = pytest.importorskip("PIL.Image")
    for theme, qualifier in (("light", ""), ("dark", "-night")):
        directory = RES / f"drawable{qualifier}-nodpi"
        with image.open(ROOT / f"logo/icon_{theme}.png") as artwork, \
             image.open(directory / "regram_launcher_background.png") as background, \
             image.open(directory / "regram_launcher_foreground.png") as foreground:
            assert background.size == foreground.size == (432, 432)
            assert background.getchannel("A").getextrema() == (255, 255)
            # The decorated background reaches through the visible edge into the bleed.
            assert background.getpixel((330, 0)) == background.getpixel((330, 72))
            assert background.getpixel((330, 0)) != background.getpixel((216, 216))
            # Only the plane moves with Android's foreground, not an entire tile.
            x0, y0, x1, y1 = foreground.getchannel("A").getbbox()
            assert 84 <= x0 < x1 <= 348 and 84 <= y0 < y1 <= 348
            assert 150 <= x1 - x0 <= 175
            assert foreground.getpixel((160, 165))[3] == 0
            assert foreground.getpixel((244, 169)) == (*artwork.getpixel((650, 365)), 255)
            assert background.getpixel((244, 169)) == (*artwork.getpixel((540, 250)), 255)


def test_in_app_icon_previews_use_layers_and_intro_has_no_zoom():
    java = ROOT / "TMessagesProj/src/main/java"
    selector = (java / "org/telegram/ui/LauncherIconController.java").read_text()
    assert 'REGRAM("RegramIcon", R.drawable.regram_launcher_background,\n                R.drawable.regram_launcher_foreground' in selector
    intro = (java / "org/telegram/ui/IntroActivity.java").read_text()
    assert "layer.setBounds(0, 0, size, size)" in intro
    assert "layer.setBounds(-bleed" not in intro
    about = (java / "app/regram/settings/AboutHeaderCell.java").read_text()
    assert "ImageView.ScaleType.FIT_CENTER" in about


def test_updater_and_settings_use_regram_not_renamed_upstream_icons():
    java = ROOT / 'TMessagesProj/src/main/java'
    updater = (java / 'app/regram/updater/UpdaterSheet.java').read_text()
    assert 'logo.setImageResource(R.drawable.regram_launcher_art)' in updater
    assert 'logo.setImageResource(R.drawable.regram_icon)' not in updater
    assert 'logo.setBackgroundColor(AboutHeaderCell.LOGO_BACKGROUND)' not in updater
    android_src = '{http://schemas.android.com/apk/res/android}src'
    drawable = ROOT / 'TMessagesProj/src/main/res/drawable'
    assert ET.parse(drawable / 'regram_icon_tile.xml').getroot().get(android_src) == '@drawable/regram_settings_mark'
    assert ET.parse(drawable / 'regram_icon_monochrome.xml').getroot().get(android_src) == '@drawable/regram_launcher_monochrome'
    image = pytest.importorskip('PIL.Image')
    with image.open(ROOT / 'logo/icon_clean_light.png') as original:
        mark = original.convert('RGBA')
        expected = image.new('RGBA', (432, 432), (0, 0, 0, 0))
        height = round(324 * mark.height / mark.width)
        expected.alpha_composite(mark.resize((324, height), image.Resampling.LANCZOS),
                                 ((432 - 324) // 2, (432 - height) // 2))
        for qualifier in ('drawable-nodpi', 'drawable-night-nodpi'):
            with image.open(RES / qualifier / 'regram_settings_mark.png') as actual:
                assert actual.convert('RGBA').tobytes() == expected.tobytes()


def test_only_explicitly_pinned_plugin_payloads_are_bundled():
    source = ROOT / "TMessagesProj/src/main"
    payloads = {
        "custom_profile.py": "466b66b99475f12845828eb9a7c48fd3c21269933fc8354b5e458be580c5314f",
    }
    assert not list(source.rglob("*.plugin"))
    assert {p.name for p in (source / "assets").rglob("*.py")} == set(payloads)
    for name, digest in payloads.items():
        assert hashlib.sha256((source / "assets/regram" / name).read_bytes()).hexdigest() == digest
    for name in ("BundledCustomProfile",):
        bridge = (source / "java/app/regram/ui" / f"{name}.java").read_text()
        assert 'installPlugin(staged, false' in bridge
