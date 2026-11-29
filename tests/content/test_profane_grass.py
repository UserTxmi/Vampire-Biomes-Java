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


class ProfaneGrass(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_visuals_and_names_regenerate_exactly(self):
        from generate_profane_grass import import_profane_grass

        model = 'bg_vampirebiome:block/profane_grass'
        expected = {
            f'{ASSETS}/blockstates/profane_grass.json': {'variants': {'': {'model': model}}},
            f'{ASSETS}/items/profane_grass.json': {'model': {'type': 'minecraft:model', 'model': model}},
            f'{ASSETS}/models/block/profane_grass.json': {
                'parent': 'minecraft:block/cube_bottom_top',
                'textures': {'top': model + '_top', 'side': model + '_side',
                             'bottom': 'bg_vampirebiome:block/profane_dirt'},
            },
        }
        for locale, label in {
            'en_us': 'Profane Grass', 'es_es': 'Hierba profana', 'es_mx': 'Hierba profana',
            'pt_br': 'Bloco de Grama Profana',
        }.items():
            expected[f'assets/vampirebiomes_grass/lang/{locale}.json'] = {'block.vampirebiomes_ground.profane_grass': label}
        sprites = {}
        with ZipFile(ARCHIVE) as archive:
            generated = import_profane_grass(archive)
            rp, = {member.split('/')[0] for member in archive.namelist() if member.split('/')[0].endswith(' RP')}
            for name in ('profane_grass_top', 'profane_grass_side', 'profane_dirt'):
                path = f'{ASSETS}/textures/block/{name}.png'
                source = archive.read(f'{rp}/textures/wypnt/vb/blocks/{name}.png')
                if name == 'profane_dirt':
                    self.assertEqual((RESOURCES / path).read_bytes(), source)
                else:
                    sprites[path] = source
        self.assertEqual(set(generated), set(expected) | set(sprites))
        for path, data in expected.items():
            self.assertEqual(json.loads(generated[path]), data, path)
        for path, data in sprites.items():
            self.assertEqual(generated[path], data, path)
        for path, data in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), data, path)

    def test_loot_uses_only_the_non_silk_touch_dirt_drop(self):
        path = RESOURCES / 'data/bg_vampirebiome/loot_table/blocks/profane_grass.json'
        self.assertEqual(json.loads(path.read_text(encoding='utf-8')), {
            'type': 'minecraft:block', 'random_sequence': 'bg_vampirebiome:blocks/profane_grass',
            'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:inverted',
                                               'term': 'minecraft:tool/can_silk_touch'},
                       'entries': [{'type': 'minecraft:item', 'name': 'bg_vampirebiome:profane_dirt'}]}],
        })


if __name__ == '__main__':
    unittest.main()
