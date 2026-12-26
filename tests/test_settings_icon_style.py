"""Settings icon style contracts and JVM tests of the shared renderer (not screenshots)."""
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java"
HELPER = JAVA / "app/regram/appearance/SettingsIconStyle.java"


def test_style_is_persisted_with_lazy_loading_and_safe_default():
    config = (MAIN / "kotlin/app/regram/appearance/AppearanceConfig.kt").read_text()
    assert 'addConfig("OEAppearanceSettingsIconStyle", ConfigItem.configTypeInt, SETTINGS_ICONS_DEFAULT)' in config
    getter = config.split("fun settingsIconStyle(): Int {", 1)[1].split("\n    }", 1)[0]
    assert "ensureLoaded()" in getter
    assert "SETTINGS_ICONS_DEFAULT..SETTINGS_ICONS_OUTLINE" in getter
    assert "?: SETTINGS_ICONS_DEFAULT" in getter


def test_selector_has_stable_search_link_and_rebuilds_other_screens():
    screen = (JAVA / "app/regram/settings/OpenExteraAppearanceActivity.java").read_text()
    assert 'addRow("settingsIconStyle", "RegramSettingsIconStyle")' in screen
    assert "settingsIconStyleOptions(), AppearanceConfig.settingsIconStyle, this::rebuildAll" in screen
    assert "settingsIconStyleOptions()[AppearanceConfig.settingsIconStyle()]" in screen
    assert "position == settingsIconStyleRow || position == tabTitleStyleRow" in screen


def test_both_homes_use_shared_style_without_changing_generic_icon_coloring():
    category = (JAVA / "app/regram/settings/SettingsCategoryCell.java").read_text()
    settings = (JAVA / "org/telegram/ui/SettingsActivity.java").read_text()
    assert "SettingsIconStyle.apply(icon, icon, iconRes" in category
    assert "AppearanceConfig.settingsIconStyle()" in category
    assert "SettingsIconStyle.apply(iconView, iconLayout, sourceIcon" in settings
    assert "hasBackground && sourceIcon != 0 && style != AppearanceConfig.SETTINGS_ICONS_DEFAULT" in settings
    assert "iconLayout.setBackground(iconBackground)" in settings  # Switching back restores legacy backgrounds.
    update = settings.split("public void updateColors() {", 1)[1].split("private void updateIconStyle()", 1)[0]
    assert "updateIconStyle();" in update  # Theme changes reapply colors, not just text.
    generic = settings.split("public static void applyIconColors(", 1)[1].split("public void setValue(", 1)[0]
    assert "SettingsIconStyle" not in generic  # Polls, community cells, and data usage are unaffected.


def test_resources_exist_and_copy_is_localized():
    translations = []
    for locale in ("values", "values-ru"):
        translations.append({s.attrib["name"]: s.text for s in
                             ET.parse(MAIN / f"res/{locale}/regram_settings_icons.xml").getroot()})
    assert translations[0].keys() == translations[1].keys()
    assert len(translations[0]) == 4
    assert all(text and text.strip() for t in translations for text in t.values())
    drawables = {p.stem for p in (MAIN / "res").glob("drawable*/*")}
    assert set(re.findall(r"R\.drawable\.(\w+)", HELPER.read_text())) <= drawables
    for vector in (MAIN / "res/drawable").glob("regram_settings_*_filled.xml"):
        ET.parse(vector)


def test_icon_pairs_and_background_shapes_on_jvm(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK unavailable")
    helper = HELPER.read_text()
    names = sorted(set(re.findall(r"R\.drawable\.(\w+)", helper)))
    pairs = re.findall(r"\{R\.drawable\.(\w+), R\.drawable\.(\w+)\}", helper)
    fields = "".join(f"public static final int {name}={i};" for i, name in enumerate(names, 1))
    checks = "\n".join(f"check(R.drawable.{filled},R.drawable.{outline});" for filled, outline in pairs)
    sources = {
        "org/telegram/messenger/R.java": "package org.telegram.messenger; public class R {public static class drawable {" + fields + "}}",
        "org/telegram/messenger/AndroidUtilities.java": "package org.telegram.messenger; public class AndroidUtilities {public static int dp(int n){return n;}}",
        "android/graphics/PorterDuff.java": "package android.graphics; public class PorterDuff {public enum Mode {SRC_IN}}",
        "android/graphics/drawable/GradientDrawable.java": """package android.graphics.drawable;
            public class GradientDrawable {public static final int OVAL=1,RECTANGLE=0;
            public int shape,color;public float radius;public void setShape(int n){shape=n;}
            public void setColor(int n){color=n;}public void setCornerRadius(float n){radius=n;}}""",
        "android/view/View.java": "package android.view; public class View {public android.graphics.drawable.GradientDrawable background;public void setBackground(android.graphics.drawable.GradientDrawable b){background=b;}}",
        "android/widget/ImageView.java": """package android.widget; public class ImageView extends android.view.View {
            public int resource,tint;public void setImageResource(int n){resource=n;}
            public void setColorFilter(int c,android.graphics.PorterDuff.Mode m){tint=c;}}""",
        "androidx/core/graphics/ColorUtils.java": """package androidx.core.graphics; public class ColorUtils {
            public static int blendARGB(int a,int b,float f){return a+(int)((b-a)*f);}
            public static double calculateLuminance(int c){return 0.5;}}""",
        "org/telegram/ui/ActionBar/Theme.java": """package org.telegram.ui.ActionBar; public class Theme {
            public interface ResourcesProvider {} public static final int key_windowBackgroundWhite=1,key_windowBackgroundWhiteBlueText4=2;
            public static int getColor(int n,ResourcesProvider p){return n;}}""",
        "app/regram/appearance/AppearanceConfig.java": "package app.regram.appearance; public class AppearanceConfig {public static final int SETTINGS_ICONS_DEFAULT=0,SETTINGS_ICONS_FILLED=1,SETTINGS_ICONS_OUTLINE=2;}",
        "app/regram/appearance/M3ListItems.java": "package app.regram.appearance; public class M3ListItems {public static int tonalBackground(int a,int b){return a+100;}public static int tonalForeground(int a,int b){return a-100;}}",
        "app/regram/appearance/SettingsIconStyle.java": helper,
        "IconTest.java": """import org.telegram.messenger.R;
            import app.regram.appearance.SettingsIconStyle;
            import android.widget.ImageView;
            public class IconTest {
                static void check(int filled,int outline){
                    for(int source:new int[]{filled,outline}){
                        assert SettingsIconStyle.iconResource(source,0)==source;
                        assert SettingsIconStyle.iconResource(source,1)==filled;
                        assert SettingsIconStyle.iconResource(source,2)==outline;
                    }
                    ImageView icon=new ImageView();
                    SettingsIconStyle.apply(icon,icon,outline,20,10,1);
                    assert icon.resource==filled && icon.background.shape==1;
                    assert icon.background.color==120 && icon.tint==-80;
                    SettingsIconStyle.apply(icon,icon,filled,20,10,2);
                    assert icon.resource==outline && icon.background.shape==0;
                    assert icon.tint==20 && icon.background.radius==14;
                }
                public static void main(String[] args){
                    CHECKS
                    for(int style=0;style<=2;style++) assert SettingsIconStyle.iconResource(-42,style)==-42;
                }
            }""".replace("CHECKS", checks),
    }
    for name, text in sources.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
    subprocess.run(["javac", "-d", str(tmp_path), *map(str, tmp_path.rglob("*.java"))], check=True, capture_output=True, text=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "IconTest"], check=True, capture_output=True, text=True)
