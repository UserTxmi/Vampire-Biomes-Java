import json
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/gameplay/resources/assets/bg_vampirebiome'
NAMESPACE = 'bg_vampirebiome'


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


class RockStairModelTest(unittest.TestCase):
    def test_block_and_item_models_use_plain_rocks(self):
        item = load(ASSETS / 'items/rocks_stair.json')['model']
        self.assertEqual(item['type'], 'minecraft:model')
        self.assertEqual(item['model'], f'{NAMESPACE}:block/rocks_stair')
        state = load(ASSETS / 'blockstates/rocks_stair.json')
        refs = {variant['model'] for variant in state['variants'].values()}
        self.assertIn(item['model'], refs)
        parents = set()
        for ref in refs:
            with self.subTest(model=ref):
                namespace, path = ref.split(':')
                self.assertEqual(namespace, NAMESPACE)
                model = load(ASSETS / f'models/{path}.json')
                parents.add(model['parent'])
                self.assertEqual(model['textures'], dict.fromkeys(
                    ('bottom', 'side', 'top'), f'{NAMESPACE}:block/rocks'))
        self.assertEqual(parents, {'minecraft:block/stairs', 'minecraft:block/inner_stairs',
                                  'minecraft:block/outer_stairs'})
