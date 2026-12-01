"""Check native tall grass resource wiring without a Minecraft runtime."""

import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/gameplay/resources/assets'
NS = 'bg_vampirebiome'
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
LABELS = {
    'en_us': ('Dead Tall Grass', 'Profane Tall Grass'),
    'es_es': ('Hierba alta muerta', 'Hierba alta profana'),
    'es_mx': ('Hierba alta muerta', 'Hierba alta profana'),
    'pt_br': ('Grama Morta Alta', 'Grama Profana Alta'),
}
NAMES = ('dead_tall_grass', 'profane_tall_grass')


def read(path):
    return json.loads((ASSETS / path).read_bytes())


def label_key(name):
    return f'block.vampirebiomes_tall_grass.{name}'


class TallGrassBindings(unittest.TestCase):
    def test_both_blockstate_halves_use_existing_variant_models(self):
        for name in NAMES:
            with self.subTest(name=name):
                variants = {f'half={half}': {'model': f'{NS}:block/batch_tall_plant_{name}_{half}'}
                            for half in ('lower', 'upper')}
                self.assertEqual(read(f'{NS}/blockstates/{name}.json'), {'variants': variants})
                for half in ('lower', 'upper'):
                    variant = f'batch_tall_plant_{name}_{half}'
                    self.assertEqual(read(f'{NS}/models/block/{variant}.json'), {
                        'parent': f'{NS}:block/batch_tall_plant_{half}',
                        'textures': {'plant': f'{NS}:block/{variant}'},
                    })

    def test_inventory_uses_flat_upper_sprite_and_shared_labels(self):
        for name in NAMES:
            with self.subTest(name=name):
                self.assertEqual(read(f'{NS}/items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{name}'},
                })
                self.assertEqual(read(f'{NS}/models/item/{name}.json'), {
                    'parent': 'minecraft:item/generated',
                    'textures': {'layer0': f'{NS}:block/batch_tall_plant_{name}_upper'},
                })
        for locale, labels in LABELS.items():
            with self.subTest(locale=locale):
                self.assertEqual(read(f'vampirebiomes_tall_grass/lang/{locale}.json'),
                                 dict(zip(map(label_key, NAMES), labels, strict=True)))

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_inventory_sprite_and_labels_match_archive(self):
        with ZipFile(ARCHIVE) as archive:
            rp, = {path.split('/')[0] for path in archive.namelist() if ' RP/' in path}
            bp, = {path.split('/')[0] for path in archive.namelist() if ' BP/' in path}
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            for family, name in zip(('dead', 'profane'), NAMES, strict=True):
                with self.subTest(name=name):
                    item = json.loads(archive.read(f'{bp}/items/bg/{family}/tall_grass.json'))['minecraft:item']
                    self.assertEqual(item['components']['minecraft:block_placer']['block'], f'{NS}:{name}')
                    icon = item['components']['minecraft:icon']['textures']['default']
                    self.assertEqual(icon, f'{NS}:{name}_top')
                    source = archive.read(f"{rp}/{atlas[icon]['textures']}.png")
                    sprite = (ASSETS / NS / f'textures/block/batch_tall_plant_{name}_upper.png').read_bytes()
                    self.assertEqual(sprite, source)
                    for locale in LABELS:
                        language, region = locale.split('_')
                        lines = archive.read(f'{rp}/texts/{language}_{region.upper()}.lang').decode('utf-8-sig')
                        label = read(f'vampirebiomes_tall_grass/lang/{locale}.json')[label_key(name)]
                        self.assertIn(f'tile.{NS}:{name}.name={label}', lines.splitlines())
                        self.assertIn(f'item.{NS}:{name}={label}', lines.splitlines())
