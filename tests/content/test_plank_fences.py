import json
from pathlib import Path
import unittest


RESOURCES = Path(__file__).resolve().parents[2] / 'src/main/resources'
NS = 'bg_vampirebiome'
ASSETS = RESOURCES / 'assets' / NS
DATA = RESOURCES / 'data' / NS
FENCE_NAMES = {
    'dead_planks_fence': ('Dead Planks Fence', 'Valla de tablones muertos', 'Cerca de Tábuas Mortas'),
    'dead_planks_fence_gate': ('Dead Planks Fence Gate', 'Puerta de valla de tablones muertos',
                               'Portão de Cerca de Tábuas Mortas'),
    'profane_planks_fence': ('Profane Planks Fence', 'Valla de tablones profanos', 'Cerca de Tábuas Profanas'),
    'profane_planks_fence_gate': ('Profane Planks Fence Gate', 'Puerta de valla de tablones profanos',
                                  'Portão de Cerca de Tábuas Profanas'),
}


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlankFenceContentTest(unittest.TestCase):
    def test_wooden_fence_and_gate_connection_tags(self):
        tags = RESOURCES / 'data/minecraft/tags/block'
        for tag, suffix in (('wooden_fences', 'fence'), ('fence_gates', 'fence_gate')):
            with self.subTest(tag=tag):
                self.assertEqual(load(tags / f'{tag}.json'), {
                    'replace': False,
                    'values': [f'{NS}:{family}_planks_{suffix}' for family in ('dead', 'profane', 'plasmatic')],
                })

    def test_fence_post_sides_and_inventory_reuse_base_planks(self):
        for family in ('dead', 'profane', 'plasmatic'):
            name = f'{family}_planks_fence'
            model = f'{NS}:block/{name}'
            with self.subTest(family=family):
                self.assertEqual(load(ASSETS / f'blockstates/{name}.json'), {'multipart': [
                    {'apply': {'model': f'{model}_post'}},
                    {'when': {'north': 'true'}, 'apply': {'model': f'{model}_side', 'uvlock': True}},
                    {'when': {'east': 'true'}, 'apply': {'model': f'{model}_side', 'uvlock': True, 'y': 90}},
                    {'when': {'south': 'true'}, 'apply': {'model': f'{model}_side', 'uvlock': True, 'y': 180}},
                    {'when': {'west': 'true'}, 'apply': {'model': f'{model}_side', 'uvlock': True, 'y': 270}},
                ]})
                self.assertEqual(load(ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': f'{model}_inventory'},
                })
                for part in ('post', 'side', 'inventory'):
                    self.assertEqual(load(ASSETS / f'models/block/{name}_{part}.json'), {
                        'parent': f'minecraft:block/fence_{part}',
                        'textures': {'texture': f'{NS}:block/{family}_planks'},
                    })

    def test_gate_models_cover_all_facings_wall_and_open_states(self):
        states = {
            'in_wall=false,open=false': '', 'in_wall=false,open=true': '_open',
            'in_wall=true,open=false': '_wall', 'in_wall=true,open=true': '_wall_open',
        }
        rotations = {'south': {}, 'west': {'y': 90}, 'north': {'y': 180}, 'east': {'y': 270}}
        for family in ('dead', 'profane', 'plasmatic'):
            name = f'{family}_planks_fence_gate'
            model = f'{NS}:block/{name}'
            with self.subTest(family=family):
                self.assertEqual(load(ASSETS / f'blockstates/{name}.json'), {'variants': {
                    f'facing={facing},{state}': {'model': model + suffix, 'uvlock': True, **rotation}
                    for facing, rotation in rotations.items() for state, suffix in states.items()
                }})
                self.assertEqual(load(ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': model},
                })
                for suffix in states.values():
                    self.assertEqual(load(ASSETS / f'models/block/{name}{suffix}.json'), {
                        'parent': f'minecraft:block/template_fence_gate{suffix}',
                        'textures': {'texture': f'{NS}:block/{family}_planks'},
                    })

    def test_recipes_preserve_pattern_yield_and_plank_unlock(self):
        for family in ('dead', 'profane', 'plasmatic'):
            plank = f'{NS}:{family}_planks'
            for kind, row, count in (('fence', 'ABA', 3), ('fence_gate', 'BAB', 1)):
                name = f'{family}_planks_{kind}'
                item = f'{NS}:{name}'
                with self.subTest(name=name):
                    self.assertEqual(load(DATA / f'recipe/{name}.json'), {
                        'type': 'minecraft:crafting_shaped', 'category': 'building',
                        'pattern': [row, row], 'key': {'A': plank, 'B': 'minecraft:stick'},
                        'result': {'id': item, 'count': count},
                    })
                    self.assertEqual(load(DATA / f'advancement/recipes/building_blocks/{name}.json'), {
                        'parent': 'minecraft:recipes/root',
                        'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                                        'conditions': {'items': [{'items': plank}]}}},
                        'requirements': [['has_ingredient']], 'rewards': {'recipes': [item]},
                    })
