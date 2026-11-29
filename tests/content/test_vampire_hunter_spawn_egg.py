import hashlib
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/gameplay/resources/assets'
NAMESPACE = 'bg_vampirebiome'
NAME = 'vampire_hunter_spawn_egg'
ITEM_MODEL = f'{NAMESPACE}:item/{NAME}'
JAVA_KEY = f'item.{NAMESPACE}.{NAME}'
BEDROCK_KEY = f'item.spawn_egg.entity.{NAMESPACE}:vampire_hunter.name'
TEXTURE = ASSETS / NAMESPACE / f'textures/item/{NAME}.png'
SHA256 = 'a7cc7dcbbc1a659b7825e99eaeced82953aed12074bc87df63533aa173a33d58'
LABELS = {
    'en_US': 'Vampire Hunter Spawn Egg',
    'es_ES': 'Huevo de generación de cazador de vampiros',
    'es_MX': 'Huevo de generación de cazador de vampiros',
    'pt_BR': 'Ovo Gerador de Caçador de Vampiros',
}
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)


class VampireHunterSpawnEgg(unittest.TestCase):
    def test_native_item_definition(self):
        path = ASSETS / NAMESPACE / f'items/{NAME}.json'
        self.assertEqual(json.loads(path.read_text(encoding='utf-8')),
                         {'model': {'type': 'minecraft:model', 'model': ITEM_MODEL}})

    def test_generated_item_model_uses_original_sprite(self):
        path = ASSETS / NAMESPACE / f'models/item/{NAME}.json'
        self.assertEqual(json.loads(path.read_text(encoding='utf-8')),
                         {'parent': 'minecraft:item/generated', 'textures': {'layer0': ITEM_MODEL}})

    def test_shipped_png_bytes(self):
        self.assertEqual(hashlib.sha256(TEXTURE.read_bytes()).hexdigest(), SHA256)

    def test_shipped_names(self):
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                path = ASSETS / f'vampirebiomes_hunter_spawn_egg/lang/{locale.lower()}.json'
                self.assertEqual(json.loads(path.read_text(encoding='utf-8')), {JAVA_KEY: label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_atlas_and_locales_match_pinned_oracle(self):
        with ZipFile(ARCHIVE) as archive:
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}
            entity = json.loads(archive.read(f'{rp}/entity/bg/vampire_hunter.json'))
            key = entity['minecraft:client_entity']['description']['spawn_egg']['texture']
            self.assertEqual(key, f'{NAMESPACE}:vampire_hunter.spawn_egg')
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            sprite = atlas[key]['textures']
            self.assertEqual(sprite, 'textures/wypnt/vb/items/spawn_eggs/vampire_hunter')
            self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{sprite}.png')).hexdigest(), SHA256)
            for locale, label in LABELS.items():
                with self.subTest(locale=locale):
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    self.assertEqual([line.partition('=')[2] for line in lines if line.startswith(BEDROCK_KEY + '=')],
                                     [label])


if __name__ == '__main__':
    unittest.main()
