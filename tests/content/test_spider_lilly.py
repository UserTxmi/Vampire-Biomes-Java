"""Verify the Spider Lilly assets against the block and item atlases."""

import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
NAME = 'red_spider_lilly'
ID = 'bg_vampirebiome:' + NAME
ASSETS = Path('assets/bg_vampirebiome')
MODEL = 'bg_vampirebiome:block/' + NAME


class SpiderLillyAssets(unittest.TestCase):
    def test_native_resource_bindings(self):
        root = ROOT / 'src/gameplay/resources' / ASSETS
        for path, expected in {
            f'blockstates/{NAME}.json': {'variants': {'': {'model': MODEL}}},
            f'models/block/{NAME}.json': {'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                                            'textures': {'cross': MODEL}},
            f'models/item/{NAME}.json': {'parent': 'minecraft:item/generated', 'textures': {'layer0': MODEL}},
            f'items/{NAME}.json': {'model': {'type': 'minecraft:model', 'model': 'bg_vampirebiome:item/' + NAME}},
        }.items():
            with self.subTest(path=path):
                self.assertEqual(json.loads((root / path).read_bytes()), expected)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
    def test_regenerate_sprite_and_names(self):
        with TemporaryDirectory() as scratch, ZipFile(ARCHIVE) as archive:
            out = Path(scratch)
            cmd = [sys.executable, '-B', str(ROOT / 'tools/content/generate_spider_lilly.py'), str(ARCHIVE), scratch]
            result = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, 'Generated 9 Spider Lilly resources.\n', ''))
            produced = {p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}
            self.assertEqual(len(produced), 9)
            for path, data in produced.items():
                self.assertEqual(data, (ROOT / 'src/gameplay/resources' / path).read_bytes())
            rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}
            for kind in ('terrain', 'item'):
                texture = json.loads(archive.read(f'{rp}/textures/{kind}_texture.json'))['texture_data'][ID]['textures']
                self.assertEqual(produced[ASSETS / f'textures/block/{NAME}.png'], archive.read(f'{rp}/{texture}.png'))
            for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                entries = dict(line.split('=', 1) for line in lines if '=' in line)
                label = entries[f'tile.{ID}.name']
                self.assertEqual(entries[f'item.{ID}'], label)
                path = Path(f'assets/vampirebiomes_spider_lilly/lang/{locale.lower()}.json')
                self.assertEqual(json.loads(produced[path]), {f'block.bg_vampirebiome.{NAME}': label,
                                                             f'item.bg_vampirebiome.{NAME}': label})
            refused = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((refused.returncode, refused.stdout, refused.stderr),
                             (1, '', f'Spider Lilly import failed: output already exists: {ASSETS.as_posix()}/blockstates/{NAME}.json\n'))
            self.assertEqual({p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}, produced)
