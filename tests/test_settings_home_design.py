"""Source/resource regression checks for the re:gram settings landing page.

These complement compilation; visual layout and TalkBack still need device testing.
"""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/regram/settings"
RES = ROOT / "TMessagesProj/src/main/res"


def source(name):
    return (JAVA / name).read_text()


def test_home_keeps_all_destinations_and_stable_row_links():
    home = source("OpenExteraSettingsActivity.java")
    for key in ("about", "categoriesHeader", "general", "appearance", "chats",
                "regramFeatures", "plugins", "other"):
        assert f'addRow("{key}"' in home
    for destination in ("OpenExteraGeneralActivity", "OpenExteraAppearanceActivity",
                        "OpenExteraChatsActivity", "RegramFeaturesActivity",
                        "OpenExteraOtherActivity", "OpenExteraCloudActivity"):
        assert f"new {destination}()" in home
    assert "new app.regram.plugins.ui.PluginsActivity()" in home
    assert 'return "exteraless";' in home
    assert "setOnSearchClickListener(v -> showSettingsSearchDialog())" in home
    assert "new app.regram.updater.UpdaterSheet(" in home


def test_groups_use_existing_section_renderer_and_user_radius():
    home = source("OpenExteraSettingsActivity.java")
    assert home.index('generalRow = addRow') < home.index('chatsRow = addRow')
    assert home.index('chatsRow = addRow') < home.index('featuresHeaderRow = addRow')
    assert home.index('featuresHeaderRow = addRow') < home.index('regramFeaturesRow = addRow')
    assert "AppearanceConfig.sectionRadius()" in home
    assert home.count("setTag(RecyclerListView.TAG_NOT_SECTION)") == 2
    assert "setCategory(" in home
    assert "TYPE_TEXT" in home  # Retains base adapter surface handling and long-press links.


def test_toolbar_uses_normal_insets_and_keeps_cloud_accessible():
    home = source("OpenExteraSettingsActivity.java")
    for legacy in ("setAddToContainer(false)", "setAlpha(0f)", "void onInsets("):
        assert legacy not in home
    assert ".setContentDescription(getString(R.string.RegramSettingsCloud))" in home
    assert "ViewCompat.setAccessibilityHeading(header, true)" in home


def test_category_layout_wraps_text_and_supports_rtl_and_accessibility():
    cell = source("SettingsCategoryCell.java")
    assert "setMinimumHeight(" in cell
    assert "setSingleLine(" not in cell
    assert "LocaleController.isRTL" in cell
    assert "setContentDescription(text" in cell
    assert "IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS" in cell
    assert 'info.setClassName("android.widget.Button")' in cell
    assert "Theme.getColor(" in cell
    assert "calculateLuminance(surface)" in cell
    draw = cell[cell.index("protected void onDraw("):cell.index("public void onInitializeAccessibilityNodeInfo(")]
    assert "new " not in draw  # Reuse Paint and Path on scroll.


def test_brand_preserves_shape_gesture_and_exposes_update_and_search_actions():
    header = source("AboutHeaderCell.java")
    for expected in ("IconPacksConfig.toggleSystemIconShape()", "ImageView.ScaleType.FIT_CENTER",
                     "R.drawable.regram_launcher_art", "return BuildConfig.VERSION_NAME;",
                     "version.setOnClickListener(listener)", "logo.setOnClickListener(listener)",
                     "search.setOnClickListener(listener)", "setCompoundDrawablesRelative("):
        assert expected in header
    assert header.count("setMinHeight(AndroidUtilities.dp(") == 2
    assert "ViewCompat.setAccessibilityHeading(title, true)" in header


def test_all_new_copy_is_localized_in_english_and_russian():
    documents = [ET.parse(RES / folder / "regram_settings_home.xml").getroot()
                 for folder in ("values", "values-ru")]
    translations = [{s.attrib["name"]: s.text for s in doc} for doc in documents]
    assert translations[0].keys() == translations[1].keys()
    for translation in translations:
        assert all(text and text.strip() for text in translation.values())
    used = set(re.findall(r"R\.string\.(RegramSettings\w+)",
                         source("OpenExteraSettingsActivity.java") + source("AboutHeaderCell.java")))
    assert used == translations[0].keys()
    ET.parse(RES / "drawable/regram_settings_features.xml")
