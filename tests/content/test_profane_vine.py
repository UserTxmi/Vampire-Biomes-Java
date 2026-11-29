import json
from pathlib import Path
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
RESOURCES = ROOT / 'src/main/resources'
NS = 'bg_vampirebiome'
VINE = 'profane_vine'
ID = f'{NS}:{VINE}'
ASSETS = RESOURCES / 'assets' / NS
DATA = RESOURCES / 'data' / NS
VINE_NAMES = {VINE: ('Profane Vine', 'Vid profana', 'Videira Profana')}


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


class ProfaneVineContentTest(unittest.TestCase):
    def test_wall_model_has_four_orientations_and_shares_its_sprite_with_the_item(self):
        model = f'{NS}:block/{VINE}'
        self.assertEqual(load(ASSETS / f'blockstates/{VINE}.json'), {'variants': {
            'block_face=south': {'model': model},
            'block_face=west': {'model': model, 'y': 90},
            'block_face=north': {'model': model, 'y': 180},
            'block_face=east': {'model': model, 'y': 270},
        }})
        self.assertEqual(load(ASSETS / f'models/block/{VINE}.json'), {
            'ambientocclusion': False,
            'textures': {'vine': model, 'particle': '#vine'},
            'elements': [{'from': [0, 0, 1], 'to': [16, 16, 1], 'faces': {
                'north': {'texture': '#vine', 'uv': [0, 0, 16, 16]},
                'south': {'texture': '#vine', 'uv': [0, 0, 16, 16]},
            }}],
        })
        self.assertEqual(load(ASSETS / f'items/{VINE}.json'), {
            'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{VINE}'},
        })
        self.assertEqual(load(ASSETS / f'models/item/{VINE}.json'), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': model},
        })

    def test_only_shears_drop_one_vine_and_no_recipe_is_generated(self):
        self.assertEqual(load(DATA / f'loot_table/blocks/{VINE}.json'), {
            'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/{VINE}',
            'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': ID}],
                       'condition': {'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}}}],
        })
        self.assertEqual(list((DATA / 'advancement/recipes').rglob(f'{VINE}.json')), [])
        self.assertFalse((DATA / f'recipe/{VINE}.json').exists())

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_both_source_atlases_reference_the_unchanged_sprite(self):
        with ZipFile(ARCHIVE) as archive:
            for kind in ('terrain', 'item'):
                with self.subTest(atlas=kind):
                    path, = (name for name in archive.namelist() if name.endswith(f' RP/textures/{kind}_texture.json'))
                    root = path.split('/', 1)[0]
                    atlas = json.loads(archive.read(path).decode('utf-8-sig'))['texture_data']
                    sprite = atlas[ID]['textures']
                    self.assertEqual(sprite, 'textures/wypnt/vb/blocks/profane_vine')
                    self.assertEqual((ASSETS / f'textures/block/{VINE}.png').read_bytes(),
                                     archive.read(f'{root}/{sprite}.png'))
