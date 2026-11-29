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
ID = 'bg_vampirebiome:profane_chest'
sys.path.insert(0, str(ROOT / 'tools/content'))


class ProfaneChest(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_model_and_sprites_regenerate(self):
        from generate_profane_chest import import_chest

        paths = {f'{ASSETS}/{folder}/profane_chest.json' for folder in ('models/block', 'models/item', 'items', 'blockstates')}
        paths.update(f'assets/vampirebiomes_chest/lang/{locale}.json' for locale in ('en_us', 'es_es', 'es_mx', 'pt_br'))
        paths.update(f'{DATA}/{folder}/profane_chest.json' for folder in ('recipe', 'advancement/recipes/decorations', 'loot_table/blocks'))
        with ZipFile(ARCHIVE) as archive:
            generated = import_chest(archive)
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}
            for folder, source in (('block', 'entity/chest/profane'), ('item', 'items/profane_chest')):
                path = f'{ASSETS}/textures/{folder}/profane_chest.png'
                paths.add(path)
                self.assertEqual(generated[path], archive.read(f'{rp}/textures/wypnt/vb/{source}.png'))
            geometry, = json.loads(archive.read(f'{rp}/models/entity/bg/chest/profane.json'))['minecraft:geometry']
            cubes = [c for bone in geometry['bones'] for c in bone.get('cubes', [])]
            elements = json.loads(generated[f'{ASSETS}/models/block/profane_chest.json'])['elements']
            self.assertEqual(len(elements), 14)
            for cube, element in zip(cubes, elements, strict=True):
                offset = (8, 0, 8)
                inflation = cube.get('inflate', 0)
                self.assertEqual(element['from'], [round(p + d - inflation, 6) for p, d in zip(cube['origin'], offset)])
                self.assertEqual(element['to'], [round(p + d + size + inflation, 6)
                                                 for p, d, size in zip(cube['origin'], offset, cube['size'])])
                self.assertEqual(element['faces'], {face: {'texture': '#chest', 'uv': [u / 8, v / 8, (u + du) / 8, (v + dv) / 8]}
                    for face, data in cube['uv'].items() for (u, v), (du, dv) in [(data['uv'], data['uv_size'])]})
        self.assertEqual(set(generated), paths)
        for path, payload in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), payload, path)

    def test_facing_inventory_and_names(self):
        def load(path):
            return json.loads((RESOURCES / path).read_text(encoding='utf-8'))

        model = 'bg_vampirebiome:block/profane_chest'
        self.assertEqual(load(f'{ASSETS}/blockstates/profane_chest.json'), {'variants': {
            'facing=north': {'model': model}, 'facing=east': {'model': model, 'y': 90},
            'facing=south': {'model': model, 'y': 180}, 'facing=west': {'model': model, 'y': 270},
        }})
        icon = 'bg_vampirebiome:item/profane_chest'
        self.assertEqual(load(f'{ASSETS}/items/profane_chest.json'), {'model': {'type': 'minecraft:model', 'model': icon}})
        self.assertEqual(load(f'{ASSETS}/models/item/profane_chest.json'), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': icon},
        })
        for locale, label in {'en_us': 'Profane Chest', 'es_es': 'Cofre profano', 'es_mx': 'Cofre profano', 'pt_br': 'Baú Profano'}.items():
            self.assertEqual(load(f'assets/vampirebiomes_chest/lang/{locale}.json'), {'block.vampirebiomes.profane_chest': label})

    def test_recipe_unlock_and_own_block_drop(self):
        def load(path):
            return json.loads((RESOURCES / DATA / path).read_text(encoding='utf-8'))

        self.assertEqual(load('recipe/profane_chest.json'), {
            'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['AAA', 'ACA', 'AAA'],
            'key': {'A': 'bg_vampirebiome:profane_planks', 'C': 'minecraft:chest'}, 'result': {'id': ID, 'count': 1},
        })
        self.assertEqual(load('advancement/recipes/decorations/profane_chest.json'), {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': 'bg_vampirebiome:profane_planks'}]}}},
            'requirements': [['has_ingredient']], 'rewards': {'recipes': [ID]},
        })
        self.assertEqual(load('loot_table/blocks/profane_chest.json'), {
            'type': 'minecraft:block', 'random_sequence': 'bg_vampirebiome:blocks/profane_chest',
            'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                       'entries': [{'type': 'minecraft:item', 'name': ID}]}],
        })


if __name__ == '__main__':
    unittest.main()
