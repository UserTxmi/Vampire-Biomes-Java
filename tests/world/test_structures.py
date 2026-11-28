import gzip
import io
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


class WorldStructures(unittest.TestCase):
    def run_converter(self, archive, output):
        return subprocess.run([sys.executable, '-B', str(TOOL), str(archive), str(output)],
                              capture_output=True, text=True)

    def assert_success(self, result):
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual('Converted 48 structures.\n', result.stdout)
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
            z_bone = {'Name': 'minecraft:bone_block', 'Properties': {'axis': 'z'}}
            x_bone = {'Name': 'minecraft:bone_block', 'Properties': {'axis': 'x'}}
            self.assertEqual({(0, 0, 3): z_bone, (0, 1, 1): x_bone,
                              (1, 1, 2): {'Name': 'minecraft:air'}, (1, 2, 3): z_bone}, locations(actual))

    def test_unsupported_content_leaves_output_unchanged(self):
        rock = ('bg_vampirebiome:rocks', {})
        cases = [
            (make_bedrock((1, 1, 1), [0], [-1], [('example:unknown', {})]),
             'unsupported block state: example:unknown {}'),
            (make_bedrock((1, 1, 1), [0], [-1], [('minecraft:bone_block',
                                                   {'deprecated': 0, 'pillar_axis': 'z', 'extra': 0})]),
             "unsupported block state: minecraft:bone_block {'deprecated': 0, 'pillar_axis': 'z', 'extra': 0}"),
            (make_bedrock((1, 1, 1), [0], [0], [rock]), 'secondary block layer is not empty'),
            (make_bedrock((1, 1, 1), [0], [-1], [rock], entities=[1]), 'entities are not supported'),
            (make_bedrock((1, 1, 1), [0], [-1], [rock], positions=['0']), 'block position data is not supported'),
            (make_bedrock((1, 1, 1), [1], [-1], [rock]), 'primary palette index out of range at 0: 1'),
        ]
        good = make_bedrock((1, 1, 1), [0], [-1], [rock])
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
                        self.assertEqual({'Name', 'Properties'}, set(state))
                        self.assertEqual('minecraft:bone_block', state['Name'])
                        self.assertEqual({'axis'}, set(state['Properties']))
                        bone_axes.add(state['Properties']['axis'])
                    else:
                        self.assertIn(state, [{'Name': 'bg_vampirebiome:rocks'},
                                              {'Name': 'bg_vampirebiome:mossy_rocks'}])
                count += len(root['blocks'])
        self.assertEqual(1388, count)
        self.assertEqual({'x', 'y', 'z'}, bone_axes)
        # Independent source anchors: source index 7 at size 8×5×5, and 21 at 6×3×5.
        bone = read_java(RESOURCES / STRUCTURES / 'bones/1/1.nbt')
        rock = read_java(RESOURCES / STRUCTURES / 'rocks/1/1.nbt')
        self.assertEqual([8, 5, 5], bone['size'])
        self.assertEqual([6, 3, 5], rock['size'])
        self.assertEqual({'Name': 'minecraft:bone_block', 'Properties': {'axis': 'y'}}, locations(bone)[0, 1, 2])
        self.assertEqual({'Name': 'bg_vampirebiome:mossy_rocks'}, locations(rock)[1, 1, 1])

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
                        state = {'Name': entry['name']}
                        if 'pillar_axis' in entry['states']:
                            state['Properties'] = {'axis': entry['states']['pillar_axis']}
                        expected.append(state)
                    self.assertEqual(expected, flat)


if __name__ == '__main__':
    unittest.main()
