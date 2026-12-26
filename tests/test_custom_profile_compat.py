"""Host-side checks for the Custom Profile 2.0 reflective UI contract."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"


def test_old_glass_names_delegate_to_current_sources():
    sources = JAVA / "ui/Components/blur3/source"
    interface = (sources / "BlurredBackgroundSource.java").read_text()
    color = (sources / "BlurredBackgroundSourceColor.java").read_text()
    render_node = (sources / "BlurredBackgroundSourceRenderNode.java").read_text()
    assert "interface BlurredBackgroundSource extends GlassSource" in interface
    assert "extends GlassSourceColor implements BlurredBackgroundSource" in color
    assert "extends GlassSourceRenderNode implements BlurredBackgroundSource" in render_node
    assert "public BlurredBackgroundSourceRenderNode(BlurredBackgroundSource fallbackSource)" in render_node
    assert "public BlurredBackgroundSource getFallbackSource()" in render_node
    assert re.search(r"super\.endRecording\(\);\s*(?://[^\n]*\n\s*)?invalidateDisplayListForDrawables\(\);", render_node)
    # This method moved out of the package already kept for plugin reflection.
    rules = (ROOT / "TMessagesProj/proguard-rules.pro").read_text()
    assert "-keep class org.telegram.ui.** { *; }" in rules
    assert re.search(r"-keepclassmembers class org\.telegram\.utils\.glass\.GlassDrawable\s*\{\s*public void setSourceOffset\(float, float\);", rules)


def test_only_custom_profile_uses_hookable_sections_on_the_profile_screen():
    profile = (JAVA / "ui/ProfileActivity.java").read_text()
    assert "updateProfileSectionRenderer();\n        listView.setSections();" in profile
    assert "plugins.getPlugin(BundledCustomProfile.ID)" in profile
    assert "listView.setLegacySections(customProfile != null && customProfile.isEnabled() && plugins.isEngineEnabled())" in profile
    assert "if (id == NotificationCenter.pluginsUpdated) {\n            updateProfileSectionRenderer();" in profile
    for operation in ("addWeakObserver", "removeObserver"):
        assert f"{operation}(this, NotificationCenter.pluginsUpdated)" in profile
    sections = (JAVA / "ui/Components/RecyclerListView.java").read_text()
    assert "this::drawBackgroundRect" in sections
    assert "((RecyclerListView) parent).drawSectionsBackgrounds(c);" in sections


def test_profile_keeps_banner_bounds_and_live_color_available_for_reflection():
    profile = (JAVA / "ui/ProfileActivity.java").read_text()
    glass = (JAVA / "utils/glass/BaseFragmentSimpleGlass.java").read_text()
    assert "private final Rect blurBounds = new Rect();" in profile
    assert "blurBounds.set(0, y1, getMeasuredWidth(), (int) v);" in profile
    assert "private GlassSourceColor iBlur3SourceColor;" in profile
    assert "iBlur3SourceColor = glass.getBackgroundColorSource();" in profile
    assert "return glassBackgroundSourceColor;" in glass
    assert "glassEngine.addColorSource(glassBackgroundSourceColor, themedColor);" in glass
