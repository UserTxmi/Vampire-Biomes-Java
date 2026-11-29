import json
from pathlib import Path
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
RESOURCES = ROOT / 'src/main/resources'
NS = 'bg_vampirebiome'
SAPLING = 'profane_sapling'
ID = f'{NS}:{SAPLING}'
ASSETS = RESOURCES / 'assets' / NS
DATA = RESOURCES / 'data' / NS


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


class ProfaneSaplingContentTest(unittest.TestCase):
    def test_cutout_cross_and_item_share_the_sapling_sprite(self):
        model = f'{NS}:block/{SAPLING}'
        self.assertEqual(load(ASSETS / f'blockstates/{SAPLING}.json'), {'variants': {'': {'model': model}}})
        self.assertEqual(load(ASSETS / f'models/block/{SAPLING}.json'), {
            'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': model},
        })
        self.assertEqual(load(ASSETS / f'items/{SAPLING}.json'), {
            'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{SAPLING}'},
        })
        self.assertEqual(load(ASSETS / f'models/item/{SAPLING}.json'), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': model},
        })

    def test_sapling_drops_itself_and_has_no_crafting_recipe(self):
        self.assertEqual(load(DATA / f'loot_table/blocks/{SAPLING}.json'), {
            'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/{SAPLING}',
            'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': ID}],
                       'conditions': [{'condition': 'minecraft:survives_explosion'}]}],
        })
        self.assertFalse((DATA / f'recipe/{SAPLING}.json').exists())
        self.assertEqual(list((DATA / 'advancement/recipes').rglob(f'{SAPLING}.json')), [])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_source_atlases_locales_and_implicit_loot(self):
        with ZipFile(ARCHIVE) as archive:
            members = archive.namelist()
            source, = (path for path in members if path.endswith(' BP/blocks/vb/profane/sapling.json'))
            block = json.loads(archive.read(source).decode('utf-8-sig'))['minecraft:block']
            self.assertEqual(block['components']['minecraft:geometry'], 'minecraft:geometry.cross')
            self.assertNotIn('minecraft:loot', block['components'])
            for kind in ('terrain', 'item'):
                with self.subTest(atlas=kind):
                    path, = (name for name in members if name.endswith(f' RP/textures/{kind}_texture.json'))
                    root = path.split('/', 1)[0]
                    atlas = json.loads(archive.read(path).decode('utf-8-sig'))['texture_data']
                    sprite = atlas[ID]['textures']
                    self.assertEqual((ASSETS / f'textures/block/{SAPLING}.png').read_bytes(),
                                     archive.read(f'{root}/{sprite}.png'))
            for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                with self.subTest(locale=locale):
                    source, = (path for path in members if path.endswith(f' RP/texts/{locale}.lang'))
                    labels = dict(line.split('=', 1) for line in archive.read(source).decode('utf-8-sig').splitlines()
                                  if line and not line.startswith('#') and '=' in line)
                    output = RESOURCES / f'assets/vampirebiomes_logs/lang/{locale.lower()}.json'
                    self.assertEqual(load(output)[f'block.vampirebiomes_logs.{SAPLING}'], labels[f'tile.{ID}.name'])
