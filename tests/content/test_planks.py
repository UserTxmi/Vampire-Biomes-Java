import hashlib
import json
from pathlib import Path
import unittest

from test_plasmatic_logs import PLASMATIC_PLANK


RESOURCES = Path(__file__).resolve().parents[2] / 'src/main/resources'
NS = 'bg_vampirebiome'
ASSETS = RESOURCES / 'assets' / NS
DATA = RESOURCES / 'data' / NS
TEXTURES = {
    'dead_planks': 'ec5ed477859f16ff241fe9d9e6f5a04f647b6f4dcc8179d168028f8232c5a2c7',
    'profane_planks': 'e6153c0310ddcf8b929b5213c9298de252b12c1e7c996b6c32e707d860bb5bc7',
    'chiseled_dead_planks': '829e1bf07e4045bf8595a5252e4d9d094952ec7b7d87d1d06ebf8c6182f90d18',
}
NAMES = {
    'dead_planks': ('Dead Planks', 'Tablones muertos', 'Tábuas Mortas'),
    'profane_planks': ('Profane Planks', 'Tablones profanos', 'Tábuas Profanas'),
    'chiseled_dead_planks': ('Chiseled Dead Planks', 'Tablones muertos cincelados', 'Tábuas Mortas Entalhadas'),
}


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlanksContentTest(unittest.TestCase):
    def test_textures_match_source_sha256(self):
        for name, digest in TEXTURES.items():
            with self.subTest(name=name):
                texture = ASSETS / f'textures/block/{name}.png'
                self.assertEqual(hashlib.sha256(texture.read_bytes()).hexdigest(), digest)

    def test_block_and_item_models_use_the_source_sprite(self):
        for name in (*TEXTURES, PLASMATIC_PLANK):
            with self.subTest(name=name):
                model = f'{NS}:block/{name}'
                self.assertEqual(load(ASSETS / f'blockstates/{name}.json'), {'variants': {'': {'model': model}}})
                self.assertEqual(load(ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': model},
                })
                self.assertEqual(load(ASSETS / f'models/block/{name}.json'), {
                    'parent': 'minecraft:block/cube_all', 'textures': {'all': model},
                })

    def test_names_in_all_four_source_locales(self):
        for locale, index in (('en_us', 0), ('es_es', 1), ('es_mx', 1), ('pt_br', 2)):
            names = load(RESOURCES / f'assets/vampirebiomes_logs/lang/{locale}.json')
            for name, translations in NAMES.items():
                with self.subTest(locale=locale, name=name):
                    self.assertEqual(names.get(f'block.vampirebiomes_logs.{name}'), translations[index])

    def test_wood_item_tags_contain_only_the_four_matching_variants(self):
        for family in ('dead', 'profane', 'plasmatic'):
            with self.subTest(family=family):
                tag = load(DATA / f'tags/item/{family}_wood.json')
                self.assertEqual(sorted(tag['values']), sorted([
                    f'{NS}:{family}_log', f'{NS}:stripped_{family}_log',
                    f'{NS}:{family}_wood', f'{NS}:stripped_{family}_wood',
                ]))

    def assert_ingredient_only_unlock(self, name, ingredient):
        self.assertEqual(load(DATA / f'advancement/recipes/building_blocks/{name}.json'), {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': ingredient}]}}},
            'requirements': [['has_ingredient']],
            'rewards': {'recipes': [f'{NS}:{name}']},
        })

    def test_tagged_plank_recipes_unlock_from_the_unstripped_wood_item(self):
        for family in ('dead', 'profane', 'plasmatic'):
            with self.subTest(family=family):
                name = f'{family}_planks'
                wood = f'{NS}:{family}_wood'
                self.assertEqual(load(DATA / f'recipe/{name}.json'), {
                    'type': 'minecraft:crafting_shaped', 'category': 'building', 'group': 'planks',
                    'pattern': ['#'], 'key': {'#': f'#{wood}'}, 'result': {'id': f'{NS}:{name}', 'count': 4},
                })
                self.assert_ingredient_only_unlock(name, wood)

    def test_chiseled_dead_planks_use_five_dead_planks_in_an_x(self):
        name = 'chiseled_dead_planks'
        ingredient = f'{NS}:dead_planks'
        self.assertEqual(load(DATA / f'recipe/{name}.json'), {
            'type': 'minecraft:crafting_shaped', 'category': 'building',
            'pattern': ['X X', ' X ', 'X X'], 'key': {'X': ingredient},
            'result': {'id': f'{NS}:{name}', 'count': 1},
        })
        self.assert_ingredient_only_unlock(name, ingredient)
