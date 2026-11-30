"""Contract for the diagnostic export, not for placeable camp templates."""
import gzip
import io
from itertools import product
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

from test_structures import ROOT, TOOL, make_bedrock

EXPORT = ROOT / 'tools/world/export_profane_camp_spawners.py'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
HUNTER = 'bg_vampirebiome:vampire_hunter'
SOURCE = '/structures/bg_vb/profane/campsite/'
KEYS = list(product(range(1, 4), range(1, 5)))
MEMBERS = [f'{variant}/bg_vp_profanecamp{variant}_r{rotation}.mcstructure' for variant, rotation in KEYS]
POSITIONS = [(4, 1, 1), (5, 1, 4), (3, 1, 3), (5, 1, 4),
             (4, 1, 1), (1, 1, 3), (3, 1, 3), (5, 1, 4),
             (4, 1, 2), (3, 1, 3), (3, 1, 4), (4, 1, 3)]
DELAYS = [291, 173, 659, 601, 316, 208, 178, 162, 258, 750, 40, 268]
TIMING = {'MinSpawnDelay': 200, 'MaxSpawnDelay': 800, 'MaxNearbyEntities': 6,
          'RequiredPlayerRange': 16, 'SpawnCount': 4, 'SpawnRange': 4}


def decode(data, endian):
    """Independent typed NBT reader: each value retains its wire tag."""
    stream = io.BytesIO(data)

    def number(fmt):
        return struct.unpack(endian + fmt, stream.read(struct.calcsize(fmt)))[0]

    def string():
        return stream.read(number('H')).decode('utf-8')

    def value(kind):
        if kind in (1, 2, 3, 4, 5, 6):
            return kind, number(' bhiqfd'[kind])
        if kind == 8:
            return kind, string()
        if kind == 9:
            element = number('B')
            return kind, [value(element) for _ in range(number('i'))]
        if kind == 10:
            result = {}
            while field := number('B'):
                name = string()
                if name in result:
                    raise AssertionError(f'duplicate tag {name}')
                result[name] = value(field)
            return kind, result
        raise AssertionError(f'unexpected tag {kind}')

    if (number('B'), string()) != (10, ''):
        raise AssertionError('expected unnamed compound')
    _, root = value(10)
    if stream.read(1):
        raise AssertionError('trailing NBT bytes')
    return root


def name_tag(kind, name):
    return bytes([kind]) + struct.pack('<H', len(name)) + name.encode('ascii')


class ProfaneCampSpawners(unittest.TestCase):
    def run_cli(self, source, output):
        return subprocess.run([sys.executable, '-B', str(EXPORT), str(source), str(output)],
                              capture_output=True, text=True)

    def source_members(self):
        if not ARCHIVE.is_file():
            self.skipTest('local Bedrock archive not present')
        with ZipFile(ARCHIVE) as archive:
            names = [n for n in archive.namelist() if SOURCE in n and n.endswith('.mcstructure')]
            self.assertEqual(sorted(MEMBERS), sorted(n.split(SOURCE)[1] for n in names))
            return {n.split(SOURCE)[1]: archive.read(n) for n in names}

    def test_export_contains_only_typed_spawner_records_for_all_source_rotations(self):
        sources = self.source_members()
        expected = []
        for (variant, rotation), member, pos, delay in zip(KEYS, MEMBERS, POSITIONS, DELAYS, strict=True):
            with self.subTest(member=member):
                source = decode(sources[member], '<')
                structure = source['structure'][1]
                palette = structure['palette'][1]['default'][1]
                primary, secondary = (layer[1] for layer in structure['block_indices'][1])
                blocks = palette['block_palette'][1]
                cells = [i for i, (_, index) in enumerate(primary)
                         if index != -1 and blocks[index][1]['name'] == (8, 'minecraft:mob_spawner')]
                self.assertEqual(len(cells), 1)
                offset, = cells
                dimensions = [n for _, n in source['size'][1]]
                self.assertEqual(list(product(*(range(n) for n in dimensions)))[offset], pos)
                self.assertEqual(secondary[offset], (3, -1))
                fields = palette['block_position_data'][1][str(offset)][1]['block_entity_data'][1]
                self.assertEqual(fields['id'], (8, 'MobSpawner'))
                self.assertEqual(fields['EntityIdentifier'], (8, HUNTER))
                self.assertEqual(fields['Delay'], (2, delay))
                for key, number in TIMING.items():
                    self.assertEqual(fields[key], (2, number))
                expected.append((10, {'variant': (3, variant), 'rotation': (3, rotation),
                                      'pos': (9, [(3, n) for n in pos]), 'nbt': (10, {
                                          'id': (8, 'minecraft:mob_spawner'),
                                          'SpawnData': (10, {'entity': (10, {'id': (8, HUNTER)})}),
                                          'Delay': (2, delay),
                                          **{key: (2, number) for key, number in TIMING.items()},
                                      })}))

        with tempfile.TemporaryDirectory() as temp:
            output = Path(temp) / 'spawners.nbt'
            result = self.run_cli(ARCHIVE, output)
            self.assertEqual((0, '', ''), (result.returncode, result.stdout, result.stderr))
            self.assertEqual(list(Path(temp).iterdir()), [output])
            self.assertEqual(decode(gzip.decompress(output.read_bytes()), '>'), {'spawners': (9, expected)})

    def test_export_rejects_bad_final_member_without_replacing_output(self):
        sources = self.source_members()
        last = sources[MEMBERS[-1]]
        delay = name_tag(2, 'Delay') + struct.pack('<h', DELAYS[-1])
        entity = name_tag(8, 'EntityIdentifier') + struct.pack('<H', len(HUNTER)) + HUNTER.encode('ascii')
        self.assertEqual((last.count(delay), last.count(entity)), (1, 1))
        cases = {
            'unknown-field': last.replace(delay, delay + name_tag(2, 'ExtraDelay') + struct.pack('<h', 268)),
            'wrong-type': last.replace(delay, name_tag(3, 'Delay') + struct.pack('<i', 268)),
            'negative-delay': last.replace(delay, name_tag(2, 'Delay') + struct.pack('<h', -2)),
            'wrong-entity': last.replace(entity, name_tag(8, 'EntityIdentifier') + b'\x0d\x00minecraft:pig'),
            'malformed-nbt': last[:-1],
            'missing-member': None,
            'duplicate-member': last,
        }
        with tempfile.TemporaryDirectory() as temp:
            archive = Path(temp) / 'source.zip'
            output = Path(temp) / 'spawners.nbt'
            for label, malformed in cases.items():
                with self.subTest(case=label):
                    with ZipFile(archive, 'w') as candidate:
                        for member in MEMBERS[:-1]:
                            candidate.writestr('Synthetic BP' + SOURCE + member, sources[member])
                        if malformed is not None:
                            candidate.writestr('Synthetic BP' + SOURCE + MEMBERS[-1], malformed)
                        if label == 'duplicate-member':
                            candidate.writestr('Second BP' + SOURCE + MEMBERS[-1], last)
                    output.write_bytes(b'previous diagnostic output')
                    result = self.run_cli(archive, output)
                    self.assertEqual((1, ''), (result.returncode, result.stdout))
                    self.assertTrue(result.stderr.startswith('spawner export failed: '), result.stderr)
                    self.assertIn(MEMBERS[-1], result.stderr)
                    self.assertEqual(output.read_bytes(), b'previous diagnostic output')
                    self.assertEqual(set(Path(temp).iterdir()), {archive, output})

    def test_strict_template_converter_still_rejects_block_position_data(self):
        with tempfile.TemporaryDirectory() as temp:
            archive = Path(temp) / 'source.zip'
            output = Path(temp) / 'resources'
            member = 'bones/1/bg_vp_bones_1_rotation_1.mcstructure'
            with ZipFile(archive, 'w') as candidate:
                candidate.writestr('Synthetic BP/structures/bg_vb/dead/' + member,
                                   make_bedrock((1, 1, 1), [0], [-1], [('minecraft:air', {})], positions=['0']))
            result = subprocess.run([sys.executable, '-B', str(TOOL), str(archive), str(output)],
                                    capture_output=True, text=True)
            self.assertEqual((1, '', f'conversion failed: {member}: block position data is not supported\n'),
                             (result.returncode, result.stdout, result.stderr))
            self.assertFalse(output.exists())


if __name__ == '__main__':
    unittest.main()
