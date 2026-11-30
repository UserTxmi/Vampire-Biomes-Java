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
NAME = 'ritual_scroll_flying_bat'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:item/{NAME}'
NAME_KEY = f'item.{NS}.{NAME}'
DESCRIPTION_KEY = f'{NS}.flying_bat.desc'
SPRITE = 'textures/wypnt/vb/items/ritual_scroll_flying_bat'
DIGEST = 'dd0a049003d46236fa0a5f92ef35a3926c7cb7ed707086b58a4f970267a05e57'
LABELS = {
    'en_US': ('Flying Bat Ritual Scroll', 'Requires vampire level 5 or higher.'),
    'es_ES': ('Pergamino ritual del murciélago volador', 'Requiere nivel de vampiro 5 o superior.'),
    'es_MX': ('Pergamino ritual del murciélago volador', 'Requiere nivel de vampiro 5 o superior.'),
    'pt_BR': ('Pergaminho de Ritual do Morcego Voador', 'Requer vampiro nível 5 ou superior.'),
}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class FlyingBatScrollVisuals(unittest.TestCase):
    def test_native_item_model(self):
        assets = ASSETS / NS
        self.assertEqual(read_json(assets / f'items/{NAME}.json'), {
            'model': {'type': 'minecraft:model', 'model': MODEL},
        })
        self.assertEqual(read_json(assets / f'models/item/{NAME}.json'), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': MODEL},
        })

    def test_exact_native_sprite(self):
        png = ASSETS / NS / f'textures/item/{NAME}.png'
        self.assertTrue(png.is_file(), 'missing Flying Bat scroll sprite')
        self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), DIGEST)

    def test_exact_native_name_and_separate_level_description(self):
        for locale, (name, description) in LABELS.items():
            with self.subTest(locale=locale):
                translations = {NAME_KEY: [], DESCRIPTION_KEY: []}
                for path in ASSETS.glob(f'*/lang/{locale.lower()}.json'):
                    data = read_json(path)
                    for key, matches in translations.items():
                        if key in data:
                            matches.append(data[key])
                self.assertEqual(translations[NAME_KEY], [name])
                # Java can apply gray styling to the description component instead of embedding §7.
                self.assertIn(translations[DESCRIPTION_KEY], ([description], ['§7' + description]))

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_archived_display_references_icon_and_locales(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/', 1)[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            item = json.loads(archive.read(f'{bp}/items/bg/scrolls/flying_bat.json'))['minecraft:item']
            self.assertEqual(item['description']['identifier'], ID)
            components = item['components']
            self.assertEqual(components['minecraft:display_name']['value'], f'%{NAME_KEY}\n%{DESCRIPTION_KEY}')
            icon = components['minecraft:icon']['textures']['default']
            self.assertEqual(icon, ID)
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            self.assertEqual(atlas[icon]['textures'], SPRITE)
            self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{SPRITE}.png')).hexdigest(), DIGEST)
            for locale, (name, description) in LABELS.items():
                with self.subTest(locale=locale):
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    for key, value in ((NAME_KEY, name), (DESCRIPTION_KEY, '§7' + description)):
                        prefix = key + '='
                        self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [value])
