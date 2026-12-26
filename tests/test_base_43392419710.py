"""13.2.2 provenance and merge guards; these are not Android runtime tests."""
import hashlib
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java"


def text(path):
    return (ROOT / path).read_text()


def test_pinned_actions_snapshot():
    manifest = json.loads(text("docs/upstream/base-43392419710.json"))
    assert manifest["actions_run"].endswith("/43392419710")
    assert manifest["upstream_commit"] == "31a35e4683fb420ee782cdd32f36aea812bf756c"
    assert manifest["previous_commit"] == "c83765c4151d50ba514325ddf0a3262769729dc6"
    assert (manifest["base_version"], manifest["base_version_code"], manifest["api_layer"]) == ("13.2.2", 7303, 233)
    assert len(manifest["delta"]) == 1147
    assert len(manifest["deletions"]) == 55
    # Keep the original import manifest intact. Follow-ups are covered by
    # test_back_gesture_rendering.py, test_custom_profile_compat.py, test_floating_toolbar.py,
    # test_music_library.py, test_player_artwork_delivery.py, test_regram_versioning.py,
    # test_lyrics_sources.py and test_spring_navigation.py.
    # Explicit paths only: do not exempt entire packages or rewrite the upstream hashes.
    follow_up_patches = {
        "gradle.properties",
        "TMessagesProj/build.gradle",
        "TMessagesProj/proguard-rules.pro",
        f"{JAVA.relative_to(ROOT)}/tw/nekomimi/nekogram/helpers/SettingsHelper.java",
        *(f"{JAVA.relative_to(ROOT)}/app/regram/{path}" for path in (
            "settings/OpenExteraAppearanceActivity.java",
            "player/AudioFileCover.java",
            "player/PlayerArtwork.java",
            "player/PlayerArt.java",  # Native online-track cover URLs, test_music_online.py.
            "player/LyricsView.java",  # Updated online-search consent, test_lyrics_sources.py.
            "player/OnlineLyrics.java",  # Provider selection and isolated caches, test_lyrics_sources.py.
        )),
        *(f"{JAVA.relative_to(ROOT)}/org/telegram/{path}" for path in (
            "messenger/MediaController.java",
            "messenger/NotificationCenter.java",
            "ui/ActionBar/ActionBarLayout.java",
            "ui/Components/glass/GlassTabView.java",
            "ui/SettingsActivity.java",
            "ui/Cells/DialogCell.java",
            "ui/DialogsActivity.java",
            "ui/MainTabsActivity.java",
            "ui/ProfileActivity.java",
            "ui/StatisticActivity.java",
            "utils/glass/BaseFragmentSimpleGlass.java",
            "utils/glass/source/GlassSourceColor.java",
            "utils/glass/source/GlassSourceRenderNode.java",
        )),
    }
    restored_shims = {
        f"{JAVA.relative_to(ROOT)}/org/telegram/ui/Components/blur3/source/BlurredBackgroundSource{suffix}.java"
        for suffix in ("", "Color", "RenderNode")
    }
    # The next import covers its explicit changed paths with fresh checksums.
    current = json.loads(text("docs/upstream/base-46301415876.json"))
    advanced = {item["path"] for item in current["delta"]}
    latest = json.loads(text("docs/upstream/base-47694994594.json"))
    advanced.update(item["path"] for item in latest["delta"])
    removal = json.loads(text("docs/changes/removed-features.json"))
    advanced.update(item["path"] for item in removal["modified"])
    removed = {item["path"] for item in latest["deletions"]}
    from base_13ffa83 import updated_paths, deleted_paths
    advanced.update(updated_paths)
    removed.update(deleted_paths)
    features = [item for name in ('features-links', 'actions', 'looks', 'motion', 'history', 'templates', 'sound', 'external-listens')
                for item in json.loads(text(f'docs/changes/{name}.json'))['modified']]
    for item in manifest["delta"]:
        if item["path"] in removed:
            if not any(item["path"].startswith(pin + "/") for pin in latest["gitlinks"]):
                assert not (ROOT / item["path"]).exists(), item["path"]
            continue
        data = (ROOT / item["path"]).read_bytes()
        if item["path"] not in follow_up_patches and item["path"] not in advanced:
            digest = item['applied_sha256']
            for patch in features:
                if patch['path'] == item['path']:
                    assert patch['before_sha256'] == digest
                    digest = patch['sha256']
            assert hashlib.sha256(data).hexdigest() == digest, item["path"]
        assert not re.search(rb"^<<<<<<< |^>>>>>>> ", data, re.M), item["path"]
    for item in manifest["deletions"]:
        assert (ROOT / item["path"]).exists() == (item["path"] in restored_shims or item["path"] in advanced), item["path"]
    assert len(manifest["gitlinks"]) == 18
    pins = dict(re.findall(r"^fetch_one\s+(\S+)\s+\S+\s+([0-9a-f]{40})", text("tools/restore_submodules.sh"), re.M))
    assert pins == latest["gitlinks"]
    for path, sha in manifest["gitlinks"].items():
        if path not in current["changed_gitlinks"] and path not in latest["changed_gitlinks"] and path not in latest["removed_gitlinks"]:
            assert pins[path] == sha
    restore = text("tools/restore_submodules.sh")
    assert "submodule update --init --depth 1 --" in restore
    assert "packages/ios/Sources/CQuickJS/quickjs" in restore


def test_widget_service_remains_isolated_and_native_library_separate():
    android = "{http://schemas.android.com/apk/res/android}"
    manifest = ET.parse(MAIN / "AndroidManifest.xml").getroot()
    service = next(s for s in manifest.findall("application/service") if s.get(android + "name") == "org.telegram.utils.twidget.WidgetEngineService")
    assert service.get(android + "isolatedProcess") == "true"
    assert service.get(android + "exported") == "false"
    assert service.get(android + "process") == ":widgets"
    cmake = text("TMessagesProj/jni/CMakeLists.txt")
    assert "add_library(twidget SHARED" in cmake
    assert "twidget_client_sources(${NATIVE_LIB})" in cmake
    assert "add_library(prisma STATIC IMPORTED)" not in cmake
    gradle = text("TMessagesProj/build.gradle")
    assert "aidl true" in gradle
    assert "'DEBUG_PRIVATE_VERSION', 'false'" in gradle
    assert (MAIN / "aidl/org/telegram/utils/twidget/IWidgetEngine.aidl").is_file()


def test_allleft_follows_extracted_presentation_helpers_but_not_authorization():
    cells = JAVA / "org/telegram/ui/Cells"
    for name in ("Audio", "BotButtons", "Contact", "FactCheck", "LinkPreview", "Location", "PhoneCall", "Poll", "TransitionParams"):
        source = (cells / f"ChatMessage{name}.java").read_text()
        assert ".isOutOwnerForLayout()" in source, name
    poll = (cells / "ChatMessagePoll.java").read_text()
    assert "!cell.currentMessageObject.isOutOwner() && cell.currentMessageObject.getDialogId() >= 0 && !media.todo.others_can_complete" in poll
    assert "quoteHighlight.paint.setColor" in poll
    assert "cell.currentMessageObject.isOutOwnerForLayout() && !cell.currentMessageObject.preview" in poll
    model = (JAVA / "org/telegram/messenger/MessageObject.java").read_text()
    assert "compactIn = generatedWithCompactMode && !isOutOwnerForLayout()" in model
    assert "compactCode = isCompactMode() && !isOutOwnerForLayout()" in model


def test_single_profile_title_keeps_local_badge_lifecycle():
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "private SimpleTextView nameTextView;" in profile
    assert "nameTextView[a]" not in profile
    clear = profile.index("SupporterBadges.clear(nameTextView)")
    decorate = profile.index("SupporterBadges.decorate(nameTextView, user.id, currentAccount)")
    assert clear < decorate
    assert "addWeakObserver(this, NotificationCenter.pluginMenuItemsUpdated)" in profile


def test_new_and_local_native_transports_coexist():
    cmake = text("TMessagesProj/jni/CMakeLists.txt")
    assert "twidget" in cmake
    assert not (JAVA / "org/telegram/tgnet/TelegramWebSocketTransport.java").exists()
    assert "openTelegramWebSocket" not in text("TMessagesProj/jni/tgnet/ConnectionSocket.cpp")
    native = text("TMessagesProj/jni/tgnet/ConnectionsManager.cpp")
    assert "#define MAX_CAPTCHA_CHECKS 5" in text("TMessagesProj/jni/tgnet/Defines.h")
    assert "isMessageIdTimeValid(messageId)" in native
    assert (JAVA / "org/telegram/utils/pip").is_dir()
    assert not (JAVA / "org/telegram/messenger/pip/PipSource.java").exists()
