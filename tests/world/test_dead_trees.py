from itertools import product
import math
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

from test_structures import (
    BRANCH_FLAGS, DEAD_TREE_MEMBERS, DEAD_TREES as TREES, RESOURCES, ROOT, TOOL,
    locations, make_bedrock, read_java, read_nbt,
)

SOURCE = 'structures/bg_vb/dead/trees/'
LEAF = 'bg_vampirebiome:dead_leaves'
LOG = 'bg_vampirebiome:dead_log'
BRANCH = 'bg_vampirebiome:dead_branch'
FLOWER = 'bg_vampirebiome:dead_side_flower'
MOSS = 'bg_vampirebiome:dead_hanging_moss'
SOURCE_LEAF = {'bg_vampirebiome:persistent_bit': 0, 'bg_vampirebiome:placed': 0}


def snapshot(root):
    return {p.relative_to(root): p.read_bytes() for p in root.rglob('*') if p.is_file()}


def expected_state(entry):
    name, state = entry['name'], entry['states']
    if name == LEAF:
        if state != SOURCE_LEAF:
            raise AssertionError(f'unexpected saved leaf flags: {state}')
        properties = dict.fromkeys(('persistent_bit', 'placed', 'updated_bit'), 'false')
    elif name == LOG:
        axes = {'up': 'y', 'down': 'y', 'west': 'x', 'east': 'x', 'north': 'z', 'south': 'z'}
        properties = {'axis': axes[state['minecraft:block_face']]}
    elif name == BRANCH:
        properties = {'block_face': state['minecraft:block_face'], **{
            flag: ('false', 'true')[state[f'bg_vampirebiome:{flag}']] for flag in BRANCH_FLAGS
        }}
    elif name == FLOWER:
        face = state['minecraft:block_face']
        if face not in ('north', 'south', 'east', 'west'):
            raise AssertionError(f'unexpected side-flower face: {face}')
        properties = {'block_face': face}
    elif name == MOSS:
        properties = {'block_bit': state['bg_vampirebiome:block_bit']}
    else:
        raise AssertionError(f'unexpected occupied block: {name} {state}')
    return {'id': name, 'properties': properties}


class DeadTrees(unittest.TestCase):
    def run_cli(self, archive, output):
        return subprocess.run([sys.executable, '-B', str(TOOL), '--slice', 'dead-trees', str(archive), str(output)],
                              capture_output=True, text=True)

    def source_members(self, source):
        members = {}
        for info in source.infolist():
            pack, _, name = info.filename.partition('/')
            if not (pack.endswith(' BP') and name.startswith(SOURCE) and name.endswith('.mcstructure')):
                continue
            member = name[len(SOURCE):]
            self.assertNotIn(member, members, name)
            members[member] = info
        self.assertEqual(set(DEAD_TREE_MEMBERS.values()), members.keys())
        return {key: members[member] for key, member in DEAD_TREE_MEMBERS.items()}

    def test_archive_dead_trees_match_all_grids_and_preserve_previous_templates(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            members = self.source_members(source)
            paths = {TREES / f'{variant}/{rotation}.nbt' for variant, rotation in DEAD_TREE_MEMBERS}
            prior = {p: data for p, data in snapshot(RESOURCES).items() if p not in paths}
            self.assertEqual(176, len(prior))
            for path, data in prior.items():
                (output / path).parent.mkdir(parents=True, exist_ok=True)
                (output / path).write_bytes(data)
            result = self.run_cli(archive, output)
            self.assertEqual((0, 'Converted 28 structures.\n', ''), (result.returncode, result.stdout, result.stderr))
            after = snapshot(output)
            self.assertEqual(prior.keys() | paths, after.keys())
            self.assertEqual(prior, {p: after[p] for p in prior})
            for (variant, rotation), member in members.items():
                with self.subTest(member=member.filename):
                    root = read_nbt(source.read(member), '<')
                    size, structure = root['size'], root['structure']
                    primary, secondary = structure['block_indices']
                    self.assertEqual([], structure['entities'])
                    self.assertEqual([-1] * math.prod(size), secondary)
                    self.assertIn(-1, primary)
                    palette = structure['palette']['default']
                    self.assertEqual({}, palette['block_position_data'])
                    cells = product(*(range(n) for n in size))
                    grid = {cell: expected_state(palette['block_palette'][index])
                            for cell, index in zip(cells, primary, strict=True) if index != -1}
                    java = read_java(output / TREES / f'{variant}/{rotation}.nbt')
                    self.assertEqual((5023, size, []), (java['DataVersion'], java['size'], java['entities']))
                    self.assertEqual(len(grid), len(java['blocks']))
                    self.assertEqual(grid, locations(java))  # Not even explicit air may fill omitted cells.

    def test_invalid_dead_tree_content_is_rejected_before_writes(self):
        flower = (FLOWER, {'minecraft:block_face': 'north'})
        good = make_bedrock((1, 1, 1), [0], [-1], [flower])
        cases = (
            (make_bedrock((1, 1, 1), [0], [-1], [flower, (FLOWER, {'minecraft:block_face': 'up'})]),
             f"unsupported block state: {FLOWER} {{'minecraft:block_face': 'up'}}"),
            (make_bedrock((1, 1, 1), [0], [0], [flower]), 'secondary block layer is not empty'),
        )
        for invalid, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = TREES / '1/1.nbt'
                (output / target).parent.mkdir(parents=True)
                (output / target).write_bytes(b'existing')
                with zipfile.ZipFile(archive, 'w') as source:
                    for key, member in DEAD_TREE_MEMBERS.items():
                        source.writestr('Synthetic BP/' + SOURCE + member, invalid if key == (7, 4) else good)
                member = DEAD_TREE_MEMBERS[7, 4]
                result = self.run_cli(archive, output)
                self.assertEqual((1, '', f'conversion failed: trees/{member}: {error}\n'),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, snapshot(output))


if __name__ == '__main__':
    unittest.main()
