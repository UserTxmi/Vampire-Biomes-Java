from collections import Counter
from itertools import product
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

from test_profane_portals import snapshot
from test_structures import ROOT, locations, make_bedrock, read_java, read_nbt

TOOL = ROOT / 'tools/world/convert_inactive_ritual.py'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
MEMBER = 'structures/bg_vb/ritual/ritual_1.mcstructure'
TARGET = Path('data/bg_vampirebiome/structure/ritual/ritual_1.nbt')
AIR = ('minecraft:air', {})
SLAB = ('minecraft:polished_tuff_slab', {'minecraft:vertical_half': 'bottom'})
RUNE = ('bg_vampirebiome:runic_block', {'minecraft:block_face': 'up'})
ALTAR = 'bg_vampirebiome:ritual_altar'


class InactiveRitual(unittest.TestCase):
    def run_cli(self, archive, output):
        return subprocess.run([sys.executable, '-B', str(TOOL), str(archive), str(output)],
                              capture_output=True, text=True)

    def assert_template(self, path, size, expected):
        java = read_java(path)
        self.assertEqual({'DataVersion', 'size', 'palette', 'blocks', 'entities'}, java.keys())
        self.assertEqual((5023, size, []), (java['DataVersion'], java['size'], java['entities']))
        self.assertEqual(len(expected), len(java['blocks']))
        self.assertTrue(all(block.keys() == {'pos', 'state'} and 0 <= block['state'] < len(java['palette'])
                            for block in java['blocks']))
        self.assertEqual(expected, locations(java))
        self.assertEqual(len({state['id'] for state in expected.values()}), len(java['palette']))

    def test_original_ritual_matches_every_coordinate_and_bundled_template(self):
        archive = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), None)
        if archive is None:
            self.skipTest('local source archive not present')
        with ZipFile(archive) as source:
            member, = [name for name in source.namelist()
                       if name.partition('/')[0].endswith(' BP') and name.partition('/')[2] == MEMBER]
            bedrock = read_nbt(source.read(member), '<')
        size, structure = bedrock['size'], bedrock['structure']
        self.assertEqual([9, 3, 9], size)
        primary, secondary = structure['block_indices']
        self.assertEqual([-1] * 243, secondary)
        self.assertEqual([], structure['entities'])
        palette = structure['palette']['default']
        self.assertEqual({}, palette['block_position_data'])
        expected = {}
        for pos, index in zip(product(*(range(n) for n in size)), primary, strict=True):
            if index == -1:
                continue
            self.assertTrue(0 <= index < len(palette['block_palette']))
            block = palette['block_palette'][index]
            name, states = block['name'], block['states']
            result = {'id': name}
            if name == 'minecraft:polished_tuff_slab':
                self.assertEqual({'minecraft:vertical_half': 'bottom'}, states)
                result['properties'] = {'type': 'bottom', 'waterlogged': 'false'}
            elif name == 'bg_vampirebiome:runic_block':
                self.assertEqual({'minecraft:block_face': 'up'}, states)
                result['properties'] = {'facing': 'up'}
            else:
                self.assertEqual({}, states)
                if name == ALTAR:
                    result['properties'] = {'scroll_used': 'none', 'accepts_offers': 'false'}
            expected[pos] = result
        self.assertEqual(Counter({
            'minecraft:air': 148, 'minecraft:polished_tuff_slab': 32,
            'bg_vampirebiome:runic_block': 8, 'bg_vampirebiome:cursed_bricks': 41,
            'bg_vampirebiome:skull_block': 4, 'minecraft:chiseled_tuff_bricks': 9, ALTAR: 1,
        }), Counter(state['id'] for state in expected.values()))
        with tempfile.TemporaryDirectory() as temp:
            output = Path(temp)
            result = self.run_cli(archive, output)
            self.assertEqual((0, 'Converted 1 structure.\n', ''), (result.returncode, result.stdout, result.stderr))
            self.assertEqual({TARGET}, snapshot(output).keys())
            self.assert_template(output / TARGET, size, expected)
            self.assertEqual((output / TARGET).read_bytes(), (ROOT / 'src/gameplay/resources' / TARGET).read_bytes())

    def test_explicit_air_is_written_but_minus_one_and_ritual_2_are_not(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            other = TARGET.with_name('ritual_2.nbt')
            (output / TARGET).parent.mkdir(parents=True)
            (output / other).write_bytes(b'untouched')
            with ZipFile(archive, 'w') as source:
                source.writestr('Synthetic BP/' + MEMBER, make_bedrock((1, 1, 3), [0, -1, 1], [-1] * 3, [AIR, RUNE]))
                source.writestr('Synthetic BP/' + MEMBER.replace('ritual_1', 'ritual_2'), b'not supported')
            result = self.run_cli(archive, output)
            self.assertEqual((0, 'Converted 1 structure.\n', ''), (result.returncode, result.stdout, result.stderr))
            self.assertEqual({TARGET, other}, snapshot(output).keys())
            self.assertEqual(b'untouched', (output / other).read_bytes())
            self.assert_template(output / TARGET, [1, 1, 3], {
                (0, 0, 0): {'id': 'minecraft:air'},
                (0, 0, 2): {'id': 'bg_vampirebiome:runic_block', 'properties': {'facing': 'up'}},
            })

    def test_rejects_invalid_or_unsupported_data_without_replacing_output(self):
        def save(primary=0, secondary=-1, blocks=(AIR,), **metadata):
            return make_bedrock((1, 1, 1), [primary], [secondary], blocks, **metadata)

        good = save()
        cases = {
            'missing': ([], 'expected one source entry, found 0'),
            'ritual_2 only': ([('Synthetic BP/' + MEMBER.replace('ritual_1', 'ritual_2'), good)],
                              'expected one source entry, found 0'),
            'duplicate': ([('Synthetic BP/' + MEMBER, good), ('Second BP/' + MEMBER, good)],
                          'expected one source entry, found 2'),
        }
        payloads = [
            (good[:-1], 'truncated NBT'),
            (save(primary=1), 'primary palette index out of range at 0: 1'),
            (save(secondary=0), 'secondary block layer is not empty'),
            (save(entities=[1]), 'entities are not supported'),
            (save(positions=['0']), 'block position data is not supported'),
        ]
        for block in [('bg_vampirebiome:skull_with_candle', {}),
                      (RUNE[0], {'minecraft:block_face': 'north'}),
                      (SLAB[0], {'minecraft:vertical_half': 'top'}), (ALTAR, {'unexpected': 1})]:
            # Reject unsupported palette entries even when no cell references them.
            payloads.append((save(blocks=(AIR, block)), f'unsupported block state: {block[0]} {block[1]}'))
        cases.update({error: ([('Synthetic BP/' + MEMBER, data)], error) for data, error in payloads})
        for label, (members, error) in cases.items():
            with self.subTest(case=label), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                (output / TARGET).parent.mkdir(parents=True)
                (output / TARGET).write_bytes(b'existing template')
                with ZipFile(archive, 'w') as source:
                    for name, data in members:
                        source.writestr(name, data)
                result = self.run_cli(archive, output)
                self.assertEqual((1, '', f'conversion failed: {MEMBER}: {error}\n'),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual({TARGET: b'existing template'}, snapshot(output))


if __name__ == '__main__':
    unittest.main()
