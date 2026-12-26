"""13.4.3 pinned import and Regram integration contracts; not device validation."""
import ast
import hashlib
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java"


def manifest():
    return json.loads((ROOT / "docs/upstream/base-47694994594.json").read_text())


def test_exact_actions_revision_and_imported_bytes():
    current = manifest()
    previous = json.loads((ROOT / "docs/upstream/base-46301415876.json").read_text())
    assert current["actions_run"].endswith("/47694994594")
    assert current["upstream_commit"] == "b6659fcb8ca165b7bd1d90f51cdd54429948ab5d"
    assert current["previous_commit"] == previous["upstream_commit"]
    assert current["actions_conclusion"] == "success"
    assert (current["base_version"], current["base_version_code"], current["api_layer"]) == ("13.4.3", 7403, 236)
    assert len(current["delta"]) == 2150
    assert len(current["deletions"]) == 5065
    assert [item["path"] for item in current["excluded"]] == ["README.md"]
    removal = json.loads((ROOT / "docs/changes/removed-features.json").read_text())
    from base_13ffa83 import updated_paths, deleted_paths
    changed = {item["path"] for item in removal["modified"]} | updated_paths
    changes = [item for name in ('actions', 'looks', 'motion', 'history', 'templates', 'sound', 'external-listens')
               for item in json.loads((ROOT / f'docs/changes/{name}.json').read_text())['modified']]
    def after_actions(path, digest):
        for change in changes:
            if change['path'] == path:
                assert change['before_sha256'] == digest, path
                digest = change['sha256']
        return digest
    for item in current["delta"]:
        if item["path"] in deleted_paths:
            continue
        path = ROOT / item["path"]
        data = path.read_bytes()
        if item["path"] not in changed:
            assert hashlib.sha256(data).hexdigest() == after_actions(item['path'], item['applied_sha256']), item['path']
        assert re.fullmatch(r"[0-9a-f]{64}", item["upstream_sha256"])
        assert not re.search(rb"^<<<<<<< |^>>>>>>> ", data, re.M), item["path"]
        if path.suffix == ".py":
            tree = ast.parse(data, filename=str(path))
            names = [n.name for n in tree.body if isinstance(n, (ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef))]
            assert len(names) == len(set(names)), item["path"]
    for name, checksum in current["local_integration_sha256"].items():
        if name not in updated_paths:
            assert hashlib.sha256((ROOT / name).read_bytes()).hexdigest() == after_actions(name, checksum), name
    for item in current["deletions"]:
        # Vendored WebRTC is now a gitlink and may contain identically named source files.
        if not any(item["path"].startswith(pin + "/") for pin in current["gitlinks"]):
            assert not (ROOT / item["path"]).is_file(), item["path"]
    assert not (JAVA / "app/exteraless").exists()
    assert not (MAIN / "kotlin/app/exteraless").exists()


def test_native_pins_match_restore_script_and_index():
    current = manifest()
    restore = (ROOT / "tools/restore_submodules.sh").read_text()
    pins = dict(re.findall(r"^fetch_one\s+(\S+)\s+\S+\s+([0-9a-f]{40})", restore, re.M))
    assert len(pins) == 23
    assert pins == current["gitlinks"]
    assert "TMessagesProj/jni/third_party/wamr" not in pins
    assert "TMessagesProj/lib/jlatexmath" not in pins
    assert "TMessagesProj_Modules/jlatexmath" in pins
    if (ROOT / ".git").exists():
        raw = subprocess.check_output(["git", "ls-files", "--stage"], cwd=ROOT, text=True)
        actual = {path: sha for sha, path in re.findall(r"^160000 ([0-9a-f]{40}) 0\t(.+)$", raw, re.M)}
        assert actual == pins


def test_modular_webrtc_preserves_hd_bluetooth_and_native_startup_checks():
    device = (JAVA / "org/telegram/messenger/voip/CallAudioDevice.java").read_text()
    assert "if (BluetoothMediaAudio.isActive()) mode = MODE_JAVA;" in device
    assert "BluetoothMediaAudio.playbackAttributes(playoutUsage)" in device
    assert "BluetoothMediaAudio.recordingSource(" in device
    sdk = ROOT / "TMessagesProj_Modules/webrtc/src/main/java/org/webrtc/audio"
    assert "AudioDeviceRoutingHooks.bindPlayback(audioTrack)" in (sdk / "WebRtcAudioTrack.java").read_text()
    record = (sdk / "WebRtcAudioRecord.java").read_text()
    assert record.index("!AudioDeviceRoutingHooks.bindMicrophone(audioRecord)") < record.index("effects.enable(audioRecord.getAudioSessionId())")
    assert "Phone microphone routing failed." in record
    instance = (JAVA / "org/telegram/messenger/voip/NativeInstance.java").read_text()
    assert "aspectRatio, audioDeviceMode, opusDnnWeightsPath)" in instance
    assert "if (instance.nativePtr == 0)" in instance
    service = (JAVA / "org/telegram/messenger/voip/VoIPService.java").read_text()
    assert "Instance.selectVersion(privateCall.protocol.library_versions)" in service
    assert "compareLibraryVersions(libraryVersion," in service
    assert "NativeInstance.setOwnAudioLevelMeter(true);" in service


def test_reflection_callbacks_keep_attribution_and_local_compatibility():
    loader = (MAIN / "python/extera_utils/plugin_loader.py").read_text()
    assert "proxy._regram_callable = _owned_callable(fn)" in loader
    assert "return self._regram_callable(*args)" in loader
    assert "seal_reflection_policy()" in loader
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
    assert "org.telegram.messenger.FeedReports.pendingLink.left();" in chat
    assert "resetPenInput();\n        super.onPause();" in chat
    assert not (JAVA / "org/telegram/tgnet/TelegramWebSocketTransport.java").exists()
    assert (JAVA / "app/regram/music/MusicActivity.java").is_file()
    proguard = (ROOT / "TMessagesProj/proguard-rules.pro").read_text()
    assert "org.webrtc" in proguard
    keep = (MAIN / "res/raw/tg_keep.xml").read_text()
    assert "tools:keep=" in keep


def test_gallery_and_player_use_new_models_without_losing_local_state():
    pill = (JAVA / "app/regram/pillstack/pills/BasePill.java").read_text()
    assert "isAppForeground() && getVisibility() == VISIBLE" in pill
    assert "!stackVisible || getVisibility() != VISIBLE || getRefreshInterval() <= 0" in pill
    gallery = (JAVA / "org/telegram/ui/Components/ChatAttachAlertPhotoLayout.java").read_text()
    assert "Integer.compare(o2.size(), o1.size())" in gallery
    assert "Integer.compare(o2.photos.size(), o1.photos.size())" not in gallery
    assert "final int artWidth = placeholderDrawable.getIntrinsicWidth();" in gallery
    player = (JAVA / "app/regram/player/PlayerQueueSheet.java").read_text()
    update = player.split("void updateState(MessageObject playingItem)", 1)[1].split("void updateColors()", 1)[0]
    assert "message == playingItem" in update
    assert "isCurrent = current;" in update
    assert "equalizer.setPlaying(current && !MediaController.getInstance().isMessagePaused())" in update
    tabs = (JAVA / "org/telegram/ui/Components/glass/GlassTabView.java").read_text()
    assert "R.drawable.regram_settings_plugins_filled" in tabs
    assert (MAIN / "res/drawable/regram_settings_plugins_filled.xml").is_file()
