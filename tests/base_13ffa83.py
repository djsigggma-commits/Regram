"""Exact paths superseding older import checksums, verified by test_base_13ffa83."""
import json
from pathlib import Path

manifest = json.loads((Path(__file__).resolve().parents[1] / 'docs/upstream/base-13ffa83.json').read_text())
updated_paths = {item['path'] for item in manifest['delta']} | set(manifest['local_integration_sha256'])
deleted_paths = {item['path'] for item in manifest['deletions']}
