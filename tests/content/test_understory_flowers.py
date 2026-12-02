"""Verify the scoped flower resources and their archive bindings."""

import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
NAMES = ('dead_flower', 'despair_flower', 'midnight_flower')
ASSETS = Path('assets/bg_vampirebiome')
RESOURCES = ROOT / 'src/gameplay/resources'


class UnderstoryFlowerAssets(unittest.TestCase):
    def test_native_bindings(self):
        for name in NAMES:
            with self.subTest(name=name):
                model = f'bg_vampirebiome:block/{name}'
                variants = {'': {'model': model}} if name != 'despair_flower' else {
                    'active=true': {'model': model}, 'active=false': {'model': model + '_inactive'},
                }
                expected = {
                    f'blockstates/{name}.json': {'variants': variants},
                    f'models/block/{name}.json': {'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                                                  'textures': {'cross': model}},
                    f'models/item/{name}.json': {'parent': 'minecraft:item/generated', 'textures': {'layer0': model}},
                    f'items/{name}.json': {'model': {'type': 'minecraft:model', 'model': f'bg_vampirebiome:item/{name}'}},
                }
                for path, data in expected.items():
                    self.assertEqual(json.loads((RESOURCES / ASSETS / path).read_bytes()), data)

        inactive = json.loads((RESOURCES / ASSETS / 'models/block/despair_flower_inactive.json').read_bytes())
        self.assertEqual(inactive, {'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                                    'textures': {'cross': 'bg_vampirebiome:block/despair_flower_inactive'}})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
    def test_regeneration_and_overwrite_rejection(self):
        with TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            out = Path(directory)
            cmd = [sys.executable, '-B', str(ROOT / 'tools/content/generate_understory_flowers.py'), str(ARCHIVE), directory]
            result = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, 'Generated 21 understory flower resources.\n', ''))
            files = {p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}
            self.assertEqual(len(files), 21)
            for path, data in files.items():
                self.assertEqual(data, (RESOURCES / path).read_bytes())
            rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}
            for name in NAMES:
                key = 'bg_vampirebiome:' + (name + '_active' if name == 'despair_flower' else name)
                for kind in ('terrain', 'item'):
                    atlas = json.loads(archive.read(f'{rp}/textures/{kind}_texture.json'))['texture_data']
                    self.assertEqual(files[ASSETS / f'textures/block/{name}.png'],
                                     archive.read(f"{rp}/{atlas[key]['textures']}.png"))
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            inactive = atlas['bg_vampirebiome:despair_flower_inactive']['textures']
            self.assertEqual(files[ASSETS / 'textures/block/despair_flower_inactive.png'], archive.read(f'{rp}/{inactive}.png'))
            self.assertNotEqual(files[ASSETS / 'textures/block/despair_flower_inactive.png'],
                                files[ASSETS / 'textures/block/despair_flower.png'])
            for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                source = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                entries = dict(line.split('=', 1) for line in source if '=' in line)
                expected = {f'{kind}.bg_vampirebiome.{name}': entries[key] for name in NAMES for kind, key in (
                    ('block', f'tile.bg_vampirebiome:{name}.name'), ('item', f'item.bg_vampirebiome:{name}'))}
                path = Path(f'assets/vampirebiomes_understory_flowers/lang/{locale.lower()}.json')
                self.assertEqual(json.loads(files[path]), expected)
            rejected = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((rejected.returncode, rejected.stdout, rejected.stderr),
                             (1, '', 'Understory flowers import failed: output already exists: '
                                     'assets/bg_vampirebiome/blockstates/dead_flower.json\n'))
            self.assertEqual({p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}, files)
