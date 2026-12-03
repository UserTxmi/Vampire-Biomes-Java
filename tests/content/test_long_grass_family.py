"""Verify the Long Grass family against the archive and installed resources."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
class LongGrassAssets(unittest.TestCase):
    def test_staging_and_production(self):
        with TemporaryDirectory() as scratch, ZipFile(ARCHIVE) as archive:
            out = Path(scratch)
            args = [str(ARCHIVE), scratch]
            command = [sys.executable, '-B', str(ROOT / 'tools/content/generate_long_grass_family.py'), *args]
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (0, 'Generated 20 long grass resources.\n', ''))
            files = {p.relative_to(out).as_posix(): p.read_bytes() for p in out.rglob('*') if p.is_file()}
            self.assertEqual(len(files), 20)
            rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}
            for wood in ('dead', 'profane'):
                with self.subTest(wood=wood):
                    name = f'{wood}_long_grass'
                    identifier = f'bg_vampirebiome:{name}'
                    texture = f'bg_vampirebiome:block/{name}'
                    asset = 'assets/bg_vampirebiome'
                    for atlas in ('terrain', 'item'):
                        entries = json.loads(archive.read(f'{rp}/textures/{atlas}_texture.json'))['texture_data']
                        sprite = entries[identifier]['textures']
                        self.assertEqual(files[f'{asset}/textures/block/{name}.png'], archive.read(f'{rp}/{sprite}.png'))
                    expected = {
                        f'blockstates/{name}.json': {'variants': {'': {'model': texture}}},
                        f'items/{name}.json': {'model': {'type': 'minecraft:model', 'model': f'bg_vampirebiome:item/{name}'}},
                        f'models/block/{name}.json': {'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                                                     'textures': {'cross': texture}},
                        f'models/item/{name}.json': {'parent': 'minecraft:item/generated', 'textures': {'layer0': texture}},
                    }
                    for path, definition in expected.items():
                        self.assertEqual(json.loads(files[f'{asset}/{path}']), definition)
                    loot = json.loads(files[f'data/bg_vampirebiome/loot_table/blocks/{name}.json'])
                    self.assertEqual(loot['random_sequence'], f'bg_vampirebiome:blocks/{name}')
                    self.assertEqual(loot['pools'][1]['entries'], [{'name': identifier, 'type': 'minecraft:item'}])
                    namespace = 'vampirebiomes_long_grass' if wood == 'profane' else 'vampirebiomes_dead_long_grass'
                    for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                        prefix = f'tile.{identifier}.name='
                        label, = [line[len(prefix):] for line in lines if line.startswith(prefix)]
                        self.assertIn(f'item.{identifier}={label}', lines)
                        self.assertEqual(json.loads(files[f'assets/{namespace}/lang/{locale.lower()}.json']),
                                         {f'block.vampirebiomes_logs.{name}': label})
            for path, data in files.items():
                self.assertTrue((ROOT / 'src/gameplay/resources' / path).is_file(), path)
                self.assertEqual((ROOT / 'src/gameplay/resources' / path).read_bytes(), data, path)
            legacy = [*command[:2], str(ROOT / 'tools/content/generate_profane_short_grass.py'), '--long', *args]
            for importer in (command, legacy):
                refused = subprocess.run(importer, capture_output=True, text=True)
                self.assertEqual((refused.returncode, refused.stdout, refused.stderr),
                                 (1, '', f'Long grass import failed: output already exists: {min(files)}\n'))
                self.assertEqual({p.relative_to(out).as_posix(): p.read_bytes()
                                  for p in out.rglob('*') if p.is_file()}, files)
