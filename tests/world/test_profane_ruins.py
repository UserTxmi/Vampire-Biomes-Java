import itertools
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

from test_structures import ROOT, TOOL, RESOURCES, locations, make_bedrock, read_java, read_nbt

RUINS = Path('data/bg_vampirebiome/structure/profane/ruins/1')
SOURCE = '/structures/bg_vb/profane/ruins/1/'
MEMBERS = [f'bg_vp_profruin_1_rotation_{rotation}.mcstructure' for rotation in range(1, 5)]
STAIRS = {'minecraft:polished_tuff_stairs', 'minecraft:tuff_brick_stairs'}
SLAB = 'minecraft:polished_tuff_slab'
LEAF = 'bg_vampirebiome:profane_leaves'
MOSS = 'bg_vampirebiome:dead_hanging_moss'
TUFF = 'minecraft:chiseled_tuff'
IDS = STAIRS | {SLAB, LEAF, MOSS, TUFF, 'minecraft:chiseled_tuff_bricks',
                'minecraft:tuff_bricks', 'minecraft:polished_tuff'}
LEAF_DEFAULT = {'id': LEAF, 'properties': dict.fromkeys(('persistent_bit', 'placed', 'updated_bit'), 'false')}
TIP = {'id': MOSS, 'properties': {'block_bit': 'tip'}}
MOSS_CELLS = [((6, 7, 3), (6, 7, 4)), ((3, 8, 6), (4, 8, 6)),
              ((6, 8, 8), (6, 8, 7)), ((8, 8, 6), (7, 8, 6))]
SIZES = [(13, 12, 12), (12, 13, 13), (13, 13, 12), (12, 13, 13)]
CORNERS = [(2, 0, 1), (1, 1, 2), (2, 1, 2), (2, 1, 2)]
DIRECTIONS = [(0, -1), (1, 0), (0, 1), (-1, 0)]  # clockwise from north


def expected_shape(grid, pos):
    """Dry Java rule in clockwise indices; only source stair cells participate."""
    x, y, z = pos
    source_to_clockwise = [1, 3, 2, 0]

    def stair(cell):
        entry = grid.get(cell)
        if not entry or entry['name'] not in STAIRS:
            return None, None
        props = entry['states']
        return source_to_clockwise[props['weirdo_direction']], props['upside_down_bit']

    def adjacent(direction):
        dx, dz = DIRECTIONS[direction % 4]
        return stair((x + dx, y, z + dz))

    facing, half = stair(pos)
    for offset, shape in ((0, 'outer'), (2, 'inner')):
        other, other_half = adjacent(facing + offset)
        if (other_half == half and (other - facing) % 2
                and adjacent(other + 2 - offset) != (facing, half)):
            return shape + ('_left' if (other - facing) % 4 == 3 else '_right')
    return 'straight'


def expected_state(grid, pos):
    entry = grid[pos]
    name, states = entry['name'], entry['states']
    if name in STAIRS:
        return {'id': name, 'properties': {
            'facing': ('east', 'west', 'south', 'north')[states['weirdo_direction']],
            'half': 'top' if states['upside_down_bit'] else 'bottom',
            'waterlogged': 'false', 'shape': expected_shape(grid, pos)}}
    if name == SLAB:
        return {'id': SLAB, 'properties': {'type': states['minecraft:vertical_half'], 'waterlogged': 'false'}}
    if name == LEAF:
        return {'id': LEAF, 'properties': {
            key: ('false', 'true')[states.get('bg_vampirebiome:' + key, 0)]
            for key in LEAF_DEFAULT['properties']}}
    if name == MOSS:
        return {'id': MOSS, 'properties': {'block_bit': states['bg_vampirebiome:block_bit']}}
    assert not states
    return {'id': name}


class ProfaneRuins(unittest.TestCase):
    def run_cli(self, source, output):
        return subprocess.run([sys.executable, '-B', str(TOOL), '--slice', 'profane-ruins', str(source), str(output)],
                              capture_output=True, text=True)

    def assert_converted(self, result):
        self.assertEqual((0, 'Converted 4 structures.\n', ''), (result.returncode, result.stdout, result.stderr))

    def write_fixture(self, path, good, last=None, *, missing=False, duplicate=False):
        with zipfile.ZipFile(path, 'w') as archive:
            for member in MEMBERS[:3]:
                archive.writestr('Synthetic BP' + SOURCE + member, good)
            if not missing:
                archive.writestr('Synthetic BP' + SOURCE + MEMBERS[3], good if last is None else last)
            if duplicate:
                archive.writestr('Second BP' + SOURCE + MEMBERS[3], good)
            archive.writestr('Synthetic BP' + SOURCE + 'not-selected.mcstructure', b'invalid')

    def test_archive_cli_matches_each_source_grid_and_shipped_template(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            self.assert_converted(self.run_cli(archive, output))
            self.assertEqual({RUINS / f'{rotation}.nbt' for rotation in range(1, 5)},
                             {p.relative_to(output) for p in output.rglob('*') if p.is_file()})
            for rotation, member in enumerate(MEMBERS, 1):
                with self.subTest(rotation=rotation):
                    source_name, = [n for n in source.namelist() if n.endswith(SOURCE + member)]
                    bedrock = read_nbt(source.read(source_name), '<')
                    size = SIZES[rotation - 1]
                    self.assertEqual(list(size), bedrock['size'])
                    structure = bedrock['structure']
                    self.assertEqual([], structure['entities'])
                    primary, secondary = structure['block_indices']
                    self.assertEqual([-1] * len(primary), secondary)
                    palette = structure['palette']['default']
                    self.assertEqual({}, palette['block_position_data'])
                    source_states = palette['block_palette']
                    self.assertEqual(IDS, {entry['name'] for entry in source_states})
                    cells = itertools.product(*(range(dimension) for dimension in size))
                    grid = {cell: source_states[i] for cell, i in zip(cells, primary, strict=True) if i != -1}
                    path = RUINS / f'{rotation}.nbt'
                    java = read_java(output / path)
                    self.assertEqual({'DataVersion', 'size', 'entities', 'palette', 'blocks'}, java.keys())
                    self.assertEqual((5023, list(size), []), (java['DataVersion'], java['size'], java['entities']))
                    actual = locations(java)
                    self.assertEqual(311 if rotation == 1 else 269, len(java['blocks']))
                    self.assertEqual(len(java['blocks']), len(actual))
                    self.assertEqual({pos: expected_state(grid, pos) for pos in grid}, actual)
                    self.assertNotIn((0, 0, 0), actual)
                    self.assertEqual(37 if rotation == 1 else 22, sum(
                        state.get('properties', {}).get('shape', 'straight') != 'straight' for state in actual.values()))
                    self.assertEqual({'id': 'minecraft:tuff_brick_stairs', 'properties': {
                        'facing': 'south', 'half': 'bottom', 'shape': 'outer_left', 'waterlogged': 'false'}},
                        actual[CORNERS[rotation - 1]])
                    for (x, y, z), support in zip(MOSS_CELLS[rotation - 1], (LEAF_DEFAULT, {'id': TUFF})):
                        self.assertEqual(TIP, actual[x, y, z])
                        self.assertEqual(support, actual[x, y + 1, z])
                    self.assertEqual(java, read_java(RESOURCES / path))

    def test_cli_stair_guards_precedence_and_half(self):
        # Center faces east; north-facing front and south-facing back are perpendicular.
        # South is the front guard, and also the back guard with this back facing.
        center, front, back, south = (1, 0, 1), (2, 0, 1), (0, 0, 1), (1, 0, 2)
        cells = list(itertools.product(range(3), range(1), range(3)))
        fixtures = [({front: 1, back: 2}, 'outer_left'), ({back: 2, south: 0}, 'straight'),
                    ({front: 1, south: 0}, 'straight'), ({front: 3, back: 2}, 'inner_right')]
        palette = [
            ('minecraft:tuff_brick_stairs', {'weirdo_direction': 0, 'upside_down_bit': 0}),
            ('minecraft:polished_tuff_stairs', {'weirdo_direction': 3, 'upside_down_bit': 0}),
            ('minecraft:polished_tuff_stairs', {'weirdo_direction': 2, 'upside_down_bit': 0}),
            ('minecraft:polished_tuff_stairs', {'weirdo_direction': 3, 'upside_down_bit': 1}),
        ]
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            with zipfile.ZipFile(archive, 'w') as source:
                for member, (neighbors, _) in zip(MEMBERS, fixtures):
                    indices = {center: 0, **neighbors}
                    source.writestr('Synthetic BP' + SOURCE + member, make_bedrock(
                        (3, 1, 3), [indices.get(cell, -1) for cell in cells], [-1] * len(cells), palette))
            self.assert_converted(self.run_cli(archive, output))
            for rotation, (neighbors, shape) in enumerate(fixtures, 1):
                with self.subTest(rotation=rotation):
                    placed = locations(read_java(output / RUINS / f'{rotation}.nbt'))
                    self.assertEqual({center, *neighbors}, placed.keys())
                    self.assertEqual({'id': 'minecraft:tuff_brick_stairs', 'properties': {
                        'facing': 'east', 'half': 'bottom', 'waterlogged': 'false', 'shape': shape}}, placed[center])

    def test_cli_rejects_malformed_final_save_without_writing(self):
        def block(name, states):
            return make_bedrock((1, 1, 1), [-1], [-1], [(name, states)])  # even unused entries are checked

        good = make_bedrock((1, 1, 1), [0], [-1], [(TUFF, {})])
        def invalid_state(name, states):
            return (block(name, states), f'unsupported block state: {name} {states}')

        stair = 'minecraft:tuff_brick_stairs'
        cases = [invalid_state('minecraft:air', {}), invalid_state('minecraft:blackstone', {}),
                 invalid_state(SLAB, {'minecraft:vertical_half': 'double'}),
                 invalid_state(SLAB, {'minecraft:vertical_half': 'top', 'waterlogged': 1}),
                 invalid_state(stair, {'upside_down_bit': 0, 'weirdo_direction': 4}),
                 invalid_state(stair, {'upside_down_bit': 2, 'weirdo_direction': 0}),
                 invalid_state(stair, {'weirdo_direction': 0}),
                 invalid_state(MOSS, {'bg_vampirebiome:block_bit': 'wrong'}),
                 invalid_state(LEAF, {'bg_vampirebiome:persistent_bit': 0, 'bg_vampirebiome:placed': 2}),
                 (b'', 'truncated NBT'),
                 (make_bedrock((1, 1, 1), [0], [0], [(TUFF, {})]), 'secondary block layer is not empty'),
                 (make_bedrock((1, 1, 1), [0], [-1], [(TUFF, {})], entities=[1]), 'entities are not supported'),
                 (make_bedrock((1, 1, 1), [0], [-1], [(TUFF, {})], positions=['0']),
                  'block position data is not supported'),
                 (make_bedrock((1, 1, 1), [1], [-1], [(TUFF, {})]), 'primary palette index out of range at 0: 1'),
                 (None, 'expected one source entry, found 0'), (None, 'expected one source entry, found 2')]
        for fixture, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = output / RUINS / '1.nbt'
                target.parent.mkdir(parents=True)
                target.write_bytes(b'existing')
                self.write_fixture(archive, good, fixture, missing=error.endswith('found 0'),
                                   duplicate=error.endswith('found 2'))
                result = self.run_cli(archive, output)
                self.assertEqual((1, '', f'conversion failed: ruins/1/{MEMBERS[3]}: {error}\n'),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, {p: p.read_bytes() for p in output.rglob('*') if p.is_file()})
