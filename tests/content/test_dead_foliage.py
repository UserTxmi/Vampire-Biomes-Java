import json
from pathlib import Path
import sys
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
RESOURCE = ROOT / 'src/gameplay/resources'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((path / ARCHIVE_NAME for path in (ROOT, *ROOT.parents) if (path / ARCHIVE_NAME).is_file()),
               ROOT / ARCHIVE_NAME)
sys.path.insert(0, str(ROOT / 'tools/content'))
from generate_dead_foliage import import_dead_foliage


class DeadFoliage(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_archive_visuals_match_checked_in_resources(self):
        assets = 'assets/bg_vampirebiome'
        paths = {f'{assets}/{folder}/{name}.json'
                 for folder in ('blockstates', 'models/block', 'items')
                 for name in ('dead_leaves', 'dead_side_flower')}
        paths.update({f'{assets}/{path}' for path in (
            'models/item/dead_side_flower.json', 'textures/block/dead_leaves.png',
            'textures/block/dead_side_flower.png', 'textures/item/dead_side_flower.png',
        )})
        paths.update(f'assets/vampirebiomes_dead_foliage/lang/{locale}.json'
                     for locale in ('en_us', 'es_es', 'es_mx', 'pt_br'))
        with ZipFile(ARCHIVE) as archive:
            generated = import_dead_foliage(archive)
            self.assertEqual(set(generated), paths)
            rp, = {member.split('/', 1)[0] for member in archive.namelist()
                   if member.split('/', 1)[0].endswith(' RP')}
            for target, source in (
                ('block/dead_leaves', 'blocks/dead_leaves'),
                ('block/dead_side_flower', 'blocks/dead/log_flower'),
                ('item/dead_side_flower', 'items/dead_side_flower'),
            ):
                self.assertEqual(generated[f'{assets}/textures/{target}.png'],
                                 archive.read(f'{rp}/textures/wypnt/vb/{source}.png'))
        for path, data in generated.items():
            with self.subTest(path=path):
                self.assertEqual((RESOURCE / path).read_bytes(), data)

    def test_native_loot_only_contains_resolvable_source_drops(self):
        def loot(name):
            path = RESOURCE / f'data/bg_vampirebiome/loot_table/blocks/{name}.json'
            return json.loads(path.read_text(encoding='utf-8'))

        for name, condition in (
            ('dead_leaves', {'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}}),
            ('dead_side_flower', {'type': 'minecraft:survives_explosion'}),
        ):
            with self.subTest(name=name):
                self.assertEqual(loot(name), {
                    'type': 'minecraft:block', 'random_sequence': f'bg_vampirebiome:blocks/{name}',
                    'pools': [{'rolls': 1, 'condition': condition,
                               'entries': [{'type': 'minecraft:item', 'name': f'bg_vampirebiome:{name}'}]}],
                })


if __name__ == '__main__':
    unittest.main()
