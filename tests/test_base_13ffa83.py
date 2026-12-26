"""Release provenance and integration checks for Telegram 13.4.6."""
from collections import Counter
import hashlib
import json
from pathlib import Path
import re

from base_13ffa83 import manifest, updated_paths, deleted_paths

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'TMessagesProj/src/main'


def test_release_and_applied_files():
    previous = json.loads((ROOT / 'docs/upstream/base-47694994594.json').read_text())
    assert manifest['release'] == 'https://github.com/exteraless/exteraless/releases/tag/ci-13ffa83'
    assert manifest['upstream_commit'] == '13ffa838d1cc8ac34a297913e44b6fd6c8cb8516'
    assert manifest['previous_commit'] == previous['upstream_commit']
    assert (manifest['base_version'], manifest['base_version_code'], manifest['api_layer']) == ('13.4.6', 7421, 237)
    assert manifest['gitlinks'] == previous['gitlinks'] and not manifest['changed_gitlinks']
    assert {item['path'] for item in manifest['excluded']} == {
        '.github/scripts/build_release_notes.py', '.github/scripts/send_apk.py', '.github/workflows/release.yml',
        'BUILDING.md', 'README.md', 'README.ru.md'}
    items = manifest['delta'] + manifest['deletions'] + manifest['excluded']
    assert len({item['path'] for item in items}) == 1339
    assert Counter(item['status'] for item in items) == {'M': 589, 'A': 70, 'D': 680}
    assert len(deleted_paths) == 680 and deleted_paths.isdisjoint(updated_paths)
    for path in deleted_paths:
        assert not (ROOT / path).exists(), path
    expected = dict(manifest['local_integration_sha256'])
    for item in manifest['delta']:
        path = item['path']
        assert path == item['upstream_path'].replace('app/exteraless/', 'app/regram/')
        assert re.fullmatch('[a-f0-9]{64}', item['upstream_sha256'])
        assert path not in expected
        expected[path] = item['applied_sha256']
    assert len(manifest['delta']) == 653
    # Later local changes retain the pre-change checksum chain.
    integration = json.loads((ROOT / 'docs/changes/tgwsproxy.json').read_text())
    settings = json.loads((ROOT / 'docs/changes/tgws-settings.json').read_text())
    colors = json.loads((ROOT / 'docs/changes/allleft-colors.json').read_text())
    shortcuts = json.loads((ROOT / 'docs/changes/plugins-tab-menu.json').read_text())
    credits = json.loads((ROOT / 'docs/changes/credits.json').read_text())
    features = json.loads((ROOT / 'docs/changes/features-links.json').read_text())
    share = json.loads((ROOT / 'docs/changes/plugin-share.json').read_text())
    actions = json.loads((ROOT / 'docs/changes/actions.json').read_text())
    motion = json.loads((ROOT / 'docs/changes/motion.json').read_text())
    history = json.loads((ROOT / 'docs/changes/history.json').read_text())
    templates = json.loads((ROOT / 'docs/changes/templates.json').read_text())
    sound = json.loads((ROOT / 'docs/changes/sound.json').read_text())
    external_listens = json.loads((ROOT / 'docs/changes/external-listens.json').read_text())
    for item in integration['modified'] + settings['modified'] + colors['modified'] + shortcuts['modified'] + credits['modified'] + features['modified'] + share['modified'] + actions['modified'] + motion['modified'] + history['modified'] + templates['modified'] + sound['modified'] + external_listens['modified']:
        path = item['path']
        if path in expected:
            assert item['before_sha256'] == expected[path], path
            expected[path] = item['sha256']
    for path, digest in expected.items():
        data = (ROOT / path).read_bytes()
        assert hashlib.sha256(data).hexdigest() == digest, path
        assert not re.search(rb'^<<<<<<< |^>>>>>>> ', data, re.M), path


def test_startup_profiles_and_widget_archives():
    for name in ('baseline-prof.txt', 'startup-prof.txt'):
        profile = (MAIN / 'baselineProfiles' / name).read_text()
        assert 'Lapp/regram/' in profile and 'Lapp/exteraless/' not in profile
    for abi in ('arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64'):
        archive = ROOT / 'TMessagesProj/jni/prebuild/lib' / abi / 'libtwidget_rust.a'
        with archive.open('rb') as stream:
            assert stream.read(8) == b'!<arch>\n'


def test_news_and_local_tabs_have_separate_indices_and_one_feed_slot():
    tabs = (MAIN / 'java/org/telegram/ui/MainTabsActivity.java').read_text()
    indices = dict(re.findall(r'private static final int (INDEX_\w+) = (\d+);', tabs))
    assert set(indices.values()) == set(map(str, range(9))) and len(indices) == 9
    assert 'tabs = new GlassTabView[INDEX_NEWS + 1]' in tabs
    assert int(indices['INDEX_NEWS']) == max(map(int, indices.values()))
    assert 'AppearanceConfig.showFeedTab() && getMessagesController().newsFeedAllowed()' in tabs
    assert 'AppearanceConfig.showFeedTab() && !isOfficialNewsTabEnabled()' in tabs
    for name in ('NEWS', 'FEED', 'MUSIC', 'PLUGINS'):
        assert f'tabs[INDEX_{name}] = GlassTabView.createMainTab' in tabs
    for array in ('toolbarLabels', 'toolbarIcons', 'displayOrder'):
        values = re.search(rf'int\[\] {array} = \{{([^}}]+)\}};', tabs)[1].split(',')
        assert len(values) == len(indices)
        if array == 'displayOrder':
            assert {value.strip() for value in values} == set(indices)
