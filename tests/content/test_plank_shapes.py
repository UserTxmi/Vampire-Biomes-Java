import json
from pathlib import Path
import unittest

from test_plasmatic_logs import PLASMATIC_SHAPES


ROOT = Path(__file__).resolve().parents[2]
NS = 'bg_vampirebiome'
ASSETS = ROOT / 'src/main/resources/assets' / NS
ROCK_ASSETS = ROOT / 'src/gameplay/resources/assets' / NS
DATA = ROOT / 'src/main/resources/data' / NS
SHAPE_NAMES = {
    'dead_planks_slab': ('Dead Planks Slab', 'Losa de tablones muertos', 'Laje de Tábuas Mortas'),
    'dead_planks_stair': ('Dead Planks Stairs', 'Escaleras de tablones muertos', 'Escadas de Tábuas Mortas'),
    'profane_planks_slab': ('Profane Planks Slab', 'Losa de Tablones Profanos', 'Laje de Tábuas Profanas'),
    'profane_planks_stair': ('Profane Planks Stairs', 'Escaleras de tablones profanos', 'Escadas de Tábuas Profanas'),
}


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlankShapeContentTest(unittest.TestCase):
    def test_models_match_native_rock_states_and_reuse_base_plank_textures(self):
        for name in (*SHAPE_NAMES, *PLASMATIC_SHAPES):
            base, kind = name.rsplit('_', 1)
            with self.subTest(name=name):
                model = f'{NS}:block/{name}'
                texture = f'{NS}:block/{base}'
                self.assertEqual(load(ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': model},
                })
                rock = load(ROCK_ASSETS / f'blockstates/rocks_{kind}.json')['variants']
                self.assertEqual(load(ASSETS / f'blockstates/{name}.json'), {'variants': {
                    state: {**variant, 'model': variant['model'].replace(f'{NS}:block/rocks', texture, 1)}
                    for state, variant in rock.items()
                }})
                parents = ({'': 'slab', '_top': 'slab_top'} if kind == 'slab' else
                           {'': 'stairs', '_inner': 'inner_stairs', '_outer': 'outer_stairs'})
                for suffix, parent in parents.items():
                    self.assertEqual(load(ASSETS / f'models/block/{name}{suffix}.json'), {
                        'parent': f'minecraft:block/{parent}',
                        'textures': dict.fromkeys(('bottom', 'side', 'top'), texture),
                    })

    def test_recipes_preserve_shape_yield_and_specific_ingredient_unlock(self):
        for name in (*SHAPE_NAMES, *PLASMATIC_SHAPES):
            base, kind = name.rsplit('_', 1)
            ingredient, output = f'{NS}:{base}', f'{NS}:{name}'
            pattern, count = (['AAA'], 6) if kind == 'slab' else (['A  ', 'AA ', 'AAA'], 4)
            with self.subTest(name=name):
                self.assertEqual(load(DATA / f'recipe/{name}.json'), {
                    'type': 'minecraft:crafting_shaped', 'category': 'building',
                    'pattern': pattern, 'key': {'A': ingredient}, 'result': {'id': output, 'count': count},
                })
                self.assertEqual(load(DATA / f'advancement/recipes/building_blocks/{name}.json'), {
                    'parent': 'minecraft:recipes/root',
                    'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                                    'conditions': {'items': [{'items': ingredient}]}}},
                    'requirements': [['has_ingredient']],
                    'rewards': {'recipes': [output]},
                })

    def test_single_and_double_slab_loot(self):
        for name in ('dead_planks_slab', 'profane_planks_slab', 'plasmatic_planks_slab'):
            with self.subTest(name=name):
                item = f'{NS}:{name}'
                self.assertEqual(load(DATA / f'loot_table/blocks/{name}.json'), {
                    'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/{name}',
                    'pools': [{'rolls': 1, 'entries': [{
                        'type': 'minecraft:item', 'name': item,
                        'modifier': [
                            {'type': 'minecraft:set_count', 'count': 2,
                             'condition': {'type': 'minecraft:match_block', 'blocks': item,
                                           'state': {'type': 'double'}}},
                            {'type': 'minecraft:explosion_decay'},
                        ],
                    }]}],
                })
