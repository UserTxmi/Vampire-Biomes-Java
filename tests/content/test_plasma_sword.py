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
NAME = 'plasma_sword'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:item/{NAME}'
SPRITE = 'textures/wypnt/vb/items/plasma_sword'
DIGEST = 'db0abdd927e98119f7b352f590f3fa47df06ca38932969fe7d633876cfe9fb89'
LABELS = {'en_US': 'Plasma Sword', 'es_ES': 'Espada de plasma', 'es_MX': 'Espada de plasma',
          'pt_BR': 'Espada de Plasma'}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlasmaSword(unittest.TestCase):
    def test_native_item_model_and_exact_sprite(self):
        assets = ASSETS / NS
        self.assertEqual(read_json(assets / f'items/{NAME}.json'), {
            'model': {'type': 'minecraft:model', 'model': MODEL},
        })
        self.assertEqual(read_json(assets / f'models/item/{NAME}.json'), {
            'parent': 'minecraft:item/handheld', 'textures': {'layer0': MODEL},
        })
        png = assets / f'textures/item/{NAME}.png'
        self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), DIGEST)

    def test_exact_native_names(self):
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                lang = ASSETS / f'vampirebiomes_plasma_sword/lang/{locale.lower()}.json'
                self.assertEqual(read_json(lang), {f'item.{NS}.{NAME}': label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_base_values_atlas_and_locales(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/')[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            item = json.loads(archive.read(f'{bp}/items/bg/equippables/plasma_sword.json'))['minecraft:item']
            self.assertEqual(item['description'], {'identifier': ID, 'menu_category': {
                'category': 'equipment', 'group': 'minecraft:itemGroup.name.sword',
            }})
            components = item['components']
            self.assertEqual(components['minecraft:max_stack_size'], 1)
            self.assertEqual(components['minecraft:durability']['max_durability'], 500)
            self.assertEqual(components['minecraft:enchantable'], {'value': 15, 'slot': 'sword'})
            self.assertIn('minecraft:is_sword', components['minecraft:tags']['tags'])
            self.assertIs(components['minecraft:hand_equipped'], True)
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
