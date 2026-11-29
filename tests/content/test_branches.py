import json
from pathlib import Path
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
RESOURCES = ROOT / 'src/main/resources'
NS = 'bg_vampirebiome'
ASSETS = RESOURCES / 'assets' / NS
DATA = RESOURCES / 'data' / NS
FAMILIES = ('dead', 'profane', 'plasmatic')
BRANCH_NAMES = tuple(f'{family}_branch' for family in FAMILIES)
BRANCH_RECIPES = {name for family in FAMILIES for name in
                  (f'{family}_planks_small', f'stick_from_{family}_branch')}


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


class BranchContentTest(unittest.TestCase):
    def test_multipart_uses_source_bounds_and_existing_sprites(self):
        parts = (
            ('', 'block_face', 'up|down', [4, 0, 4], [12, 16, 12], {'up', 'down'}),
            ('_x', 'block_face', 'east|west', [0, 8, 4], [16, 16, 12], {'east', 'west'}),
            ('_z', 'block_face', 'north|south', [4, 8, 0], [12, 16, 16], {'north', 'south'}),
            ('_vertical', 'vertical_connected', 'true', [4, 16, 4], [12, 24, 12], {'up', 'down'}),
            ('_east', 'east_connected', 'true', [0, 8, 4], [4, 16, 12], {'west'}),
            ('_west', 'west_connected', 'true', [12, 8, 4], [16, 16, 12], {'east'}),
            ('_north', 'north_connected', 'true', [4, 8, 12], [12, 16, 16], {'south'}),
            ('_south', 'south_connected', 'true', [4, 8, 0], [12, 16, 4], {'north'}),
        )
        for family, name in zip(FAMILIES, BRANCH_NAMES):
            with self.subTest(name=name):
                model = f'{NS}:block/{name}'
                self.assertEqual(load(ASSETS / f'blockstates/{name}.json'), {'multipart': [
                    {'when': {property_name: value}, 'apply': {'model': model + suffix}}
                    for suffix, property_name, value, *_ in parts
                ]})
                self.assertEqual(load(ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': model},
                })
                top = f'{family}_log_top' if family == 'plasmatic' else f'stripped_{family}_log_top'
                for suffix, _, _, lower, upper, ends in parts:
                    resource = load(ASSETS / f'models/block/{name}{suffix}.json')
                    self.assertFalse(resource['ambientocclusion'])
                    self.assertEqual(resource['textures'], {'side': f'{NS}:block/{family}_log_side',
                                                            'end': f'{NS}:block/{top}', 'particle': '#side'})
                    element, = resource['elements']
                    self.assertEqual((element['from'], element['to']), (lower, upper))
                    faces = element['faces']
                    self.assertEqual({face for face, spec in faces.items() if spec['texture'] == '#end'}, ends)
                    self.assertEqual(len(faces), 5 if len(ends) == 1 else 6)

    def test_branch_tags_recipes_and_item_specific_unlocks(self):
        for family, name in zip(FAMILIES, BRANCH_NAMES):
            branch = f'{NS}:{name}'
            tag = f'{family}_wood_small'
            with self.subTest(name=name):
                self.assertEqual(load(DATA / f'tags/item/{tag}.json'), {'replace': False, 'values': [branch]})
                for recipe, folder, payload in (
                    (f'{family}_planks_small', 'building_blocks', {
                        'type': 'minecraft:crafting_shaped', 'category': 'building', 'group': 'planks',
                        'pattern': ['#'], 'key': {'#': f'#{NS}:{tag}'},
                        'result': {'id': f'{NS}:{family}_planks', 'count': 2},
                    }),
                    (f'stick_from_{name}', 'misc', {
                        'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'group': 'black_dye',
                        'ingredients': [branch], 'result': {'id': 'minecraft:stick', 'count': 2},
                    }),
                ):
                    self.assertEqual(load(DATA / f'recipe/{recipe}.json'), payload)
                    self.assertEqual(load(DATA / f'advancement/recipes/{folder}/{recipe}.json'), {
                        'parent': 'minecraft:recipes/root',
                        'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                                        'conditions': {'items': [{'items': branch}]}}},
                        'requirements': [['has_ingredient']], 'rewards': {'recipes': [f'{NS}:{recipe}']},
                    })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_labels_match_the_archive_in_each_locale(self):
        with ZipFile(ARCHIVE) as archive:
            for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                source, = (path for path in archive.namelist() if path.endswith(f' RP/texts/{locale}.lang'))
                labels = dict(line.split('=', 1) for line in archive.read(source).decode('utf-8-sig').splitlines()
                              if line and not line.startswith('#') and '=' in line)
                names = load(RESOURCES / f'assets/vampirebiomes_logs/lang/{locale.lower()}.json')
                for name in BRANCH_NAMES:
                    with self.subTest(locale=locale, name=name):
                        self.assertEqual(names[f'block.vampirebiomes_logs.{name}'], labels[f'tile.{NS}:{name}.name'])
