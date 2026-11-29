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
sys.path.insert(0, str(ROOT / 'tools/content'))


class Torchiere(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_generator_matches_source_and_checked_in_resources(self):
        from generate_torchiere import import_torchiere

        textures = {f'{ASSETS}/textures/{folder}/{name}.png': f'{source}/{name}.png' for folder, source, name in (
            ('block', 'blocks', 'torchiere'), ('block', 'blocks', 'torchiere_flame'), ('item', 'items', 'torchiere'),
        )}
        expected_paths = set(textures) | {
            f'{ASSETS}/{folder}/torchiere.json' for folder in ('blockstates', 'models/block', 'models/item', 'items')
        } | {f'assets/vampirebiomes_torchiere/lang/{l}.json' for l in ('en_us', 'es_es', 'es_mx', 'pt_br')} | {
            f'{ASSETS}/textures/block/torchiere_flame.png.mcmeta', f'{DATA}/recipe/torchiere.json',
            f'{DATA}/advancement/recipes/decorations/torchiere.json', f'{DATA}/loot_table/blocks/torchiere.json',
        }
        with ZipFile(ARCHIVE) as archive:
            generated = import_torchiere(archive)
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}
            for target, source in textures.items():
                self.assertEqual(generated[target], archive.read(f'{rp}/textures/wypnt/vb/{source}'), target)
        self.assertEqual(set(generated), expected_paths)
        for path, data in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), data, path)

    def test_geometry_animation_and_inventory(self):
        def load(path):
            return json.loads((RESOURCES / f'{ASSETS}/{path}').read_text(encoding='utf-8'))

        model = load('models/block/torchiere.json')
        elements = model['elements']
        self.assertFalse(model['ambientocclusion'])
        self.assertEqual(model['textures'], {
            'body': 'bg_vampirebiome:block/torchiere', 'flame': 'bg_vampirebiome:block/torchiere_flame', 'particle': '#body',
        })
        self.assertEqual([(e['from'], e['to']) for e in elements], [
            ([6, 0, 6], [10, 13, 10]), ([5, 10, 5], [11, 17, 11]),
            ([0, 14, 8], [16, 30, 8]), ([0, 14, 8], [16, 30, 8]),
        ])
        for element, sides, top, bottom in zip(elements[:2], ([12, 3, 16, 16], [6, 3, 12, 10]),
                                               ([0, 12, 4, 16], [6, 10, 12, 16]),
                                               ([0, 16, 4, 12], [0, 12, 6, 6])):
            self.assertEqual(element['faces'], {face: {'uv': uv, 'texture': '#body'} for face, uv in {
                **dict.fromkeys(('north', 'east', 'south', 'west'), sides), 'up': top, 'down': bottom,
            }.items()})
        for element, angle in zip(elements[2:], (45, -45)):
            self.assertEqual(element['rotation'], {'axis': 'y', 'angle': angle, 'origin': [8, 22, 8]})
            self.assertFalse(element['shade'])
            self.assertEqual(element['light_emission'], 15)
            self.assertEqual(element['faces'], dict.fromkeys(('north', 'south'), {
                'uv': [0, 0, 16, 16], 'texture': '#flame',
            }))
        self.assertEqual(load('textures/block/torchiere_flame.png.mcmeta'), {'animation': {'frametime': 2}})
        self.assertEqual(load('models/item/torchiere.json'), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': 'bg_vampirebiome:item/torchiere'},
        })
        self.assertEqual(load('items/torchiere.json'), {
            'model': {'type': 'minecraft:model', 'model': 'bg_vampirebiome:item/torchiere'},
        })
        for locale in ('en_us', 'es_es', 'es_mx', 'pt_br'):
            path = RESOURCES / f'assets/vampirebiomes_torchiere/lang/{locale}.json'
            self.assertEqual(json.loads(path.read_text(encoding='utf-8')), {'block.vampirebiomes.torchiere': 'Torchiere'})

    def test_recipe_unlock_and_loot(self):
        def load(path):
            return json.loads((RESOURCES / DATA / path).read_text(encoding='utf-8'))

        self.assertEqual(load('recipe/torchiere.json'), {
            'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['BB', 'AA', 'AA'],
            'key': {'A': 'minecraft:stick', 'B': '#minecraft:coals'},
            'result': {'id': 'bg_vampirebiome:torchiere', 'count': 4},
        })
        self.assertEqual(load('advancement/recipes/decorations/torchiere.json'), {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': 'minecraft:coal'}]}}},
            'requirements': [['has_ingredient']], 'rewards': {'recipes': ['bg_vampirebiome:torchiere']},
        })
        self.assertEqual(load('loot_table/blocks/torchiere.json'), {
            'type': 'minecraft:block', 'random_sequence': 'bg_vampirebiome:blocks/torchiere',
            'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                       'entries': [{'type': 'minecraft:item', 'name': 'bg_vampirebiome:torchiere'}]}],
        })


if __name__ == '__main__':
    unittest.main()
