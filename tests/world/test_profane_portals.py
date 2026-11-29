from itertools import product
import math
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

from test_profane_ruins import LEAF, STAIRS, expected_state as expected_ruin_state
from test_structures import (
    BRANCH_FLAGS, PORTALS, PORTAL_MEMBERS as MEMBERS, PROFANE_BRANCH, RESOURCES, ROOT, TOOL,
    locations, make_bedrock, read_java, read_nbt,
)

SOURCE = '/structures/bg_vb/profane/portals/1/'
SLABS = {
    'minecraft:polished_tuff_slab': ('minecraft:polished_tuff_slab', False),
    'minecraft:tuff_brick_slab': ('minecraft:tuff_brick_slab', False),
    'minecraft:polished_tuff_double_slab': ('minecraft:polished_tuff_slab', True),
    'minecraft:tuff_brick_double_slab': ('minecraft:tuff_brick_slab', True),
}
WOOD = 'bg_vampirebiome:profane_wood'
STONE = {'minecraft:polished_tuff', 'minecraft:tuff_bricks', 'minecraft:chiseled_tuff', 'minecraft:chiseled_tuff_bricks'}


def expected_state(grid, pos):
    name, states = grid[pos]['name'], grid[pos]['states']
    if name in STAIRS or name == LEAF:
        return expected_ruin_state(grid, pos)
    if name in SLABS:
        target, double = SLABS[name]
        return {'id': target, 'properties': {'type': 'double' if double else states['minecraft:vertical_half'],
                                            'waterlogged': 'false'}}
    if name == WOOD:
        axes = {'east': 'x', 'west': 'x', 'up': 'y', 'north': 'z', 'south': 'z'}
        return {'id': name, 'properties': {'axis': axes[states['minecraft:block_face']]}}
    if name == PROFANE_BRANCH:
        return {'id': name, 'properties': {'block_face': states['minecraft:block_face'], **{
            flag: ('false', 'true')[states[f'bg_vampirebiome:{flag}']] for flag in BRANCH_FLAGS
        }}}
    if name in STONE and not states:
        return {'id': name}
    raise AssertionError(f'unexpected occupied source state: {name} {states}')


def snapshot(root):
    return {path.relative_to(root): path.read_bytes() for path in root.rglob('*') if path.is_file()}


class ProfanePortals(unittest.TestCase):
    def run_cli(self, archive, output):
        return subprocess.run([sys.executable, '-B', str(TOOL), '--slice', 'profane-portals', str(archive), str(output)],
                              capture_output=True, text=True)

    def test_archive_portals_match_saved_grids_and_preserve_previous_templates(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        paths = {PORTALS / f'{rotation}.nbt' for rotation in MEMBERS}
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            prior = {p: data for p, data in snapshot(RESOURCES).items() if p not in paths}
            self.assertEqual(172, len(prior))
            for path, data in prior.items():
                (output / path).parent.mkdir(parents=True, exist_ok=True)
                (output / path).write_bytes(data)
            result = self.run_cli(archive, output)
            self.assertEqual((0, 'Converted 4 structures.\n', ''), (result.returncode, result.stdout, result.stderr))
            actual = snapshot(output)
            self.assertEqual(prior.keys() | paths, actual.keys())
            self.assertEqual(prior, {path: actual[path] for path in prior})
            for rotation, member in MEMBERS.items():
                with self.subTest(rotation=rotation):
                    name, = [name for name in source.namelist()
                             if name.partition('/')[0].endswith(' BP') and name.endswith(SOURCE + member)]
                    bedrock = read_nbt(source.read(name), '<')
                    size, structure = bedrock['size'], bedrock['structure']
                    self.assertEqual([15, 17, 11] if rotation % 2 else [11, 17, 15], size)
                    primary, secondary = structure['block_indices']
                    self.assertEqual([-1] * math.prod(size), secondary)
                    self.assertEqual([], structure['entities'])
                    palette = structure['palette']['default']
                    self.assertEqual({}, palette['block_position_data'])
                    self.assertEqual(2466, primary.count(-1))
                    cells = product(*(range(length) for length in size))
                    grid = {pos: palette['block_palette'][index]
                            for pos, index in zip(cells, primary, strict=True) if index != -1}
                    self.assertNotIn('minecraft:air', {entry['name'] for entry in grid.values()})
                    java = read_java(output / PORTALS / f'{rotation}.nbt')
                    self.assertEqual((5023, size, []), (java['DataVersion'], java['size'], java['entities']))
                    self.assertEqual(339, len(java['blocks']))
                    self.assertEqual({pos: expected_state(grid, pos) for pos in grid}, locations(java))

    def test_invalid_portal_content_is_rejected_before_writes(self):
        block = ('minecraft:polished_tuff', {})
        good = make_bedrock((1, 1, 1), [0], [-1], [block])
        cases = (
            (make_bedrock((1, 1, 1), [0], [-1], [block, (WOOD, {'minecraft:block_face': 'invalid'})]),
             f"unsupported block state: {WOOD} {{'minecraft:block_face': 'invalid'}}"),
            (make_bedrock((1, 1, 1), [0], [0], [block]), 'secondary block layer is not empty'),
            (make_bedrock((1, 1, 1), [0], [-1], [block], entities=[1]), 'entities are not supported'),
            (make_bedrock((1, 1, 1), [0], [-1], [block], positions=['0']), 'block position data is not supported'),
        )
        for invalid, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = PORTALS / '1.nbt'
                (output / target).parent.mkdir(parents=True)
                (output / target).write_bytes(b'existing')
                with zipfile.ZipFile(archive, 'w') as source:
                    for rotation, member in MEMBERS.items():
                        source.writestr('Synthetic BP' + SOURCE + member, invalid if rotation == 4 else good)
                result = self.run_cli(archive, output)
                self.assertEqual((1, '', f'conversion failed: portals/1/{MEMBERS[4]}: {error}\n'),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, snapshot(output))


if __name__ == '__main__':
    unittest.main()
