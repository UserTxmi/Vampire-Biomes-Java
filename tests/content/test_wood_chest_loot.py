"""Check that production chest recovery tables match regeneration."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
TABLES = Path('data/bg_vampirebiome/loot_table/blocks')


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
class WoodChestRecovery(unittest.TestCase):
    def test_stage_only_missing_chest_self_drops(self):
        with TemporaryDirectory() as scratch:
            output = Path(scratch)
            cmd = [sys.executable, '-B', str(ROOT / 'tools/content/generate_wood_chest_loot.py'), str(ARCHIVE), scratch]
            result = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (0, 'Staged 2 wood chest recovery tables.\n', ''))
            files = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(set(files), {TABLES / f'{wood}_chest.json' for wood in ('dead', 'plasmatic')})
            production = ROOT / 'src/gameplay/resources'
            profane = production / TABLES / 'profane_chest.json'
            original = profane.read_bytes()
            for wood in ('dead', 'plasmatic'):
                name = wood + '_chest'
                path = TABLES / f'{name}.json'
                self.assertTrue((production / path).is_file(), path)
                self.assertEqual((production / path).read_bytes(), files[path], path)
                table = json.loads(files[path])
                self.assertEqual(table, {'type': 'minecraft:block',
                                         'random_sequence': f'bg_vampirebiome:blocks/{name}',
                                         'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                                                    'entries': [{'type': 'minecraft:item', 'name': f'bg_vampirebiome:{name}'}]}]})
                self.assertEqual(table, json.loads(original.replace(b'profane_chest', name.encode())))
            refused = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((refused.returncode, refused.stdout, refused.stderr),
                             (1, '', f'Wood chest recovery failed: output already exists: {(TABLES / "dead_chest.json").as_posix()}\n'))
            self.assertEqual({p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}, files)
            self.assertEqual(profane.read_bytes(), original)
