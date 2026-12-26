"""Removal guards: no dormant entry points, native bridge or channel downloads."""
import hashlib
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

from test_native_visual_settings import compile_run

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java"
NATIVE = ROOT / "TMessagesProj/jni"


def change_manifest():
    return json.loads((ROOT / "docs/changes/removed-features.json").read_text())


def test_explicit_removal_manifest_and_checksums():
    change = change_manifest()
    assert change["base_commit"] == "b6659fcb8ca165b7bd1d90f51cdd54429948ab5d"
    assert len(change["modified"]) == 20
    assert len(change["deleted"]) == 9
    imported = json.loads((ROOT / "docs/upstream/base-47694994594.json").read_text())
    from base_13ffa83 import updated_paths
    previous = {item["path"]: item["applied_sha256"] for item in imported["delta"]}
    integration = json.loads((ROOT / 'docs/changes/tgwsproxy.json').read_text())
    author = json.loads((ROOT / 'docs/changes/visual-author.json').read_text())
    shortcuts = json.loads((ROOT / 'docs/changes/plugins-tab-menu.json').read_text())
    features = json.loads((ROOT / 'docs/changes/features-links.json').read_text())
    share = json.loads((ROOT / 'docs/changes/plugin-share.json').read_text())
    actions = json.loads((ROOT / 'docs/changes/actions.json').read_text())
    history = json.loads((ROOT / 'docs/changes/history.json').read_text())
    defaults = json.loads((ROOT / 'docs/changes/defaults.json').read_text())
    follow_up = integration['modified'] + author['modified'] + shortcuts['modified'] + features['modified'] + share['modified'] + actions['modified'] + history['modified'] + defaults['modified']
    for item in change["modified"]:
        if item["path"] in previous:
            assert item["before_sha256"] == previous[item["path"]], item["path"]
        if item["path"] not in updated_paths:
            digest = item['sha256']
            for patch in follow_up:
                if patch['path'] == item['path']:
                    assert patch['before_sha256'] == digest
                    digest = patch['sha256']
            assert hashlib.sha256((ROOT / item["path"]).read_bytes()).hexdigest() == digest, item["path"]
        assert re.fullmatch(r"[0-9a-f]{64}", item["before_sha256"])
    for item in change["deleted"]:
        assert not (ROOT / item["path"]).exists(), item["path"]


def test_no_runtime_references_or_preferences_can_reactivate_removed_features():
    forbidden = ("TelegramWebSocket", "WebSocketPacketFramer", "WebSocketWarmPool", "RegramWs",
                 "regram_websocket", "regram_backdoor_plugins", "RecommendedPlugins",
                 "recommendedPluginsPromptShown", "RegramRecommended", "PlayerColorOverride",
                 "regramPlayerColor", "RegramPlayerColor", "RegramPlayerPreset", "RegramPlayerHex")
    for path in MAIN.rglob("*"):
        if not path.is_file() or path.suffix not in (".java", ".kt", ".py", ".xml", ".json"):
            continue
        data = path.read_text()
        for name in forbidden:
            assert name not in data, (path, name)
    build = (ROOT / "TMessagesProj/build.gradle").read_text()
    assert "GramWalletStreaming" in build
    wallet = (JAVA / "org/telegram/ui/Wallet/GramWalletStreaming.java").read_text()
    assert "com.neovisionaries.ws.client" in wallet
    defaults = json.loads((MAIN / "assets/regram/default-settings.json").read_text())
    assert defaults  # The rest of the default profile remains intact.


def test_native_socket_path_has_no_socketpair_readiness_or_jni_transport_callbacks():
    for path in [NATIVE / "TgNetWrapper.cpp", *(NATIVE / "tgnet").glob("*.cpp"), *(NATIVE / "tgnet").glob("*.h")]:
        data = path.read_text()
        for name in ("openTelegramWebSocket", "onTransportChanged", "webSocketTransport", "webSocketReady", "wsDc", "wsEligible"):
            assert name not in data, (path, name)
    connection = (NATIVE / "tgnet/Connection.cpp").read_text()
    assert "if (useSecret != 0)" in connection  # MTProxy obfuscation retained.
    assert "if (connectionType == ConnectionTypeProxy)" in connection
    socket = (NATIVE / "tgnet/ConnectionSocket.cpp").read_text()
    assert "if (events & EPOLLOUT)" in socket
    assert "if (err == EINTR) continue;" in socket  # Unrelated receive retry retained.
    manager = (JAVA / "org/telegram/tgnet/ConnectionsManager.java").read_text()
    assert "public static void setProxySettings(boolean enabled, ProxySettings settings)" in manager
    assert "native_setProxySettings" in manager


def test_other_features_and_manual_plugin_installation_remain():
    hub = (JAVA / "app/regram/settings/RegramFeaturesActivity.java").read_text()
    for name in ("NativeVisualSettingsActivity", "QuickThemeActivity", "BluetoothCallAudioSettingsActivity",
                 "TermuxBridgeActivity", "NativeDocumentSettingsActivity", "NativeSPenSettingsActivity"):
        assert "new " + name + "()" in hub
    visual = (JAVA / "app/regram/settings/NativeVisualSettingsActivity.java").read_text()
    for name in ("MonoColor UI", "AllLeft", "MentionAvatars", "new ChipFoldersActivity()"):
        assert name in visual
    plugins = (JAVA / "app/regram/plugins/ui/PluginsActivity.java").read_text()
    assert "PluginInstallHelper" in plugins
    assert "setEngineEnabled(enabling)" in plugins
    controller = (JAVA / "app/regram/plugins/PluginsController.java").read_text()
    assert "installPlugin(" in controller
    for locale in ("values", "values-ru", "values-ru-rRU"):
        for name in ("strings_regram.xml", "regram_native_visual.xml"):
            path = MAIN / "res" / locale / name
            if path.exists():
                ET.parse(path)


def _method(source, signature):
    start = source.index(signature)
    body = source.index("{", start)
    depth = 1
    end = body + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


def test_actual_player_theme_and_monet_colors_without_custom_override(tmp_path):
    colors = (JAVA / "app/regram/player/PlayerColors.java").read_text()
    methods = "\n".join(_method(colors, signature) for signature in (
        "public static int noCoverSeed(", "public static int fallbackSeed("))
    harness = """
class Color { static int alpha(int color) { return color >>> 24; } }
class Build { static class VERSION { static int SDK_INT = 30; } }
class Theme {
 interface ResourcesProvider {}
 static final int key_featuredStickers_addButton = 1;
 static int color; static ThemeInfo active;
 static int getColor(int key, ResourcesProvider provider) { return color; }
 static ThemeInfo getActiveTheme() { return active; }
 static class ThemeInfo { boolean monet; boolean isMonet() { return monet; } }
}
class MonetHelper { static Integer color; static Integer getColorOrNull(String key) { return color; } }
public class PlayerThemeTest {
METHODS
 public static void main(String[] args) {
  Theme.color = 0; assert fallbackSeed(null) == 0xff4285f4;
  Theme.color = 0x80123456; assert fallbackSeed(null) == 0xff123456;
  assert noCoverSeed(null) == 0xff123456;
  Build.VERSION.SDK_INT = 31; Theme.active = new Theme.ThemeInfo(); Theme.active.monet = true;
  MonetHelper.color = 0xffabcdef; assert noCoverSeed(null) == 0xffabcdef;
  MonetHelper.color = null; assert noCoverSeed(null) == 0xff123456;
  MonetHelper.color = 0x00123456; assert noCoverSeed(null) == 0xff123456;
  Theme.active.monet = false; MonetHelper.color = 0xffabcdef;
  assert noCoverSeed(null) == 0xff123456;
 }
}
""".replace("METHODS", methods)
    compile_run(tmp_path, {"PlayerThemeTest.java": harness}, "PlayerThemeTest")
