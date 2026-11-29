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
NAMES = ('profane_bush', 'messy_profane_bush')
NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
DATA = f'data/{NS}'
sys.path.insert(0, str(ROOT / 'tools/content'))


class ProfaneBushes(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_assets_and_tag_regenerate_exactly(self):
        from generate_profane_bushes import import_bushes

        expected = {}
        sprites = {}
        with ZipFile(ARCHIVE) as archive:
            rp, = {member.split('/')[0] for member in archive.namelist() if member.split('/')[0].endswith(' RP')}
            generated = import_bushes(archive)
            for name in NAMES:
                block = f'{NS}:block/{name}'
                item = f'{NS}:item/{name}'
                sprites[f'{ASSETS}/textures/block/{name}.png'] = archive.read(
                    f'{rp}/textures/wypnt/vb/blocks/{name}.png')
                expected.update({
                    f'{ASSETS}/blockstates/{name}.json': {'variants': {'': {'model': block}}},
                    f'{ASSETS}/models/block/{name}.json': {
                        'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': block},
                    },
                    f'{ASSETS}/models/item/{name}.json': {
                        'parent': 'minecraft:item/generated', 'textures': {'layer0': block},
                    },
                    f'{ASSETS}/items/{name}.json': {'model': {'type': 'minecraft:model', 'model': item}},
                })
            for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                labels = {}
                for name in NAMES:
                    prefix = f'tile.{NS}:{name}.name='
                    label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
                    labels[f'block.vampirebiomes_logs.{name}'] = label
                expected[f'assets/vampirebiomes_bushes/lang/{locale.lower()}.json'] = labels
        expected[f'{DATA}/tags/item/profane_flowers.json'] = {
            'replace': False, 'values': [f'{NS}:{name}' for name in NAMES],
        }
        self.assertEqual(set(generated), set(expected) | set(sprites))
        for path, data in expected.items():
            self.assertEqual(json.loads(generated[path]), data, path)
        for path, data in sprites.items():
            self.assertEqual(generated[path], data, path)
        for path, data in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), data, path)

    def test_loot_has_independent_seed_and_shears_pools(self):
        for name in NAMES:
            with self.subTest(name=name):
                path = RESOURCES / f'{DATA}/loot_table/blocks/{name}.json'
                self.assertEqual(json.loads(path.read_text(encoding='utf-8')), {
                    'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/{name}',
                    'pools': [
                        {'rolls': 1, 'condition': {'type': 'minecraft:random_chance', 'chance': 0.15},
                         'entries': [{'type': 'minecraft:item', 'name': 'minecraft:wheat_seeds'}]},
                        {'rolls': 1, 'condition': {'type': 'minecraft:match_tool',
                                                   'predicate': {'items': 'minecraft:shears'}},
                         'entries': [{'type': 'minecraft:item', 'name': f'{NS}:{name}'}]},
                    ],
                })


if __name__ == '__main__':
    unittest.main()
