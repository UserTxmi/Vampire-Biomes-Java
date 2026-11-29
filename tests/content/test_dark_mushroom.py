import json
from pathlib import Path
import sys
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((path / ARCHIVE_NAME for path in (ROOT, *ROOT.parents) if (path / ARCHIVE_NAME).is_file()),
               ROOT / ARCHIVE_NAME)
ASSETS = 'assets/bg_vampirebiome'
sys.path.insert(0, str(ROOT / 'tools/content'))


class DarkMushroom(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_visuals_and_names_regenerate_exactly(self):
        from generate_dark_mushroom import import_dark_mushroom

        model = 'bg_vampirebiome:block/dark_mushroom'
        item = 'bg_vampirebiome:item/dark_mushroom'
        potted = 'bg_vampirebiome:block/potted_dark_mushroom'
        expected = {
            f'{ASSETS}/blockstates/dark_mushroom.json': {'variants': {'': {'model': model}}},
            f'{ASSETS}/blockstates/potted_dark_mushroom.json': {'variants': {'': {'model': potted}}},
            f'{ASSETS}/models/block/dark_mushroom.json': {
                'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': model},
            },
            f'{ASSETS}/models/block/potted_dark_mushroom.json': {
                'parent': 'minecraft:block/flower_pot_cross', 'textures': {'plant': model},
            },
            f'{ASSETS}/models/item/dark_mushroom.json': {
                'parent': 'minecraft:item/generated', 'textures': {'layer0': model},
            },
            f'{ASSETS}/items/dark_mushroom.json': {'model': {'type': 'minecraft:model', 'model': item}},
        }
        for locale, labels in {
            'en_us': ('Dark Mushroom', 'Potted Dark Mushroom'),
            'es_es': ('Hongo Oscuro', 'Hongo oscuro en maceta'),
            'es_mx': ('Hongo Oscuro', 'Hongo oscuro en maceta'),
            'pt_br': ('Cogumelo Escuro', 'Cogumelo Escuro em Vaso'),
        }.items():
            expected[f'assets/vampirebiomes_mushroom/lang/{locale}.json'] = {
                'block.vampirebiomes_logs.dark_mushroom': labels[0],
                'block.vampirebiomes_pots.potted_dark_mushroom': labels[1],
            }
        texture = f'{ASSETS}/textures/block/dark_mushroom.png'
        with ZipFile(ARCHIVE) as archive:
            generated = import_dark_mushroom(archive)
            rp, = {member.split('/')[0] for member in archive.namelist() if member.split('/')[0].endswith(' RP')}
            self.assertEqual(generated[texture], archive.read(f'{rp}/textures/wypnt/vb/blocks/dark_mushroom.png'))
        self.assertEqual(set(generated), set(expected) | {texture})
        for path, data in expected.items():
            self.assertEqual(json.loads(generated[path]), data, path)
        for path, data in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), data, path)

    def test_native_default_loot(self):
        for name, drops in (
            ('dark_mushroom', ['bg_vampirebiome:dark_mushroom']),
            ('potted_dark_mushroom', ['minecraft:flower_pot', 'bg_vampirebiome:dark_mushroom']),
        ):
            with self.subTest(name=name):
                path = RESOURCES / f'data/bg_vampirebiome/loot_table/blocks/{name}.json'
                self.assertEqual(json.loads(path.read_text(encoding='utf-8')), {
                    'type': 'minecraft:block', 'random_sequence': f'bg_vampirebiome:blocks/{name}',
                    'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                               'entries': [{'type': 'minecraft:item', 'name': drop}]} for drop in drops],
                })


if __name__ == '__main__':
    unittest.main()
