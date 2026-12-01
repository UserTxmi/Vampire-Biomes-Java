"""Verify the three Java door inventory visuals against the original pack."""

import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
IMPORTER = ROOT / 'tools/content/generate_door_inventory.py'
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
LANG = Path('assets/vampirebiomes_door_inventory/lang')
DIGESTS = {
    'dead_door': '6a0e50003690b706fa136891fc6656420e4188669e40c0a95c17e78c490b2966',
    'profane_door': 'ba2c77ebbefbe90957bdc53bc52a271a802aa1b411d99d80a7257845f4a2e719',
    'plasmatic_door': 'd38aede0b4b5063d28624cf7973763b052188a171ecd0319a9ddfb7dbbbe4776',
}
LABELS = {
    'en_US': ('Dead Door', 'Profane Door', 'Plasmatic Door'),
    'es_ES': ('Puerta muerta', 'Puerta Profana', 'Puerta plasmatica'),
    'es_MX': ('Puerta muerta', 'Puerta Profana', 'Puerta plasmatica'),
    'pt_BR': ('Porta Morta', 'Porta Profana', 'Porta Plasmática'),
}


def read_json(path):
    return json.loads(path.read_bytes())


def snapshot(output):
    return {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}


def run_importer(output):
    return subprocess.run([sys.executable, '-B', str(IMPORTER), str(ARCHIVE), str(output)],
                          cwd=ROOT, capture_output=True, text=True, check=False)


class DoorInventory(unittest.TestCase):
    def test_flat_item_definitions_and_exact_icons(self):
        for name, digest in DIGESTS.items():
            with self.subTest(name=name):
                model = f'bg_vampirebiome:item/{name}'
                self.assertEqual(read_json(RESOURCES / ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': model},
                })
                self.assertEqual(read_json(RESOURCES / ASSETS / f'models/item/{name}.json'), {
                    'parent': 'minecraft:item/generated', 'textures': {'layer0': model},
                })
                png = (RESOURCES / ASSETS / f'textures/item/{name}.png').read_bytes()
                self.assertEqual(hashlib.sha256(png).hexdigest(), digest)

    def test_exact_source_item_and_block_labels(self):
        for locale, labels in LABELS.items():
            with self.subTest(locale=locale):
                self.assertEqual(read_json(RESOURCES / LANG / f'{locale.lower()}.json'), {
                    f'{prefix}.bg_vampirebiome.{name}': label
                    for name, label in zip(DIGESTS, labels, strict=True) for prefix in ('item', 'block')
                })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_actual_block_placer_icons_and_both_label_sources(self):
        with ZipFile(ARCHIVE) as archive:
            bp, = {p.split('/')[0] for p in archive.namelist() if p.split('/')[0].endswith(' BP')}
            rp, = {p.split('/')[0] for p in archive.namelist() if p.split('/')[0].endswith(' RP')}
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            labels = {locale: dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                                   .decode('utf-8-sig').splitlines() if '=' in line) for locale in LABELS}
            for name in DIGESTS:
                with self.subTest(name=name):
                    family = name.removesuffix('_door')
                    identifier = f'bg_vampirebiome:{name}'
                    item = json.loads(archive.read(f'{bp}/items/bg/{family}/door.json'))['minecraft:item']
                    block = json.loads(archive.read(f'{bp}/blocks/vb/{family}/door.json'))['minecraft:block']
                    self.assertEqual(item['description']['identifier'], identifier)
                    self.assertEqual(block['description']['identifier'], identifier)
                    self.assertEqual(item['components']['minecraft:block_placer'], {
                        'block': identifier, 'replace_block_item': True,
                    })
                    icon = item['components']['minecraft:icon']['textures']['default']
                    sprite = atlas[icon]['textures']
                    self.assertEqual(sprite, f'textures/wypnt/vb/items/{name}')
                    self.assertEqual((RESOURCES / ASSETS / f'textures/item/{name}.png').read_bytes(),
                                     archive.read(f'{rp}/{sprite}.png'))
                    for locale, source in labels.items():
                        native = read_json(RESOURCES / LANG / f'{locale.lower()}.json')
                        self.assertEqual(native[f'item.bg_vampirebiome.{name}'], source[f'item.{identifier}'])
                        self.assertEqual(native[f'block.bg_vampirebiome.{name}'], source[f'tile.{identifier}.name'])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_cli_regenerates_only_inventory_and_keeps_block_art_untouched(self):
        expected = {ASSETS / directory / f'{name}.{ext}' for name in DIGESTS for directory, ext in (
            ('items', 'json'), ('models/item', 'json'), ('textures/item', 'png'),
        )} | {LANG / f'{locale.lower()}.json' for locale in LABELS}
        block_art = [p.relative_to(RESOURCES) for directory, pattern in (
            ('models/block', '*_door_*.json'), ('textures/block', '*_door_*.png'),
        ) for p in (RESOURCES / ASSETS / directory).glob(pattern)]
        self.assertTrue(block_art)
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            for relative in block_art:
                target = output / relative
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes((RESOURCES / relative).read_bytes())
            timestamps = {p: (output / p).stat().st_mtime_ns for p in block_art}
            for _ in range(2):
                result = run_importer(output)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Imported 13 door inventory resources.\n', ''))
                self.assertEqual(snapshot(output), {p: (RESOURCES / p).read_bytes() for p in expected.union(block_art)})
                self.assertEqual({p: (output / p).stat().st_mtime_ns for p in block_art}, timestamps)


if __name__ == '__main__':
    unittest.main()
