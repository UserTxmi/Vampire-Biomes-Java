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
NAME = 'profane_short_grass'
ID = f'bg_vampirebiome:{NAME}'
ASSETS = 'assets/bg_vampirebiome'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')
sys.path.insert(0, str(ROOT / 'tools/content'))


class ProfaneShortGrass(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_visuals_and_names_regenerate_exactly(self):
        from generate_profane_short_grass import import_short_grass

        with ZipFile(ARCHIVE) as archive:
            generated = import_short_grass(archive)
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}

            def sprite(atlas):
                entries = json.loads(archive.read(f'{rp}/textures/{atlas}_texture.json'))['texture_data']
                return entries[ID]['textures']

            terrain, icon = sprite('terrain'), sprite('item')
            texture = f'{ASSETS}/textures/block/{NAME}.png'
            expected = {texture: archive.read(f'{rp}/{terrain}.png')}
            if terrain != icon:
                expected[f'{ASSETS}/textures/item/{NAME}.png'] = archive.read(f'{rp}/{icon}.png')
            block_model, item_model = (f'bg_vampirebiome:{folder}/{NAME}' for folder in ('block', 'item'))
            models = {
                f'{ASSETS}/blockstates/{NAME}.json': {'variants': {'': {'model': block_model}}},
                f'{ASSETS}/items/{NAME}.json': {'model': {'type': 'minecraft:model', 'model': item_model}},
                f'{ASSETS}/models/block/{NAME}.json': {
                    'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': block_model},
                },
                f'{ASSETS}/models/item/{NAME}.json': {
                    'parent': 'minecraft:item/generated', 'textures': {'layer0': block_model if icon == terrain else item_model},
                },
            }
            for locale in LOCALES:
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                label, = (line.split('=', 1)[1] for line in lines if line.startswith(f'tile.{ID}.name='))
                models[f'assets/vampirebiomes_short_grass/lang/{locale.lower()}.json'] = {
                    f'block.vampirebiomes_logs.{NAME}': label,
                }
        self.assertEqual(set(generated), set(expected) | set(models))
        for path, data in expected.items():
            self.assertEqual(generated[path], data, path)
        for path, data in models.items():
            self.assertEqual(json.loads(generated[path]), data, path)
        for path, data in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), data, path)

    def test_loot_has_independent_seed_and_shears_pools(self):
        path = RESOURCES / f'data/bg_vampirebiome/loot_table/blocks/{NAME}.json'
        self.assertEqual(json.loads(path.read_text(encoding='utf-8')), {
            'type': 'minecraft:block', 'random_sequence': f'bg_vampirebiome:blocks/{NAME}',
            'pools': [
                {'rolls': 1, 'condition': {'type': 'minecraft:random_chance', 'chance': 0.15},
                 'entries': [{'type': 'minecraft:item', 'name': 'minecraft:wheat_seeds'}]},
                {'rolls': 1, 'condition': {'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}},
                 'entries': [{'type': 'minecraft:item', 'name': ID}]},
            ],
        })


if __name__ == '__main__':
    unittest.main()
