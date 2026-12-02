"""Verify the native Spider Lilly dye recipe and its archive contract."""

import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / 'src/gameplay/resources/data/bg_vampirebiome'
NAME = 'red_dye_from_spider_lilly'
ID = 'bg_vampirebiome:' + NAME
FLOWER = 'bg_vampirebiome:red_spider_lilly'
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'


class SpiderLillyDyeResources(unittest.TestCase):
    def test_java_recipe_and_exact_unlock(self):
        recipe = json.loads((DATA / f'recipe/{NAME}.json').read_bytes())
        self.assertEqual(recipe, {'type': 'minecraft:crafting_shapeless', 'category': 'misc',
                                  'group': 'red_dye', 'ingredients': [FLOWER],
                                  'result': {'id': 'minecraft:red_dye', 'count': 1}})
        advancement = json.loads((DATA / f'advancement/recipes/misc/{NAME}.json').read_bytes())
        self.assertEqual(advancement, {
            'parent': 'minecraft:recipes/root',
            'criteria': {
                'has_spider_lilly': {'trigger': 'minecraft:inventory_changed',
                                     'conditions': {'items': [{'items': FLOWER}]}},
                'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': ID}},
            },
            'requirements': [['has_spider_lilly', 'has_the_recipe']], 'rewards': {'recipes': [ID]},
        })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
    def test_source_shape_group_and_legacy_result(self):
        with ZipFile(ARCHIVE) as archive:
            member, = [p for p in archive.namelist() if p.endswith('/recipes/vp/blocks/' + NAME + '.json')]
            source = json.loads(archive.read(member))['minecraft:recipe_shapeless']
        self.assertEqual(source, {'description': {'identifier': ID}, 'tags': ['crafting_table'], 'group': 'red_dye',
                                  'ingredients': [{'item': FLOWER}], 'unlock': [{'item': FLOWER}],
                                  'result': {'item': 'minecraft:dye', 'data': 1}})
