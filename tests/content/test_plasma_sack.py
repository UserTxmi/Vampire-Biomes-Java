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
NAME = 'plasma_sack'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:item/{NAME}'
SPRITE = 'textures/wypnt/vb/items/plasma_sack'
DIGEST = '30510e36849b6bb654e3666208ddf6b9b29d8d13587889ea5a53a7a99e123183'
LABELS = {'en_US': 'Plasma Sack', 'es_ES': 'Saco de plasma', 'es_MX': 'Saco de plasma',
          'pt_BR': 'Saco de Plasma'}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlasmaSack(unittest.TestCase):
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
                lang = ASSETS / 'vampirebiomes_plasma_sack' / 'lang' / f'{locale.lower()}.json'
                self.assertEqual(read_json(lang), {f'item.{NS}.{NAME}': label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_eating_atlas_and_locales(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/')[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            item = json.loads(archive.read(f'{bp}/items/bg/{NAME}.json'))['minecraft:item']
            self.assertEqual(item['description'], {'identifier': ID, 'menu_category': {'category': 'items'}})
            self.assertEqual(item['components'], {
                'minecraft:max_stack_size': 1,
                'minecraft:icon': {'textures': {'default': ID}},
                'minecraft:food': {'can_always_eat': True, 'using_converts_to': 'minecraft:bundle'},
                'minecraft:use_modifiers': {'use_duration': 2, 'movement_modifier': 0.5},
                'minecraft:use_animation': 'eat',
                'minecraft:tags': {'tags': ['minecraft:is_food']},
                f'{NS}:plasma_food': {'nutrition': 8, 'using_converts_to': 'minecraft:bundle'},
            })
            script = archive.read(f'{bp}/scripts/vb/main.js').decode('utf-8-sig')
            self.assertIn('return 5 + level;', script.split('function getMaxPlasma(player) {', 1)[1].split('}', 1)[0])
            handler = script.split('function onConsume(player, p) {', 1)[1].split('\n}', 1)[0]
            self.assertIn('if (!DP_VAMPIRE_PLAYER.getDynamicProperty("isVampire", player, 0)) return;', handler)
            self.assertIn('Math.max(DP_VAMPIRE_PLAYER.getDynamicProperty("plasma", player, 0) ?? 0, 0)', handler)
            self.assertIn('Math.min(currentPlasma + nutrition, maxPlasma)', handler)
            # The scripted vampire grant and native remainder exist in the source, but this
            # static check cannot establish their combined Bedrock runtime result.
            self.assertIn('giveItem(new ItemStack17(itemType), player);', handler)
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            self.assertEqual(atlas[ID]['textures'], SPRITE)
            self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{SPRITE}.png')).hexdigest(), DIGEST)
            prefix = f'item.{ID}='
            for locale, label in LABELS.items():
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])
