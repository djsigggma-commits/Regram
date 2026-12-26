"""Pinned 13.3.1 import and local integration guards (not device validation)."""
import ast
import hashlib
import json
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java"


def text(path):
    return (ROOT / path).read_text()


def manifest():
    return json.loads(text("docs/upstream/base-46301415876.json"))


def test_exact_successful_actions_commit_and_checksums():
    current = manifest()
    previous = json.loads(text("docs/upstream/base-43392419710.json"))
    assert current["actions_run"] == "https://github.com/exteraless/exteraless/actions/runs/46301415876"
    assert current["upstream_commit"] == "996db78c7bba8c6fc4e33d85ede9db21141aa12a"
    assert current["previous_commit"] == previous["upstream_commit"]
    assert current["actions_conclusion"] == "success"
    assert (current["base_version"], current["base_version_code"], current["api_layer"]) == ("13.3.1", 7346, 234)
    assert len(current["delta"]) == 406
    assert current["deletions"] == []
    assert len(current["excluded"]) == 3
    assert {item["path"] for item in current["excluded"]} == {
        ".github/scripts/send_apk.py", ".github/workflows/release.yml", ".gitignore"}
    latest = json.loads(text("docs/upstream/base-47694994594.json"))
    advanced = {item["path"] for item in latest["delta"]}
    removal = json.loads(text("docs/changes/removed-features.json"))
    advanced.update(item["path"] for item in removal["modified"])
    removed = {item["path"] for item in latest["deletions"]}
    from base_13ffa83 import updated_paths, deleted_paths
    advanced.update(updated_paths)
    removed.update(deleted_paths)
    colors = {change['path']: change for change in json.loads(text('docs/changes/allleft-colors.json'))['modified']}
    for item in current["delta"]:
        if item["path"] in advanced or item["path"] in removed:
            continue  # Exact paths are validated by the next pinned import.
        data = (ROOT / item["path"]).read_bytes()
        expected = item['applied_sha256']
        if item['path'] in colors:
            change = colors[item['path']]
            assert change['before_sha256'] == expected
            expected = change['sha256']
        assert hashlib.sha256(data).hexdigest() == expected, item['path']
        assert re.fullmatch(r"[0-9a-f]{64}", item["upstream_sha256"])
        assert not re.search(rb"^<<<<<<< |^>>>>>>> ", data, re.M), item["path"]
    assert not (JAVA / "app/exteraless").exists()
    assert not (MAIN / "kotlin/app/exteraless").exists()


def test_all_native_pins_and_speech_archives():
    current = manifest()
    pins = dict(re.findall(r"^fetch_one\s+(\S+)\s+\S+\s+([0-9a-f]{40})", text("tools/restore_submodules.sh"), re.M))
    assert len(current["gitlinks"]) == 20
    latest = json.loads(text("docs/upstream/base-47694994594.json"))
    assert len(pins) == 23
    assert pins == latest["gitlinks"]
    assert current["changed_gitlinks"] == {
        "TMessagesProj/jni/twidget/twidget": "d6eabf23422242966d096ec197520645235a38e2",
        "TMessagesProj/jni/twidget/widget-sandbox": "6623c343364d83c8d4029e7544ef62b11aa2f4be",
        "TMessagesProj/jni/tinyasr": "5a2c07675873c822163529cd90cdb9afadfebd7f",
        "TMessagesProj/jni/tinylid": "68b7c9df54c457ace0e001d5edc4e6729984affa",
    }
    if (ROOT / ".git").exists():
        raw = subprocess.check_output(["git", "ls-files", "--stage"], cwd=ROOT, text=True)
        actual = dict((path, sha) for sha, path in re.findall(r"^160000 ([0-9a-f]{40}) 0\t(.+)$", raw, re.M))
        assert actual == pins
    for abi in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64"):
        # 13.4.3 bundles the speech, lottie and wallet Rust libraries in tgrust.
        archive = ROOT / f"TMessagesProj/jni/prebuild/lib/{abi}/libtgrust.a"
        assert archive.read_bytes().startswith(b"!<arch>\n")
    cmake = text("TMessagesProj/jni/CMakeLists.txt")
    assert "add_library(tgrust STATIC IMPORTED)" in cmake
    for lib in ("tinyasr", "tinylid"):
        assert f"PRIVATE {lib}_jni.c" in cmake
    assert current["nested_gitlinks"]["TMessagesProj/jni/twidget/widget-sandbox/packages/ios/Sources/CQuickJS/quickjs"] == "fbc91d85432b967d5ad112308e6c752f7b5a9417"


def test_widget_isolation_and_local_privacy_are_preserved():
    android = "{http://schemas.android.com/apk/res/android}"
    app = ET.parse(MAIN / "AndroidManifest.xml").getroot().find("application")
    service = next(s for s in app.findall("service") if s.get(android + "name") == "org.telegram.utils.twidget.WidgetEngineService")
    assert service.get(android + "isolatedProcess") == "true"
    assert service.get(android + "exported") == "false"
    assert service.get(android + "process") == ":widgets"
    utils = (JAVA / "org/telegram/messenger/AndroidUtilities.java").read_text()
    assert "dispatchOpenFile(f, fileName, mimeType, message, activity, null, account)" in utils
    assert "NativeDocViewer.tryOpen(activity, f, fileName, mimeType, nativeProtected, account)" in utils
    assert "message.messageOwner.noforwards" in utils
    assert "isPeerNoForwards(message.getDialogId())" in utils
    cell = (JAVA / "org/telegram/ui/Cells/ChatMessageCell.java").read_text()
    assert "mo.isOutOwnerForLayout() ? Theme.key_chat_outSpokenWord" in cell
    assert not (JAVA / "org/telegram/tgnet/TelegramWebSocketTransport.java").exists()
    assert (JAVA / "app/regram/music/MusicActivity.java").is_file()


def test_unread_banner_keeps_custom_chip_height_and_folder_placement():
    tabs = (JAVA / "org/telegram/ui/Components/FilterTabsView.java").read_text()
    dialogs = (JAVA / "org/telegram/ui/DialogsActivity.java").read_text()
    assert "nativeChips() ? app.regram.appearance.PluginStyles.barHeight() : TABS_HEIGHT_DP" in tabs
    assert "listView.getLayoutParams().height = tabsHeight" in tabs
    assert "setVerticalMargins(unreadOnlyBanner, tabsHeight, 0)" in tabs
    assert "final int desiredHeight = getTabsHeightWithBanner()" in tabs
    assert "height - getPaddingTop() - getPaddingBottom() - bannerHeight" in tabs
    assert dialogs.count("filterTabsView.getTabsHeightWithBanner()") == 2
    assert "filterTabsView.setNativeFolderChips(true)" in dialogs
    assert "AppearanceConfig.foldersAtTop()" in dialogs
    assert "getBottomFoldersPadding() - filterTabsView.getTop()" in dialogs


def test_python_sources_are_parseable_and_have_no_duplicate_top_level_definitions():
    for item in manifest()["delta"]:
        path = ROOT / item["path"]
        if path.suffix != ".py":
            continue
        tree = ast.parse(path.read_text(), filename=str(path))
        names = [node.name for node in tree.body if isinstance(node, (ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef))]
        assert len(names) == len(set(names)), path
