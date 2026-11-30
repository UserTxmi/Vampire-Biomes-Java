import hashlib
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
ASSETS = ROOT / 'src/gameplay/resources/assets'
NS = 'bg_vampirebiome'
NAME = 'plasma_bottle'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:item/{NAME}'
SPRITE = 'textures/wypnt/vb/items/plasma_bottle'
DIGEST = '5aa5514621fa3a6dd3409678965e06a194b80ce8e2f1b78b46a317cfcbcffbd3'
LABELS = {'en_US': 'Plasma Bottle', 'es_ES': 'Botella de plasma', 'es_MX': 'Botella de plasma',
          'pt_BR': 'Frasco de Plasma'}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlasmaBottle(unittest.TestCase):
    def test_native_item_model_and_exact_sprite(self):
        assets = ASSETS / NS
        self.assertEqual(read_json(assets / f'items/{NAME}.json'), {
            'model': {'type': 'minecraft:model', 'model': MODEL},
        })
        self.assertEqual(read_json(assets / f'models/item/{NAME}.json'), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': MODEL},
        })
        png = assets / f'textures/item/{NAME}.png'
        self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), DIGEST)

    def test_exact_native_names(self):
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                lang = ASSETS / f'vampirebiomes_plasma_bottle/lang/{locale.lower()}.json'
                self.assertEqual(read_json(lang), {f'item.{NS}.{NAME}': label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_drink_atlas_and_locales(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/')[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            item = json.loads(archive.read(f'{bp}/items/bg/{NAME}.json'))['minecraft:item']
            self.assertEqual(item['description'], {'identifier': ID, 'menu_category': {'category': 'equipment'}})
            components = item['components']
            self.assertEqual(components['minecraft:max_stack_size'], 1)
            self.assertEqual(components['minecraft:use_animation'], 'drink')
            self.assertEqual(components['minecraft:use_modifiers'], {'use_duration': 2, 'movement_modifier': 0.5})
            self.assertEqual(components['minecraft:food'], {'can_always_eat': True,
                                                            'using_converts_to': 'minecraft:glass_bottle'})
            # The registered plasma_food onConsume uses the vampire dynamic property and caps plasma;
            # it also gives a scripted bottle for vampires. Neither that path (or its interaction
            # with the native remainder), ritual-fountain filling, nor crafting is tested here.
            self.assertEqual(components[f'{NS}:plasma_food'], {'nutrition': 4,
                                                               'using_converts_to': 'minecraft:glass_bottle'})
            icon = components['minecraft:icon']['textures']['default']
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            self.assertEqual(icon, ID)
            self.assertEqual(atlas[icon]['textures'], SPRITE)
            self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{SPRITE}.png')).hexdigest(), DIGEST)
            prefix = f'item.{ID}='
            for locale, label in LABELS.items():
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])


if __name__ == '__main__':
    unittest.main()
