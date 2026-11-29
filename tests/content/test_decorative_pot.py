import json
from pathlib import Path
import sys
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
ASSETS = 'assets/bg_vampirebiome'
DATA = 'data/bg_vampirebiome'
LABELS = {'en_us': 'Pot', 'es_es': 'Olla', 'es_mx': 'Olla', 'pt_br': 'Pote'}
sys.path.insert(0, str(ROOT / 'tools/content'))


class DecorativePot(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_generator_matches_source_and_checked_in_resources(self):
        from generate_decorative_pot import import_pot

        paths = {f'{ASSETS}/{folder}/pot.json' for folder in ('models/block', 'models/item', 'items', 'blockstates')}
        paths.update(f'assets/vampirebiomes_decorative_pot/lang/{locale}.json' for locale in LABELS)
        paths.update(f'{DATA}/{folder}/pot.json' for folder in (
            'recipe', 'advancement/recipes/decorations', 'loot_table/blocks',
        ))
        with ZipFile(ARCHIVE) as archive:
            generated = import_pot(archive)
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}
            for folder in ('block', 'item'):
                path = f'{ASSETS}/textures/{folder}/pot.png'
                paths.add(path)
                self.assertEqual(generated[path], archive.read(f'{rp}/textures/wypnt/vb/{folder}s/pot.png'))
            geometry, = json.loads(archive.read(f'{rp}/models/blocks/bg/pot.json'))['minecraft:geometry']
            bone, = geometry['bones']
            elements = json.loads(generated[f'{ASSETS}/models/block/pot.json'])['elements']
            for cube, element in zip(bone['cubes'], elements, strict=True):
                for face, uv in cube['uv'].items():
                    u, v = uv['uv']
                    du, dv = uv['uv_size']
                    self.assertEqual(element['faces'][face], {'texture': '#pot',
                                                               'uv': [u / 4, v / 4, (u + du) / 4, (v + dv) / 4]})
        self.assertEqual(set(generated), paths)
        for path, payload in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), payload, path)

    def test_models_and_names(self):
        def load(path):
            return json.loads((RESOURCES / path).read_text(encoding='utf-8'))

        model = load(f'{ASSETS}/models/block/pot.json')
        self.assertFalse(model['ambientocclusion'])
        self.assertEqual(model['textures'], {'pot': 'bg_vampirebiome:block/pot', 'particle': '#pot'})
        self.assertEqual([(e['from'], e['to']) for e in model['elements']], [
            ([2, 1, 2], [14, 9, 14]), ([4, 9, 4], [12, 10, 12]),
            ([3, 10, 3], [13, 12, 13]), ([3, 0, 3], [13, 2, 13]),
        ])
        self.assertEqual(load(f'{ASSETS}/blockstates/pot.json'), {'variants': {'': {'model': 'bg_vampirebiome:block/pot'}}})
        self.assertEqual(load(f'{ASSETS}/items/pot.json'), {'model': {'type': 'minecraft:model', 'model': 'bg_vampirebiome:item/pot'}})
        self.assertEqual(load(f'{ASSETS}/models/item/pot.json'), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': 'bg_vampirebiome:item/pot'},
        })
        for locale, name in LABELS.items():
            self.assertEqual(load(f'assets/vampirebiomes_decorative_pot/lang/{locale}.json'), {'block.vampirebiomes.pot': name})

    def test_recipe_unlock_and_default_loot(self):
        def load(path):
            return json.loads((RESOURCES / DATA / path).read_text(encoding='utf-8'))

        self.assertEqual(load('recipe/pot.json'), {
            'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['AAA', 'A A', 'AAA'],
            'key': {'A': 'minecraft:brick'}, 'result': {'id': 'bg_vampirebiome:pot', 'count': 1},
        })
        self.assertEqual(load('advancement/recipes/decorations/pot.json'), {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': 'minecraft:brick'}]}}},
            'requirements': [['has_ingredient']], 'rewards': {'recipes': ['bg_vampirebiome:pot']},
        })
        self.assertEqual(load('loot_table/blocks/pot.json'), {
            'type': 'minecraft:block', 'random_sequence': 'bg_vampirebiome:blocks/pot',
            'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                       'entries': [{'type': 'minecraft:item', 'name': 'bg_vampirebiome:pot'}]}],
        })


if __name__ == '__main__':
    unittest.main()
