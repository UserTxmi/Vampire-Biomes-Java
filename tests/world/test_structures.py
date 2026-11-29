from collections import Counter
import gzip
import io
from itertools import product
import math
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[2]
TOOL = ROOT / 'tools/world/convert_structures.py'
RESOURCES = ROOT / 'src/world/resources'
STRUCTURES = Path('data/bg_vampirebiome/structure/dead')
MEMBERS = {
    f'{group}/{variant}/{rotation}': (
        f'{group}/{variant}/bg_vp_{stem}_{variant}_rotation_{rotation}.mcstructure'
    )
    for group, stem in [('bones', 'bones'), ('rocks', 'deadrocks')]
    for variant in range(1, 7)
    for rotation in range(1, 5)
}

BLACK_ROOTS = Path('data/bg_vampirebiome/structure/profane/black_roots')
BLACK_MEMBERS = {
    f'{variant}/{rotation}': f'{variant}/bg_vp_or_{variant}_rotation_{rotation}.mcstructure'
    for variant in range(1, 5)
    for rotation in range(1, 5)
}
BLACK_SOURCE = '/structures/bg_vb/profane/black_roots/'
PROFANE = 'bg_vampirebiome:profane_leaves'
SCARY = 'bg_vampirebiome:scary_profane_leaves'
ROCKS = Path('data/bg_vampirebiome/structure/profane/rocks')
ROCK_SOURCE = '/structures/bg_vb/profane/rocks/'
ROCK_MEMBERS = {
    f'{variant}/{rotation}': f'{variant}/bg_vp_rock_{variant}_rotation_{rotation}.mcstructure'
    for variant in range(1, 5)
    for rotation in range(1, 5)
}
DIRT = 'bg_vampirebiome:profane_dirt'
DIRT_BONES = 'bg_vampirebiome:profane_dirt_bones'
FALLEN_LOGS = Path('data/bg_vampirebiome/structure/profane/fallen_logs')
FALLEN_LOG_SOURCE = '/structures/bg_vb/profane/fallen_logs/'
FALLEN_LOG_MEMBERS = {
    (variant, rotation): f'{variant}/bg_vp_ftl_2_rotation_{rotation}.mcstructure'
    for variant in (2, 6)
    for rotation in range(1, 5)
}
VINED_FALLEN_LOG_MEMBERS = {
    (variant, rotation): f'{variant}/bg_vp_{stem}_rotation_{rotation}.mcstructure'
    for variant, stem in ((1, 'ftl_1'), (4, 'ftl_4'), (5, 'ftl_1'), (8, 'ftl_4'),
                          (9, 'treelog_1'), (11, 'treelog_3'))
    for rotation in range(1, 5)
}
LEAFY_FALLEN_LOG_MEMBERS = {
    (variant, rotation): f'{variant}/bg_vp_{stem}_rotation_{rotation}.mcstructure'
    for variant, stem in ((3, 'ftl_3'), (7, 'ftl_3'), (10, 'treelog_2'), (12, 'treelog_4'))
    for rotation in range(1, 5)
}
ALL_FALLEN_LOG_KEYS = FALLEN_LOG_MEMBERS.keys() | VINED_FALLEN_LOG_MEMBERS.keys() | LEAFY_FALLEN_LOG_MEMBERS.keys()
TREES = Path('data/bg_vampirebiome/structure/profane/trees')
TREE_SOURCE = '/structures/bg_vb/profane/trees/'
DRY_LAKES = Path('data/bg_vampirebiome/structure/profane/dry_lakes')
DRY_LAKE_MEMBERS = {
    Path(f'{variant}/{rotation}.nbt'): f'{variant}/bg_vp_lake_{variant}_rotation_{rotation}.mcstructure'
    for variant in range(1, 10) for rotation in range(1, 5)
}
DEAD_TREES = STRUCTURES / 'trees'
DEAD_TREE_MEMBERS = {
    (variant, rotation): f'{variant}/bg_vp_deadtree_{variant}_rotation_{rotation}.mcstructure'
    for variant in range(1, 8) for rotation in range(1, 5)
}
PORTALS = Path('data/bg_vampirebiome/structure/profane/portals/1')
PORTAL_MEMBERS = {rotation: f'bg_vp_profportal_1_rotation_{rotation}.mcstructure' for rotation in range(1, 5)}
TREE_MEMBERS = {
    Path(f'{variant}/{rotation}.nbt'): f'{variant}/bg_vp_proftree_{variant}_rotation_{rotation}.mcstructure'
    for variant in range(1, 8)
    for rotation in range(1, 5)
}
NATURAL_LEAF_STATE = {'bg_vampirebiome:persistent_bit': 0, 'bg_vampirebiome:placed': 0}
PROFANE_LOG = 'bg_vampirebiome:profane_log'
PROFANE_VINE = 'bg_vampirebiome:profane_vine'
PROFANE_BRANCH = 'bg_vampirebiome:profane_branch'
BRANCH_FLAGS = ('east_connected', 'north_connected', 'south_connected', 'vertical_connected', 'west_connected')

sys.path.insert(0, str(ROOT))
from tools.world.convert_structures import BedrockNBT


def make_bedrock(size, primary, secondary, blocks, entities=(), positions=None):
    def string(value):
        raw = value.encode('utf-8')
        return struct.pack('<H', len(raw)) + raw

    def integer(value):
        return struct.pack('<i', value)

    def nbt_list(tag, items):
        return bytes([tag]) + integer(len(items)) + b''.join(items)

    def compound(*fields):
        return b''.join(bytes([tag]) + string(name) + value for tag, name, value in fields) + b'\0'

    palette = [compound(
        (8, 'name', string(name)),
        (10, 'states', compound(*(
            (8, k, string(v)) if isinstance(v, str) else (1, k, bytes([v]))
            for k, v in states.items()
        ))),
        (3, 'version', integer(18168865)),
    ) for name, states in blocks]
    return b'\x0a\0\0' + compound(
        (3, 'format_version', integer(1)),
        (9, 'size', nbt_list(3, list(map(integer, size)))),
        (10, 'structure', compound(
            (9, 'block_indices', nbt_list(9, [nbt_list(3, list(map(integer, layer)))
                                              for layer in (primary, secondary)])),
            (9, 'entities', nbt_list(10, [compound() for _ in entities])),
            (10, 'palette', compound((10, 'default', compound(
                (9, 'block_palette', nbt_list(10, palette)),
                (10, 'block_position_data', compound(*(
                    (10, k, compound()) for k in (positions or ())
                ))),
            )))),
        )),
        (9, 'structure_world_origin', nbt_list(3, list(map(integer, (-100, 64, 200))))),
    )


def read_nbt(data, endian):
    """Independent decoder for the tags used by the template fixtures."""
    stream = io.BytesIO(data)

    def num(fmt):
        return struct.unpack(endian + fmt, stream.read(struct.calcsize(fmt)))[0]

    def string():
        return stream.read(num('H')).decode('utf-8')

    def payload(tag):
        if tag == 1:
            return num('b')
        if tag == 3:
            return num('i')
        if tag == 8:
            return string()
        if tag == 9:
            kind = num('B')
            return [payload(kind) for _ in range(num('i'))]
        if tag == 10:
            fields = {}
            while kind := num('B'):
                name = string()
                if name in fields:
                    raise AssertionError(f'duplicate NBT tag {name!r}')
                fields[name] = payload(kind)
            return fields
        raise AssertionError(f'unexpected NBT tag {tag}')

    assert num('B') == 10 and string() == ''
    root = payload(10)
    assert not stream.read()
    return root


def read_java(path):
    return read_nbt(gzip.decompress(path.read_bytes()), '>')


def locations(structure):
    return {tuple(block['pos']): structure['palette'][block['state']] for block in structure['blocks']}


class BedrockShorts(unittest.TestCase):
    def test_signed_little_endian_shorts_consume_exactly_two_bytes(self):
        data = (b'\x0a\0\0\x02\x03\0min\0\x80'
                b'\x02\x03\0max\xff\x7f'
                b'\x09\x06\0values\x02\x05\0\0\0\0\x80\xff\xff\0\0\x01\0\xff\x7f'
                b'\x09\x05\0empty\x02\0\0\0\0'
                b'\x01\x04\0next\x2a\0')
        self.assertEqual({'min': -32768, 'max': 32767,
                          'values': [-32768, -1, 0, 1, 32767], 'empty': [], 'next': 42},
                         BedrockNBT(data).root())

    def test_truncated_short_is_rejected(self):
        prefix = b'\x0a\0\0\x02\x05\0short'
        for remaining in (b'', b'\x01'):
            with self.subTest(remaining=remaining), self.assertRaisesRegex(ValueError, '^truncated NBT$'):
                BedrockNBT(prefix + remaining).root()

    def test_short_list_length_is_bounded_by_two_bytes_per_element(self):
        prefix = b'\x0a\0\0\x09\x06\0values\x02'
        for count, remaining in ((-1, b'\0'), (2, b'\0\x80\xff'), (2**31 - 1, b'\0')):
            with self.subTest(count=count), self.assertRaisesRegex(ValueError, '^invalid NBT list length$'):
                BedrockNBT(prefix + struct.pack('<i', count) + remaining).root()


class BedrockFloats(unittest.TestCase):
    def test_little_endian_float32_scalars_and_lists(self):
        data = (b'\x0a\0\0\x05\x03\0pos' + struct.pack('<f', 1.25)
                + b'\x05\x03\0neg' + struct.pack('<f', -2.75)
                + b'\x09\x06\0values\x05' + struct.pack('<i2f', 2, 1.25, -2.75)
                + b'\x09\x05\0empty\x05' + struct.pack('<i', 0)
                + b'\x01\x04\0next\x2a\0')
        self.assertEqual({'pos': 1.25, 'neg': -2.75, 'values': [1.25, -2.75], 'empty': [], 'next': 42},
                         BedrockNBT(data).root())


class BedrockLongs(unittest.TestCase):
    def test_signed_little_endian_long64_scalars_and_lists(self):
        minimum, maximum = -(2**63), 2**63 - 1
        samples = (minimum, -(2**53 + 1), 2**53 + 1, maximum)
        data = (b'\x0a\0\0\x04\x03\0min' + struct.pack('<q', minimum)
                + b'\x04\x03\0max' + struct.pack('<q', maximum)
                + b'\x09\x06\0values\x04' + struct.pack('<i4q', len(samples), *samples)
                + b'\x09\x05\0empty\x04' + struct.pack('<i', 0)
                + b'\x01\x04\0next\x2a\0')
        root = BedrockNBT(data).root()
        self.assertEqual({'min': minimum, 'max': maximum, 'values': list(samples), 'empty': [], 'next': 42}, root)
        for value in (root['min'], root['max'], *root['values']):
            self.assertIs(type(value), int)


class WorldStructures(unittest.TestCase):
    def run_converter(self, archive, output, *options):
        return subprocess.run([sys.executable, '-B', str(TOOL), *options, str(archive), str(output)],
                              capture_output=True, text=True)

    def assert_success(self, result, count=48):
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(f'Converted {count} structures.\n', result.stdout)
        self.assertEqual('', result.stderr)

    def make_archive(self, path, fixture, final=None):
        with zipfile.ZipFile(path, 'w') as archive:
            for key, member in MEMBERS.items():
                archive.writestr('Synthetic BP/structures/bg_vb/dead/' + member,
                                 final if final is not None and key == 'rocks/6/4' else fixture)

    def test_bedrock_to_java_roundtrip(self):
        size = (2, 3, 4)
        indices = [-1] * math.prod(size)
        for index, state in [(3, 0), (5, 1), (18, 2), (23, 0)]:
            indices[index] = state
        fixture = make_bedrock(size, indices, [-1] * len(indices), [
            ('minecraft:bone_block', {'deprecated': 0, 'pillar_axis': 'z'}),
            ('minecraft:bone_block', {'deprecated': 0, 'pillar_axis': 'x'}),
            ('minecraft:air', {}),
        ])
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            self.make_archive(archive, fixture)
            self.assert_success(self.run_converter(archive, output))
            self.assertEqual({STRUCTURES / (key + '.nbt') for key in MEMBERS},
                             {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            actual = read_java(output / STRUCTURES / 'bones/1/1.nbt')
            self.assertEqual({'DataVersion', 'size', 'entities', 'palette', 'blocks'}, set(actual))
            self.assertEqual(5023, actual['DataVersion'])
            self.assertEqual(list(size), actual['size'])
            self.assertEqual([], actual['entities'])
            self.assertEqual(3, len(actual['palette']))
            self.assertEqual(4, len(actual['blocks']))
            z_bone = {'id': 'minecraft:bone_block', 'properties': {'axis': 'z'}}
            x_bone = {'id': 'minecraft:bone_block', 'properties': {'axis': 'x'}}
            self.assertEqual({(0, 0, 3): z_bone, (0, 1, 1): x_bone,
                              (1, 1, 2): {'id': 'minecraft:air'}, (1, 2, 3): z_bone}, locations(actual))

    def test_module_entrypoint_matches_script(self):
        def run(entry, *args):
            return subprocess.run([sys.executable, '-B', *entry, *args], cwd=ROOT,
                                  capture_output=True, text=True)

        module = ['-m', 'tools.world.convert_structures']
        script = [str(TOOL)]
        direct = run(script, '--help')
        packaged = run(module, '--help')
        self.assertEqual((direct.returncode, direct.stderr), (0, ''))
        self.assertIn('--slice', direct.stdout)
        # Python versions can show different program names for `-m` in the usage line.
        self.assertEqual((packaged.returncode, packaged.stderr), (0, ''), packaged.stderr)
        self.assertEqual(packaged.stdout.split('\n\n', 1)[1], direct.stdout.split('\n\n', 1)[1])
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            archive = root / 'source.zip'
            self.make_archive(archive, make_bedrock((1, 1, 1), [0], [-1], [('minecraft:air', {})]))
            outputs = []
            for name, entry in [('module', module), ('script', script)]:
                target = root / name
                self.assert_success(run(entry, archive, target))
                outputs.append({p.relative_to(target): p.read_bytes() for p in target.rglob('*.nbt')})
            self.assertEqual(len(outputs[0]), 48)
            self.assertEqual(outputs[0], outputs[1])

    def test_explicit_dead_slice_matches_default(self):
        fixture = make_bedrock((1, 1, 1), [0], [-1], [('minecraft:air', {})])
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            archive = root / 'source.zip'
            self.make_archive(archive, fixture)
            snapshots = []
            for name, options in [('default', ()), ('explicit', ('--slice', 'dead'))]:
                output = root / name
                self.assert_success(self.run_converter(archive, output, *options))
                snapshots.append({p.relative_to(output): p.read_bytes()
                                  for p in output.rglob('*') if p.is_file()})
            self.assertEqual({STRUCTURES / (key + '.nbt') for key in MEMBERS}, snapshots[0].keys())
            self.assertEqual(snapshots[0], snapshots[1])

    def test_repeated_slice_leaves_output_unchanged(self):
        fixture = make_bedrock((1, 1, 1), [0], [-1], [('minecraft:air', {})])
        for selections in [('black-roots', 'black-roots'), ('black-roots', 'dead')]:
            with self.subTest(selections=selections), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                self.make_archive(archive, fixture)
                with zipfile.ZipFile(archive, 'a') as source:
                    for member in BLACK_MEMBERS.values():
                        source.writestr('Synthetic BP' + BLACK_SOURCE + member, fixture)
                targets = [output / STRUCTURES / 'bones/1/1.nbt', output / BLACK_ROOTS / '1/1.nbt']
                for target in targets:
                    target.parent.mkdir(parents=True)
                    target.write_bytes(b'existing')
                usage = self.run_converter(archive, output, '--help').stdout.split('\n\n', 1)[0]
                result = self.run_converter(archive, output, '--slice', selections[0], '--slice', selections[1])
                files = {p for p in output.rglob('*') if p.is_file()}
                self.assertEqual(
                    (2, '', f'{usage}\n{TOOL.name}: error: --slice may only be specified once\n', 0,
                     [b'existing', b'existing']),
                    (result.returncode, result.stdout, result.stderr, len(files - set(targets)),
                     [target.read_bytes() if target in files else None for target in targets]),
                )

    def test_unsupported_content_leaves_output_unchanged(self):
        rock = ('bg_vampirebiome:rocks', {})
        good = make_bedrock((1, 1, 1), [0], [-1], [rock])
        cases = [
            (make_bedrock((1, 1, 1), [0], [-1], [('example:unknown', {})]),
             'unsupported block state: example:unknown {}'),
            (make_bedrock((1, 1, 1), [0], [-1], [('minecraft:bone_block',
                                                   {'deprecated': 0, 'pillar_axis': 'z', 'extra': 0})]),
             "unsupported block state: minecraft:bone_block {'deprecated': 0, 'pillar_axis': 'z', 'extra': 0}"),
            # This zero would pass the bone mapper's numeric check if decoded as a regular int.
            (make_bedrock((1, 1, 1), [0], [-1], [('minecraft:bone_block',
                                                   {'deprecated': 0, 'pillar_axis': 'z'})]).replace(
                b'\x01\x0a\0deprecated\0', b'\x02\x0a\0deprecated\0\0', 1),
             'unsupported Bedrock NBT tag 2'),
            (good[:3] + b'\x05\x05\0value' + struct.pack('<f', 1.25) + good[3:],
             'unsupported Bedrock NBT tag 5'),
            (good[:3] + b'\x09\x05\0value\x05' + struct.pack('<if', 1, -2.75) + good[3:],
             'unsupported Bedrock NBT list tag 5'),
            (good[:3] + b'\x04\x05\0value' + struct.pack('<q', 2**63 - 1) + good[3:],
             'unsupported Bedrock NBT tag 4'),
            (good[:3] + b'\x09\x05\0value\x04' + struct.pack('<iq', 1, -(2**63)) + good[3:],
             'unsupported Bedrock NBT list tag 4'),
            (make_bedrock((1, 1, 1), [0], [0], [rock]), 'secondary block layer is not empty'),
            (make_bedrock((1, 1, 1), [0], [-1], [rock], entities=[1]), 'entities are not supported'),
            (make_bedrock((1, 1, 1), [0], [-1], [rock], positions=['0']), 'block position data is not supported'),
            (make_bedrock((1, 1, 1), [1], [-1], [rock]), 'primary palette index out of range at 0: 1'),
        ]
        for invalid, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = output / STRUCTURES / 'bones/1/1.nbt'
                target.parent.mkdir(parents=True)
                target.write_bytes(b'existing')
                self.make_archive(archive, good, invalid)
                result = self.run_converter(archive, output)
                self.assertEqual(1, result.returncode, result.stderr)
                self.assertEqual('', result.stdout)
                self.assertEqual(f"conversion failed: {MEMBERS['rocks/6/4']}: {error}\n", result.stderr)
                self.assertEqual([target], [p for p in output.rglob('*') if p.is_file()])
                self.assertEqual(b'existing', target.read_bytes())

    def test_packaged_templates(self):
        expected = {STRUCTURES / (key + '.nbt') for key in MEMBERS}
        expected |= {BLACK_ROOTS / (key + '.nbt') for key in BLACK_MEMBERS}
        expected |= {ROCKS / (key + '.nbt') for key in ROCK_MEMBERS}
        expected |= {Path(f'data/bg_vampirebiome/structure/profane/ruins/1/{rotation}.nbt')
                     for rotation in range(1, 5)}
        expected |= {Path(f'data/bg_vampirebiome/structure/profane/bushes/{variant}/{rotation}.nbt')
                     for variant in range(1, 4) for rotation in range(1, 5)}
        expected |= {FALLEN_LOGS / f'{variant}/{rotation}.nbt'
                     for variant, rotation in ALL_FALLEN_LOG_KEYS}
        expected |= {TREES / path for path in TREE_MEMBERS}
        expected |= {PORTALS / f'{rotation}.nbt' for rotation in PORTAL_MEMBERS}
        expected |= {DEAD_TREES / f'{variant}/{rotation}.nbt' for variant, rotation in DEAD_TREE_MEMBERS}
        expected |= {DRY_LAKES / path for path in DRY_LAKE_MEMBERS}
        self.assertEqual(expected, {p.relative_to(RESOURCES) for p in RESOURCES.rglob('*') if p.is_file()})
        count = 0
        bone_axes = set()
        for key in MEMBERS:
            with self.subTest(key=key):
                root = read_java(RESOURCES / STRUCTURES / (key + '.nbt'))
                self.assertEqual(5023, root['DataVersion'])
                self.assertEqual([], root['entities'])
                self.assertEqual(3, len(root['size']))
                self.assertTrue(all(n > 0 for n in root['size']))
                self.assertTrue(root['blocks'])
                self.assertEqual(len(root['blocks']), len(locations(root)))
                self.assertEqual(set(range(len(root['palette']))), {b['state'] for b in root['blocks']})
                for pos, state in locations(root).items():
                    self.assertEqual(3, len(pos))
                    self.assertTrue(all(0 <= v < n for v, n in zip(pos, root['size'])))
                    if key.startswith('bones/'):
                        self.assertEqual({'id', 'properties'}, set(state))
                        self.assertEqual('minecraft:bone_block', state['id'])
                        self.assertEqual({'axis'}, set(state['properties']))
                        bone_axes.add(state['properties']['axis'])
                    else:
                        self.assertIn(state, [{'id': 'bg_vampirebiome:rocks'},
                                              {'id': 'bg_vampirebiome:mossy_rocks'}])
                count += len(root['blocks'])
        self.assertEqual(1388, count)
        self.assertEqual({'x', 'y', 'z'}, bone_axes)
        # Independent source anchors: source index 7 at size 8×5×5, and 21 at 6×3×5.
        bone = read_java(RESOURCES / STRUCTURES / 'bones/1/1.nbt')
        rock = read_java(RESOURCES / STRUCTURES / 'rocks/1/1.nbt')
        self.assertEqual([8, 5, 5], bone['size'])
        self.assertEqual([6, 3, 5], rock['size'])
        self.assertEqual({'id': 'minecraft:bone_block', 'properties': {'axis': 'y'}}, locations(bone)[0, 1, 2])
        self.assertEqual({'id': 'bg_vampirebiome:mossy_rocks'}, locations(rock)[1, 1, 1])

    def test_regeneration_from_local_archive(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_success(self.run_converter(archive, output))
            for key, member in MEMBERS.items():
                with self.subTest(key=key):
                    path = STRUCTURES / (key + '.nbt')
                    self.assertEqual(gzip.decompress((RESOURCES / path).read_bytes()),
                                     gzip.decompress((output / path).read_bytes()))
                    source_name, = [n for n in source.namelist()
                                    if n.endswith('/structures/bg_vb/dead/' + member)]
                    bedrock = read_nbt(source.read(source_name), '<')
                    java = read_java(output / path)
                    self.assertEqual(bedrock['size'], java['size'])
                    primary, _ = bedrock['structure']['block_indices']
                    palette = bedrock['structure']['palette']['default']['block_palette']
                    # Reconstruct the Bedrock flat grid from Java output, independent of
                    # the converter's offset-to-position and palette-numbering choices.
                    flat = [None] * len(primary)
                    _, height, depth = java['size']
                    for (x, y, z), state in locations(java).items():
                        flat[(x * height + y) * depth + z] = state
                    expected = []
                    for index in primary:
                        if index == -1:
                            expected.append(None)
                            continue
                        entry = palette[index]
                        state = {'id': entry['name']}
                        if 'pillar_axis' in entry['states']:
                            state['properties'] = {'axis': entry['states']['pillar_axis']}
                        expected.append(state)
                    self.assertEqual(expected, flat)


    def test_black_roots_roundtrip(self):
        size = (2, 2, 3)
        fixture = make_bedrock(size, [0, -1, 1, -1, 2, -1, 3, 4, -1, -1, -1, 5], [-1] * 12, [
            ('minecraft:blackstone', {}), ('minecraft:air', {}),
            (PROFANE, {'bg_vampirebiome:persistent_bit': 0, 'bg_vampirebiome:placed': 1}),
            (SCARY, {'bg_vampirebiome:persistent_bit': 1, 'bg_vampirebiome:placed': 0,
                     'bg_vampirebiome:updated_bit': 1}),
            ('minecraft:obsidian', {}), ('minecraft:crying_obsidian', {}),
        ])
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            self.make_archive(archive, fixture)
            with zipfile.ZipFile(archive, 'a') as source:
                for member in BLACK_MEMBERS.values():
                    source.writestr('Synthetic BP' + BLACK_SOURCE + member, fixture)
                source.writestr('Synthetic BP' + BLACK_SOURCE + 'unselected.mcstructure', b'invalid')
            untouched = output / STRUCTURES / 'bones/1/1.nbt'
            untouched.parent.mkdir(parents=True)
            untouched.write_bytes(b'existing')
            self.assert_success(self.run_converter(archive, output, '--slice', 'black-roots'), count=16)
            self.assertEqual(b'existing', untouched.read_bytes())
            expected = {BLACK_ROOTS / (key + '.nbt') for key in BLACK_MEMBERS}
            expected.add(untouched.relative_to(output))
            self.assertEqual(expected, {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            java = read_java(output / BLACK_ROOTS / '1/1.nbt')
            self.assertEqual(list(size), java['size'])
            self.assertEqual(5023, java['DataVersion'])
            self.assertEqual([], java['entities'])
            self.assertEqual(6, len(java['blocks']))
            self.assertEqual(6, len(java['palette']))
            self.assertEqual({
                (0, 0, 0): {'id': 'minecraft:blackstone'},
                (0, 0, 2): {'id': 'minecraft:air'},
                (0, 1, 1): {'id': PROFANE, 'properties': {
                    'persistent_bit': 'false', 'placed': 'true', 'updated_bit': 'false'}},
                (1, 0, 0): {'id': SCARY, 'properties': {
                    'persistent_bit': 'true', 'placed': 'false', 'updated_bit': 'true'}},
                (1, 0, 1): {'id': 'minecraft:obsidian'},
                (1, 1, 2): {'id': 'minecraft:crying_obsidian'},
            }, locations(java))

    def test_black_roots_invalid_state_leaves_output_unchanged(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            target = output / BLACK_ROOTS / '1/1.nbt'
            target.parent.mkdir(parents=True)
            target.write_bytes(b'existing')
            good = make_bedrock((1, 1, 1), [0], [-1], [('minecraft:blackstone', {})])
            bad = make_bedrock((1, 1, 1), [0], [-1], [(PROFANE, {
                'bg_vampirebiome:persistent_bit': 0, 'bg_vampirebiome:placed': 2})])
            with zipfile.ZipFile(archive, 'w') as source:
                for key, member in BLACK_MEMBERS.items():
                    source.writestr('Synthetic BP' + BLACK_SOURCE + member, bad if key == '4/4' else good)
            result = self.run_converter(archive, output, '--slice', 'black-roots')
            self.assertEqual(1, result.returncode)
            self.assertEqual('', result.stdout)
            self.assertEqual(
                f"conversion failed: black_roots/{BLACK_MEMBERS['4/4']}: unsupported block state: {PROFANE} "
                "{'bg_vampirebiome:persistent_bit': 0, 'bg_vampirebiome:placed': 2}\n", result.stderr)
            self.assertEqual([target], [p for p in output.rglob('*') if p.is_file()])
            self.assertEqual(b'existing', target.read_bytes())

    def test_packaged_black_roots(self):
        counts = Counter()
        omitted = 0
        sizes = [
            [(7, 3, 6), (6, 3, 7), (7, 3, 6), (6, 3, 7)],
            [(6, 3, 5), (5, 3, 6), (6, 3, 5), (5, 3, 6)],
            [(4, 6, 5), (5, 6, 5), (4, 6, 5), (5, 6, 4)],
            [(6, 6, 6)] * 4,
        ]
        for key in BLACK_MEMBERS:
            with self.subTest(key=key):
                variant, rotation = map(int, key.split('/'))
                java = read_java(RESOURCES / BLACK_ROOTS / (key + '.nbt'))
                self.assertEqual(sizes[variant - 1][rotation - 1], tuple(java['size']))
                self.assertEqual(5023, java['DataVersion'])
                self.assertEqual([], java['entities'])
                self.assertEqual(set(range(len(java['palette']))), {b['state'] for b in java['blocks']})
                placed = locations(java)
                self.assertEqual(len(java['blocks']), len(placed))
                for pos, state in placed.items():
                    self.assertEqual(3, len(pos))
                    self.assertTrue(all(0 <= v < n for v, n in zip(pos, java['size'])))
                    self.assertIn('id', state)
                    if state['id'] in (PROFANE, SCARY):
                        self.assertEqual({'id', 'properties'}, set(state))
                        self.assertEqual({'persistent_bit': 'false', 'placed': 'false', 'updated_bit': 'false'},
                                         state['properties'])
                    else:
                        self.assertEqual({'id'}, set(state))
                    counts[state['id']] += 1
                omitted += math.prod(java['size']) - len(placed)
        self.assertEqual({'minecraft:blackstone': 300, 'minecraft:obsidian': 60, 'minecraft:crying_obsidian': 16,
                          PROFANE: 8, SCARY: 12, 'minecraft:air': 1}, dict(counts))
        self.assertEqual(1841, omitted)

    def test_black_roots_regeneration_from_local_archive(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_success(self.run_converter(archive, output, '--slice', 'black-roots'), count=16)
            for key, member in BLACK_MEMBERS.items():
                with self.subTest(key=key):
                    path = BLACK_ROOTS / (key + '.nbt')
                    self.assertEqual(gzip.decompress((RESOURCES / path).read_bytes()),
                                     gzip.decompress((output / path).read_bytes()))
                    source_name, = [n for n in source.namelist() if n.endswith(BLACK_SOURCE + member)]
                    bedrock = read_nbt(source.read(source_name), '<')
                    java = read_java(output / path)
                    self.assertEqual(bedrock['size'], java['size'])
                    primary, secondary = bedrock['structure']['block_indices']
                    self.assertEqual({-1}, set(secondary))
                    palette = bedrock['structure']['palette']['default']['block_palette']
                    placed = locations(java)
                    width, height, depth = bedrock['size']
                    for (x, y, z), index in zip(((x, y, z) for x in range(width) for y in range(height)
                                                for z in range(depth)), primary):
                        if index == -1:
                            self.assertNotIn((x, y, z), placed)
                            continue
                        entry = palette[index]
                        state = {'id': entry['name']}
                        if entry['name'] in (PROFANE, SCARY):
                            source_states = entry['states']
                            state['properties'] = {
                                'persistent_bit': ('false', 'true')[source_states['bg_vampirebiome:persistent_bit']],
                                'placed': ('false', 'true')[source_states['bg_vampirebiome:placed']],
                                'updated_bit': ('false', 'true')[source_states.get('bg_vampirebiome:updated_bit', 0)],
                            }
                        self.assertEqual(state, placed.get((x, y, z)))

    def assert_fallen_log_grid(self, data, output):
        axes = {'west': 'x', 'east': 'x', 'up': 'y', 'south': 'z', 'north': 'z'}
        bedrock = read_nbt(data, '<')
        size, structure = bedrock['size'], bedrock['structure']
        primary, secondary = structure['block_indices']
        self.assertEqual([-1] * math.prod(size), secondary)
        self.assertEqual([], structure['entities'])
        palette = structure['palette']['default']
        self.assertEqual({}, palette['block_position_data'])
        states = []
        for entry in palette['block_palette']:
            self.assertEqual(PROFANE_LOG, entry['name'])
            self.assertEqual({'minecraft:block_face'}, entry['states'].keys())
            axis = axes[entry['states']['minecraft:block_face']]
            states.append({'id': PROFANE_LOG, 'properties': {'axis': axis}})
        cells = product(*(range(length) for length in size))
        expected = {pos: states[index] for pos, index in zip(cells, primary, strict=True) if index != -1}
        java = read_java(output)
        self.assertEqual((5023, size, []), (java['DataVersion'], java['size'], java['entities']))
        self.assertEqual(len(expected), len(java['blocks']))
        self.assertEqual(expected, locations(java))  # Exact keys also prove omitted cells stay absent.

    def test_profane_fallen_logs_selects_eight_paths_and_preserves_prior_slices(self):
        fixtures = {}
        faces = ('west', 'south', 'east', 'north')
        for variant, rotation in FALLEN_LOG_MEMBERS:
            primary = [-1] * 12
            primary[rotation - 1] = 0
            primary[4 if variant == 2 else 7] = 1
            fixtures[variant, rotation] = make_bedrock((2, 2, 3), primary, [-1] * 12, [
                (PROFANE_LOG, {'minecraft:block_face': faces[rotation - 1]}),
                (PROFANE_LOG, {'minecraft:block_face': 'up'}),
            ])
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            with zipfile.ZipFile(archive, 'w') as source:
                for key, member in FALLEN_LOG_MEMBERS.items():
                    source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member, fixtures[key])
                for unselected in ('1/bg_vp_ftl_2_rotation_1.mcstructure',
                                   '6/bg_vp_ftl_6_rotation_1.mcstructure',
                                   *VINED_FALLEN_LOG_MEMBERS.values(), *LEAFY_FALLEN_LOG_MEMBERS.values()):
                    source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + unselected, b'invalid')
            expected = {FALLEN_LOGS / f'{variant}/{rotation}.nbt' for variant, rotation in FALLEN_LOG_MEMBERS}
            prior = {path.relative_to(RESOURCES): path.read_bytes() for path in RESOURCES.rglob('*.nbt')
                     if path.relative_to(RESOURCES) not in expected}
            self.assertEqual(232, len(prior))
            for path, data in prior.items():
                (output / path).parent.mkdir(parents=True, exist_ok=True)
                (output / path).write_bytes(data)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-fallen-logs'), count=8)
            actual = {path.relative_to(output): path.read_bytes() for path in output.rglob('*') if path.is_file()}
            self.assertEqual(prior.keys() | expected, actual.keys())
            self.assertEqual(prior, {path: actual[path] for path in prior})
            for key, data in fixtures.items():
                with self.subTest(key=key):
                    self.assert_fallen_log_grid(data, output / FALLEN_LOGS / f'{key[0]}/{key[1]}.nbt')

    def test_profane_fallen_logs_regeneration_from_local_archive(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-fallen-logs'), count=8)
            self.assertEqual({FALLEN_LOGS / f'{variant}/{rotation}.nbt' for variant, rotation in FALLEN_LOG_MEMBERS},
                             {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            for (variant, rotation), member in FALLEN_LOG_MEMBERS.items():
                with self.subTest(variant=variant, rotation=rotation):
                    name, = [name for name in source.namelist()
                             if name.partition('/')[0].endswith(' BP') and name.endswith(FALLEN_LOG_SOURCE + member)]
                    self.assert_fallen_log_grid(source.read(name), output / FALLEN_LOGS / f'{variant}/{rotation}.nbt')

    def test_profane_fallen_logs_rejects_invalid_palette_or_layers_without_writing(self):
        log = (PROFANE_LOG, {'minecraft:block_face': 'up'})
        good = make_bedrock((1, 1, 1), [0], [-1], [log])
        cases = (
            (make_bedrock((1, 1, 1), [0], [-1], [log, (PROFANE_LOG, {'minecraft:block_face': 'invalid'})]),
             f"unsupported block state: {PROFANE_LOG} {{'minecraft:block_face': 'invalid'}}"),
            (make_bedrock((1, 1, 1), [0], [0], [log]), 'secondary block layer is not empty'),
        )
        for invalid, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = output / FALLEN_LOGS / '2/1.nbt'
                target.parent.mkdir(parents=True)
                target.write_bytes(b'existing')
                with zipfile.ZipFile(archive, 'w') as source:
                    for key, member in FALLEN_LOG_MEMBERS.items():
                        source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member,
                                        invalid if key == (6, 4) else good)
                result = self.run_converter(archive, output, '--slice', 'profane-fallen-logs')
                member = FALLEN_LOG_MEMBERS[6, 4]
                self.assertEqual((1, '', f'conversion failed: fallen_logs/{member}: {error}\n'),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, {p: p.read_bytes() for p in output.rglob('*') if p.is_file()})

    def assert_vined_fallen_log_grid(self, data, output, *, tree=False):
        axes = {'west': 'x', 'east': 'x', 'up': 'y', 'south': 'z', 'north': 'z'}
        if tree:
            axes['down'] = 'y'
        source = read_nbt(data, '<')
        size, structure = source['size'], source['structure']
        primary, secondary = structure['block_indices']
        self.assertEqual([-1] * math.prod(size), secondary)
        self.assertEqual([], structure['entities'])
        palette = structure['palette']['default']
        self.assertEqual({}, palette['block_position_data'])
        states = []
        for entry in palette['block_palette']:
            name, block = entry['name'], entry['states']
            if tree and name == 'minecraft:air':
                self.assertEqual({}, block)
                states.append({'id': name})
                continue
            if name == PROFANE_LOG:
                props = {'axis': axes[block['minecraft:block_face']]}
            elif name == PROFANE_VINE:
                props = {'block_face': block['minecraft:block_face']}
            elif name == PROFANE or (tree and name == SCARY):
                self.assertEqual(NATURAL_LEAF_STATE, block)
                props = dict.fromkeys(('persistent_bit', 'placed', 'updated_bit'), 'false')
            else:
                self.assertEqual(PROFANE_BRANCH, name)
                props = {'block_face': block['minecraft:block_face']}
                for flag in BRANCH_FLAGS:
                    props[flag] = {0: 'false', 1: 'true'}[block[f'bg_vampirebiome:{flag}']]
            states.append({'id': name, 'properties': props})
        cells = product(*(range(length) for length in size))
        expected = {pos: states[index] for pos, index in zip(cells, primary, strict=True) if index != -1}
        java = read_java(output)
        self.assertEqual((5023, size, []), (java['DataVersion'], java['size'], java['entities']))
        self.assertEqual(len(expected), len(java['blocks']))
        self.assertEqual(expected, locations(java))

    def test_profane_vined_fallen_logs_selects_24_paths_and_preserves_prior_templates(self):
        fixtures = {}
        faces = ('west', 'south', 'east', 'north')
        for (variant, rotation), member in VINED_FALLEN_LOG_MEMBERS.items():
            primary = [-1] * 16
            primary[variant], primary[12 + rotation - 1] = 0, 1
            palette = [
                (PROFANE_LOG, {'minecraft:block_face': faces[rotation - 1]}),
                (PROFANE_VINE, {'minecraft:block_face': faces[rotation % 4]}),
            ]
            if variant in (9, 11):
                flags = {f'bg_vampirebiome:{flag}': (idx + rotation) % 2 for idx, flag in enumerate(BRANCH_FLAGS)}
                primary[0] = 2
                palette.append((PROFANE_BRANCH, {'minecraft:block_face': 'up', **flags}))
            fixtures[member] = make_bedrock((2, 2, 4), primary, [-1] * 16, palette)
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            with zipfile.ZipFile(archive, 'w') as source:
                for member, data in fixtures.items():
                    source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member, data)
                for member in (*FALLEN_LOG_MEMBERS.values(), *LEAFY_FALLEN_LOG_MEMBERS.values(),
                               '5/bg_vp_ftl_5_rotation_1.mcstructure'):
                    source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member, b'invalid')
            new_paths = {FALLEN_LOGS / f'{variant}/{rotation}.nbt' for variant, rotation in VINED_FALLEN_LOG_MEMBERS}
            self.assertEqual(24, len(new_paths))
            prior = {p.relative_to(RESOURCES): p.read_bytes() for p in RESOURCES.rglob('*.nbt')
                     if p.relative_to(RESOURCES) not in new_paths}
            self.assertEqual(216, len(prior))
            self.assertLessEqual({FALLEN_LOGS / f'{variant}/{rotation}.nbt' for variant, rotation in FALLEN_LOG_MEMBERS},
                                 prior.keys())
            for path, data in prior.items():
                (output / path).parent.mkdir(parents=True, exist_ok=True)
                (output / path).write_bytes(data)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-vined-fallen-logs'), count=24)
            actual = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(prior.keys() | new_paths, actual.keys())
            self.assertEqual(prior, {path: actual[path] for path in prior})
            for (variant, rotation), member in VINED_FALLEN_LOG_MEMBERS.items():
                with self.subTest(member=member):
                    self.assert_vined_fallen_log_grid(fixtures[member], output / FALLEN_LOGS / f'{variant}/{rotation}.nbt')

    def test_profane_vined_fallen_logs_regeneration_from_local_archive(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-vined-fallen-logs'), count=24)
            expected = {FALLEN_LOGS / f'{variant}/{rotation}.nbt' for variant, rotation in VINED_FALLEN_LOG_MEMBERS}
            self.assertEqual(expected, {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            for (variant, rotation), member in VINED_FALLEN_LOG_MEMBERS.items():
                with self.subTest(member=member):
                    name, = [name for name in source.namelist()
                             if name.partition('/')[0].endswith(' BP') and name.endswith(FALLEN_LOG_SOURCE + member)]
                    self.assert_vined_fallen_log_grid(source.read(name), output / FALLEN_LOGS / f'{variant}/{rotation}.nbt')

    def test_profane_vined_fallen_logs_rejects_invalid_states_without_writing(self):
        log = (PROFANE_LOG, {'minecraft:block_face': 'up'})
        good = make_bedrock((1, 1, 1), [0], [-1], [log])
        branch = {f'bg_vampirebiome:{flag}': 0 for flag in BRANCH_FLAGS}
        branch['bg_vampirebiome:vertical_connected'] = 2
        cases = (
            (PROFANE_LOG, {'minecraft:block_face': 'invalid'}),
            (PROFANE_VINE, {'minecraft:block_face': 'up'}),
            (PROFANE_BRANCH, {**branch, 'minecraft:block_face': 'up'}),
            (PROFANE_BRANCH, {'minecraft:block_face': 'down', **{
                f'bg_vampirebiome:{flag}': 0 for flag in BRANCH_FLAGS
            }}),
        )
        for name, states in cases:
            with self.subTest(name=name), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = output / FALLEN_LOGS / '1/1.nbt'
                target.parent.mkdir(parents=True)
                target.write_bytes(b'existing')
                invalid = make_bedrock((1, 1, 1), [0], [-1], [log, (name, states)])
                with zipfile.ZipFile(archive, 'w') as source:
                    for key, member in VINED_FALLEN_LOG_MEMBERS.items():
                        source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member,
                                        invalid if key == (11, 4) else good)
                result = self.run_converter(archive, output, '--slice', 'profane-vined-fallen-logs')
                member = VINED_FALLEN_LOG_MEMBERS[11, 4]
                error = f'conversion failed: fallen_logs/{member}: unsupported block state: {name} {states}\n'
                self.assertEqual((1, '', error), (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, {p: p.read_bytes() for p in output.rglob('*') if p.is_file()})

    def test_profane_leafy_fallen_logs_selects_16_paths_and_preserves_prior_templates(self):
        leaf = (PROFANE, NATURAL_LEAF_STATE)
        log = (PROFANE_LOG, {'minecraft:block_face': 'up'})
        paths = {FALLEN_LOGS / f'{variant}/{rotation}.nbt': member
                 for (variant, rotation), member in LEAFY_FALLEN_LOG_MEMBERS.items()}
        self.assertEqual(16, len(paths))
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            fixtures = {}
            with zipfile.ZipFile(archive, 'w') as source:
                for (variant, rotation), member in LEAFY_FALLEN_LOG_MEMBERS.items():
                    primary = [-1] * 16
                    leaf_cell = {3: 0, 7: 1, 10: 2, 12: 3}[variant]
                    primary[leaf_cell], primary[11 + rotation] = 0, 1
                    fixtures[member] = make_bedrock((2, 2, 4), primary, [-1] * 16, [leaf, log])
                    source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member, fixtures[member])
                for member in (*FALLEN_LOG_MEMBERS.values(), *VINED_FALLEN_LOG_MEMBERS.values(),
                               '7/bg_vp_ftl_7_rotation_1.mcstructure'):
                    source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member, b'invalid')
            prior = {p.relative_to(RESOURCES): p.read_bytes() for p in RESOURCES.rglob('*.nbt')
                     if p.relative_to(RESOURCES) not in paths}
            self.assertEqual(224, len(prior))
            prior_logs = FALLEN_LOG_MEMBERS.keys() | VINED_FALLEN_LOG_MEMBERS.keys()
            self.assertLessEqual({FALLEN_LOGS / f'{v}/{r}.nbt' for v, r in prior_logs}, prior.keys())
            for path, data in prior.items():
                (output / path).parent.mkdir(parents=True, exist_ok=True)
                (output / path).write_bytes(data)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-leafy-fallen-logs'), count=16)
            actual = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(prior.keys() | paths.keys(), actual.keys())
            self.assertEqual(prior, {path: actual[path] for path in prior})
            for path, member in paths.items():
                with self.subTest(member=member):
                    self.assert_vined_fallen_log_grid(fixtures[member], output / path)

    def test_profane_leafy_fallen_logs_regeneration_from_local_archive(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        paths = {FALLEN_LOGS / f'{variant}/{rotation}.nbt': member
                 for (variant, rotation), member in LEAFY_FALLEN_LOG_MEMBERS.items()}
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-leafy-fallen-logs'), count=16)
            self.assertEqual(paths.keys(), {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            for path, member in paths.items():
                with self.subTest(member=member):
                    name, = [name for name in source.namelist()
                             if name.partition('/')[0].endswith(' BP') and name.endswith(FALLEN_LOG_SOURCE + member)]
                    self.assert_vined_fallen_log_grid(source.read(name), output / path)

    def test_profane_leafy_fallen_logs_rejects_unsupported_states_without_writing(self):
        leaf = (PROFANE, NATURAL_LEAF_STATE)
        good = make_bedrock((1, 1, 1), [0], [-1], [leaf])
        down_branch = {'minecraft:block_face': 'down', **{
            f'bg_vampirebiome:{flag}': 0 for flag in BRANCH_FLAGS
        }}
        for name, states in ((PROFANE, {**NATURAL_LEAF_STATE, 'bg_vampirebiome:placed': 2}),
                             (SCARY, NATURAL_LEAF_STATE), (PROFANE_VINE, {'minecraft:block_face': 'up'}),
                             (PROFANE_BRANCH, down_branch)):
            with self.subTest(name=name), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = output / FALLEN_LOGS / '3/1.nbt'
                target.parent.mkdir(parents=True)
                target.write_bytes(b'existing')
                invalid = make_bedrock((1, 1, 1), [0], [-1], [leaf, (name, states)])
                with zipfile.ZipFile(archive, 'w') as source:
                    for key, member in LEAFY_FALLEN_LOG_MEMBERS.items():
                        source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member,
                                        invalid if key == (12, 4) else good)
                result = self.run_converter(archive, output, '--slice', 'profane-leafy-fallen-logs')
                member = LEAFY_FALLEN_LOG_MEMBERS[12, 4]
                error = f'conversion failed: fallen_logs/{member}: unsupported block state: {name} {states}\n'
                self.assertEqual((1, '', error), (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, {p: p.read_bytes() for p in output.rglob('*') if p.is_file()})

    def test_profane_trees_selects_28_paths_and_preserves_prior_templates(self):
        palette = [
            (PROFANE_LOG, {'minecraft:block_face': 'up'}),
            (PROFANE_VINE, {'minecraft:block_face': 'north'}),
            (PROFANE_BRANCH, {'minecraft:block_face': 'west', **{
                f'bg_vampirebiome:{flag}': int(flag == 'west_connected') for flag in BRANCH_FLAGS
            }}),
            (PROFANE_BRANCH, {'minecraft:block_face': 'down', **{
                f'bg_vampirebiome:{flag}': 0 for flag in BRANCH_FLAGS
            }}),
            (PROFANE, NATURAL_LEAF_STATE), (SCARY, NATURAL_LEAF_STATE), ('minecraft:air', {}),
        ]
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            fixtures = {}
            with zipfile.ZipFile(archive, 'w') as source:
                for index, (path, member) in enumerate(TREE_MEMBERS.items()):
                    primary = [-1] * 36
                    primary[index:index + len(palette)] = range(len(palette))
                    fixtures[path] = make_bedrock((3, 3, 4), primary, [-1] * 36, palette)
                    source.writestr('Synthetic BP' + TREE_SOURCE + member, fixtures[path])
                source.writestr('Synthetic BP' + TREE_SOURCE + '8/bg_vp_proftree_8_rotation_1.mcstructure', b'invalid')
            new_paths = {TREES / path for path in TREE_MEMBERS}
            self.assertEqual(28, len(new_paths))
            prior = {p.relative_to(RESOURCES): p.read_bytes() for p in RESOURCES.rglob('*.nbt')
                     if p.relative_to(RESOURCES) not in new_paths}
            self.assertEqual(212, len(prior))
            for path, data in prior.items():
                (output / path).parent.mkdir(parents=True, exist_ok=True)
                (output / path).write_bytes(data)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-trees'), count=28)
            actual = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(prior.keys() | new_paths, actual.keys())
            self.assertEqual(prior, {path: actual[path] for path in prior})
            for path, data in fixtures.items():
                with self.subTest(path=path):
                    self.assert_vined_fallen_log_grid(data, output / TREES / path, tree=True)

    def test_profane_tree_log_down_maps_like_up_but_remains_unsupported_in_fallen_logs(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            down = (PROFANE_LOG, {'minecraft:block_face': 'down'})
            up = (PROFANE_LOG, {'minecraft:block_face': 'up'})
            fixture = make_bedrock((1, 2, 1), [0, 1], [-1, -1], [up, down])
            with zipfile.ZipFile(archive, 'w') as source:
                for member in TREE_MEMBERS.values():
                    source.writestr('Synthetic BP' + TREE_SOURCE + member, fixture)
                for members in (FALLEN_LOG_MEMBERS, VINED_FALLEN_LOG_MEMBERS, LEAFY_FALLEN_LOG_MEMBERS):
                    for member in members.values():
                        source.writestr('Synthetic BP' + FALLEN_LOG_SOURCE + member, fixture)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-trees'), count=28)
            vertical = {'id': PROFANE_LOG, 'properties': {'axis': 'y'}}
            self.assertEqual({(0, 0, 0): vertical, (0, 1, 0): vertical},
                             locations(read_java(output / TREES / '1/1.nbt')))
            before = {p: p.read_bytes() for p in output.rglob('*') if p.is_file()}
            for slice_name, first in (('profane-fallen-logs', FALLEN_LOG_MEMBERS[2, 1]),
                                      ('profane-vined-fallen-logs', VINED_FALLEN_LOG_MEMBERS[1, 1]),
                                      ('profane-leafy-fallen-logs', LEAFY_FALLEN_LOG_MEMBERS[3, 1])):
                with self.subTest(slice=slice_name):
                    result = self.run_converter(archive, output, '--slice', slice_name)
                    error = f'conversion failed: fallen_logs/{first}: unsupported block state: {PROFANE_LOG} {down[1]}\n'
                    self.assertEqual((1, '', error), (result.returncode, result.stdout, result.stderr))
                    self.assertEqual(before, {p: p.read_bytes() for p in output.rglob('*') if p.is_file()})

    def test_profane_trees_regeneration_from_local_archive(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-trees'), count=28)
            self.assertEqual({TREES / path for path in TREE_MEMBERS},
                             {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            for path, member in TREE_MEMBERS.items():
                with self.subTest(member=member):
                    name, = [name for name in source.namelist()
                             if name.partition('/')[0].endswith(' BP') and name.endswith(TREE_SOURCE + member)]
                    target = output / TREES / path
                    self.assert_vined_fallen_log_grid(source.read(name), target, tree=True)
                    cells = locations(read_java(target))
                    self.assertEqual(3 if path == Path('6/4.nbt') else 0,
                                     sum(state['id'] == 'minecraft:air' for state in cells.values()))

    def test_profane_trees_rejects_invalid_states_and_layers_without_writing(self):
        leaf = (SCARY, NATURAL_LEAF_STATE)
        good = make_bedrock((1, 1, 1), [0], [-1], [leaf])
        invalid_leaf = {**NATURAL_LEAF_STATE, 'bg_vampirebiome:placed': 2}
        invalid_branch = {'minecraft:block_face': 'invalid', **{
            f'bg_vampirebiome:{flag}': 0 for flag in BRANCH_FLAGS
        }}
        cases = (
            (make_bedrock((1, 1, 1), [0], [-1], [leaf, (PROFANE_BRANCH, invalid_branch)]),
             f'unsupported block state: {PROFANE_BRANCH} {invalid_branch}'),
            (make_bedrock((1, 1, 1), [0], [-1], [leaf, (SCARY, invalid_leaf)]),
             f'unsupported block state: {SCARY} {invalid_leaf}'),
            (make_bedrock((1, 1, 1), [0], [-1], [leaf, ('minecraft:air', {'extra': 1})]),
             "unsupported block state: minecraft:air {'extra': 1}"),
            (make_bedrock((1, 1, 1), [0], [-1], [(PROFANE_LOG, {'minecraft:block_face': 'invalid'})]),
             f"unsupported block state: {PROFANE_LOG} {{'minecraft:block_face': 'invalid'}}"),
            (make_bedrock((1, 1, 1), [0], [0], [leaf]), 'secondary block layer is not empty'),
        )
        last = Path('7/4.nbt')
        for invalid, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = output / TREES / '1/1.nbt'
                target.parent.mkdir(parents=True)
                target.write_bytes(b'existing')
                with zipfile.ZipFile(archive, 'w') as source:
                    for path, member in TREE_MEMBERS.items():
                        source.writestr('Synthetic BP' + TREE_SOURCE + member, invalid if path == last else good)
                result = self.run_converter(archive, output, '--slice', 'profane-trees')
                self.assertEqual((1, '', f'conversion failed: trees/{TREE_MEMBERS[last]}: {error}\n'),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, {p: p.read_bytes() for p in output.rglob('*') if p.is_file()})

    def test_profane_rocks_rejects_unsupported_content_without_writing(self):
        good = make_bedrock((2, 1, 2), [0, -1, 1, -1], [-1] * 4, [(DIRT, {}), (DIRT_BONES, {})])
        cases = [
            ([(DIRT, {}), ('bg_vampirebiome:rocks', {})], [-1], (), None,
             'unsupported block state: bg_vampirebiome:rocks {}'),
            ([(DIRT_BONES, {'unexpected': 1})], [-1], (), None,
             f"unsupported block state: {DIRT_BONES} {{'unexpected': 1}}"),
            ([(DIRT, {})], [0], (), None, 'secondary block layer is not empty'),
            ([(DIRT, {})], [-1], [1], None, 'entities are not supported'),
            ([(DIRT, {})], [-1], (), ['0'], 'block position data is not supported'),
        ]
        for palette, second, entities, positions, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = output / ROCKS / '1/1.nbt'
                target.parent.mkdir(parents=True)
                target.write_bytes(b'existing')
                bad = make_bedrock((1, 1, 1), [0], second, palette, entities, positions)
                with zipfile.ZipFile(archive, 'w') as source:
                    for key, member in ROCK_MEMBERS.items():
                        source.writestr('Synthetic BP' + ROCK_SOURCE + member, bad if key == '4/4' else good)
                result = self.run_converter(archive, output, '--slice', 'profane-rocks')
                self.assertEqual((1, '', f"conversion failed: rocks/{ROCK_MEMBERS['4/4']}: {error}\n"),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual([target], [p for p in output.rglob('*') if p.is_file()])
                self.assertEqual(b'existing', target.read_bytes())

    def test_packaged_profane_rocks(self):
        sizes = [(3, 3, 3), (3, 4, 3), (4, 4, 4), (5, 4, 5)]
        counts = [(7, 5, 15), (12, 6, 18), (17, 11, 36), (34, 11, 55)]
        for key in ROCK_MEMBERS:
            with self.subTest(key=key):
                variant = int(key.split('/')[0]) - 1
                java = read_java(RESOURCES / ROCKS / (key + '.nbt'))
                self.assertEqual({'DataVersion', 'size', 'entities', 'palette', 'blocks'}, java.keys())
                self.assertEqual(5023, java['DataVersion'])
                self.assertEqual([], java['entities'])
                self.assertEqual(sizes[variant], tuple(java['size']))
                self.assertCountEqual([{'id': DIRT}, {'id': DIRT_BONES}], java['palette'])
                placed = locations(java)
                self.assertEqual(len(java['blocks']), len(placed))
                for pos in placed:
                    self.assertEqual(3, len(pos))
                    self.assertTrue(all(0 <= v < n for v, n in zip(pos, java['size'])))
                ids = Counter(state['id'] for state in placed.values())
                self.assertEqual(counts[variant], (ids[DIRT], ids[DIRT_BONES], math.prod(java['size']) - len(placed)))
        first = locations(read_java(RESOURCES / ROCKS / '1/1.nbt'))
        self.assertEqual({'id': DIRT}, first[0, 0, 0])
        self.assertEqual({'id': DIRT_BONES}, first[0, 0, 1])
        self.assertNotIn((0, 0, 2), first)

    def test_profane_rocks_regeneration_from_local_archive(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_success(self.run_converter(archive, output, '--slice', 'profane-rocks'), count=16)
            self.assertEqual({ROCKS / (key + '.nbt') for key in ROCK_MEMBERS},
                             {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            source_names = {n.split(ROCK_SOURCE, 1)[1]: n for n in source.namelist()
                            if ROCK_SOURCE in n and n.endswith('.mcstructure')}
            self.assertEqual(set(ROCK_MEMBERS.values()), source_names.keys())
            for key, member in ROCK_MEMBERS.items():
                with self.subTest(key=key):
                    path = ROCKS / (key + '.nbt')
                    java = read_java(output / path)
                    self.assertEqual(read_java(RESOURCES / path), java)
                    bedrock = read_nbt(source.read(source_names[member]), '<')
                    self.assertEqual(1, bedrock['format_version'])
                    self.assertEqual(bedrock['size'], java['size'])
                    structure = bedrock['structure']
                    self.assertEqual([], structure['entities'])
                    primary, secondary = structure['block_indices']
                    self.assertEqual([-1] * math.prod(java['size']), secondary)
                    palette = structure['palette']['default']
                    self.assertEqual({}, palette['block_position_data'])
                    self.assertCountEqual([(DIRT, {}), (DIRT_BONES, {})],
                                          [(b['name'], b['states']) for b in palette['block_palette']])
                    actual = [None] * len(primary)
                    _, height, depth = java['size']
                    for (x, y, z), state in locations(java).items():
                        actual[(x * height + y) * depth + z] = state
                    self.assertEqual([None if i == -1 else {'id': palette['block_palette'][i]['name']}
                                      for i in primary], actual)


if __name__ == '__main__':
    from test_profane_bushes import ProfaneBushes
    from test_profane_ruins import ProfaneRuins

    unittest.main()
