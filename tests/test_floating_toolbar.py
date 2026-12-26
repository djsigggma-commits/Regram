"""Native toolbar integration, settings and vector data. Geometry also runs in test_bottom_dock_visuals."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
JAVA = MAIN / "java"


def test_toolbar_and_rounded_cards_are_independent_opt_in_settings():
    config = (JAVA / "tw/nekomimi/nekogram/NekoConfig.java").read_text()
    for name in ("RegramRoundedDialogCards", "RegramFloatingToolbar"):
        assert f'addConfig("{name}", configTypeBool, false)' in config
    settings = (JAVA / "app/regram/settings/FloatingToolbarSettingsActivity.java").read_text()
    navigation = (JAVA / "app/regram/settings/OpenExteraAppNavigationActivity.java").read_text()
    assert "presentFragment(new FloatingToolbarSettingsActivity())" in navigation
    assert "NekoConfig.regramRoundedDialogCards, this::updateVisibility" in settings
    assert "NekoConfig.regramFloatingToolbar, this::updateVisibility" in settings
    assert "rebuildAllFragmentViews(false, false)" in settings
    for old_setting in ("setBottomNavigationMode", "newNavigationBarStyle", "iosNavigationBarStyle", "getHideBottomNavigationBar"):
        assert old_setting not in settings  # disabling the overlay must restore the pre-existing choice


def test_toolbar_reuses_main_navigation_and_only_replaces_chats_action_button():
    tabs = (JAVA / "org/telegram/ui/MainTabsActivity.java").read_text()
    dialogs = (JAVA / "org/telegram/ui/DialogsActivity.java").read_text()
    assert tabs.count("v -> onMainTabClick(tabIndex)") == 2
    assert "FloatingToolbarStyle.isActive() ? new FloatingToolbarView" in tabs
    assert "Math.abs(viewPager.getPositionAnimated() - getPositionChats())" in tabs
    assert "NekoConfig.regramToolbarHaptics.Bool() && !NekoConfig.disableVibration.Bool()" in tabs
    assert "presentFragment(new app.regram.plugins.ui.PluginsActivity())" in tabs
    assert "presentFragment(new ProxyListActivity())" in tabs
    assert "dialogsActivity.openNewChatFromToolbar()" in tabs
    assert "setButtonVisible(isVisible && !usesFloatingToolbarFab(), animated)" in dialogs
    assert "return hasMainTabs && folderId == 0 && communityId == 0 && !onlySelect" in dialogs


def test_rounding_only_affects_dialog_row_drawing():
    cell = (JAVA / "org/telegram/ui/Cells/DialogCell.java").read_text()
    card = cell.split("final boolean roundedCard", 1)[1].split("int backgroundColor", 1)[0]
    assert "parentFragment.hasRoundedDialogCards()" in card
    assert "translationX == 0f && cornerProgress == 0f" in card
    assert "canvas.drawRoundRect" in card
    assert "canvas.clip" not in card
    assert "setPadding" not in card
    assert cell.count("FloatingToolbarStyle.cardRadius()") == 1


def test_picker_contains_35_distinct_shapes_and_no_plugin_loader():
    data = ET.parse(MAIN / "res/values/regram_toolbar_shapes.xml")
    paths = [item.text for item in data.find("string-array[@name='RegramToolbarShapePaths']")]
    assert len(set(paths)) == len(paths) == 35
    assert all(re.fullmatch(r"M[\d.,-]+(?:C[\d.,-]+)+Z", path) for path in paths)
    for locale in ("values", "values-ru"):
        names = ET.parse(MAIN / f"res/{locale}/regram_toolbar_shapes.xml")
        assert len(names.find("string-array[@name='RegramToolbarShapeNames']")) == len(paths)
    for source in (
        "app/regram/settings/FloatingToolbarSettingsActivity.java",
        "app/regram/appearance/FloatingToolbarView.java",
        "app/regram/appearance/FloatingToolbarStyle.java",
        "app/regram/appearance/ToolbarFabDrawable.java",
    ):
        code = (JAVA / source).read_text()
        for loader in ("DexClassLoader", "java.lang.reflect", "XC_MethodHook"):
            assert loader not in code
