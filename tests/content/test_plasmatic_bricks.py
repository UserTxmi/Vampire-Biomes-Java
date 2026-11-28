import hashlib
import json
from pathlib import Path
import unittest


ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/bg_vampirebiome'
MODEL = 'bg_vampirebiome:block/plasmatic_bricks'


def load(path):
    return json.loads((ASSETS / path).read_text(encoding='utf-8'))


class PlasmaticBricksAssetsTest(unittest.TestCase):
    def test_block_and_item_models_reference_the_source_sprite(self):
        self.assertEqual(load('blockstates/plasmatic_bricks.json'), {'variants': {'': {'model': MODEL}}})
        self.assertEqual(load('items/plasmatic_bricks.json'), {'model': {'type': 'minecraft:model', 'model': MODEL}})
        self.assertEqual(load('models/block/plasmatic_bricks.json'), {
            'parent': 'minecraft:block/cube_all', 'textures': {'all': MODEL},
        })

    def test_plasmatic_bricks_sprite_matches_source_bytes(self):
        texture = ASSETS / 'textures/block/plasmatic_bricks.png'
        self.assertEqual(hashlib.sha256(texture.read_bytes()).hexdigest(),
                         'c0eb04a9c42ccec598d5b6c2ac9607c06eb3bd320bfde51c4864612ca1f3254d')
