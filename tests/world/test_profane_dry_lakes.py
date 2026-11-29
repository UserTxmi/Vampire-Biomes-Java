from itertools import product
import math
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

from test_structures import (
    BRANCH_FLAGS, DRY_LAKE_MEMBERS as MEMBERS, DRY_LAKES as LAKES, NATURAL_LEAF_STATE,
    PROFANE, PROFANE_BRANCH, PROFANE_LOG, RESOURCES, ROOT, SCARY, TOOL, locations,
    make_bedrock, read_java, read_nbt,
)

SOURCE = 'structures/bg_vb/profane/dry_lakes/'
GRASS = 'bg_vampirebiome:profane_grass'
STATELESS = {'minecraft:air'} | {f'bg_vampirebiome:{name}' for name in (
    'dark_mushroom', 'messy_profane_bush', 'profane_bush', 'profane_dirt', 'profane_dirt_bones',
    'profane_long_grass', 'profane_short_grass',
)}
BRANCH = {'minecraft:block_face': 'up', **{f'bg_vampirebiome:{flag}': 0 for flag in BRANCH_FLAGS}}


def expected_state(entry):
    name, states = entry['name'], entry['states']
    if name in STATELESS and not states:
        return {'id': name}
    if name == GRASS and states == {'bg_vampirebiome:placed': 0}:
        properties = {'placed': 'false'}
    elif name in (PROFANE, SCARY) and states == NATURAL_LEAF_STATE:
        properties = dict.fromkeys(('persistent_bit', 'placed', 'updated_bit'), 'false')
    elif name == PROFANE_LOG and states == {'minecraft:block_face': 'up'}:
        properties = {'axis': 'y'}
    elif name == PROFANE_BRANCH and states == BRANCH:
        properties = {'block_face': 'up', **dict.fromkeys(BRANCH_FLAGS, 'false')}
    else:
        raise AssertionError(f'unexpected occupied lake state: {name} {states}')
    return {'id': name, 'properties': properties}


def snapshot(root):
    return {p.relative_to(root): p.read_bytes() for p in root.rglob('*') if p.is_file()}


class ProfaneDryLakes(unittest.TestCase):
    def run_cli(self, archive, output):
        return subprocess.run([sys.executable, '-B', str(TOOL), '--slice', 'profane-dry-lakes', str(archive), str(output)],
                              capture_output=True, text=True)

    def write_fixture(self, archive, good, last):
        with zipfile.ZipFile(archive, 'w') as source:
            for path, member in MEMBERS.items():
                source.writestr('Synthetic BP/' + SOURCE + member, last if path == Path('9/4.nbt') else good)
            source.writestr('Synthetic BP/' + SOURCE + '10/bg_vp_lake_10_rotation_1.mcstructure', b'invalid')

    def assert_converted(self, result):
        self.assertEqual((0, 'Converted 36 structures.\n', ''), (result.returncode, result.stdout, result.stderr))

    def test_archive_dry_lakes_match_every_cell_and_preserve_previous_templates(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        paths = {LAKES / path for path in MEMBERS}
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            prior = {p: data for p, data in snapshot(RESOURCES).items() if p not in paths}
            self.assertEqual(204, len(prior))
            for path, data in prior.items():
                (output / path).parent.mkdir(parents=True, exist_ok=True)
                (output / path).write_bytes(data)
            source_names = [info for info in source.infolist()
                            if info.filename.partition('/')[0].endswith(' BP')
                            and info.filename.partition('/')[2].startswith(SOURCE)
                            and info.filename.endswith('.mcstructure')]
            self.assertCountEqual(MEMBERS.values(), [info.filename.split(SOURCE, 1)[1] for info in source_names])
            by_member = {info.filename.split(SOURCE, 1)[1]: info for info in source_names}
            self.assert_converted(self.run_cli(archive, output))
            actual = snapshot(output)
            self.assertEqual(prior.keys() | paths, actual.keys())
            self.assertEqual(prior, {path: actual[path] for path in prior})
            air_cells = 0
            for path, member in MEMBERS.items():
                with self.subTest(member=member):
                    source_root = read_nbt(source.read(by_member[member]), '<')
                    size, structure = source_root['size'], source_root['structure']
                    primary, secondary = structure['block_indices']
                    self.assertEqual([], structure['entities'])
                    self.assertEqual([-1] * math.prod(size), secondary)
                    self.assertNotIn(-1, primary)
                    palette = structure['palette']['default']
                    self.assertEqual({}, palette['block_position_data'])
                    cells = product(*(range(length) for length in size))
                    grid = {pos: expected_state(palette['block_palette'][index])
                            for pos, index in zip(cells, primary, strict=True)}
                    air_cells += sum(state['id'] == 'minecraft:air' for state in grid.values())
                    java = read_java(output / LAKES / path)
                    self.assertEqual((5023, size, []), (java['DataVersion'], java['size'], java['entities']))
                    self.assertEqual(math.prod(size), len(java['blocks']))
                    self.assertEqual(grid, locations(java))
            self.assertGreater(air_cells, 0)

    def test_explicit_air_is_emitted_but_an_omitted_cell_is_not(self):
        fixture = make_bedrock((1, 1, 3), [0, -1, 1], [-1] * 3,
                               [('minecraft:air', {}), (GRASS, {'bg_vampirebiome:placed': 0})])
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            self.write_fixture(archive, fixture, fixture)
            self.assert_converted(self.run_cli(archive, output))
            self.assertEqual({LAKES / path for path in MEMBERS}, snapshot(output).keys())
            for path in MEMBERS:
                with self.subTest(path=path):
                    java = read_java(output / LAKES / path)
                    self.assertEqual(2, len(java['blocks']))
                    self.assertEqual({(0, 0, 0): {'id': 'minecraft:air'},
                                      (0, 0, 2): {'id': GRASS, 'properties': {'placed': 'false'}}}, locations(java))

    def test_invalid_dry_lake_content_is_rejected_before_writes(self):
        air = ('minecraft:air', {})
        good = make_bedrock((1, 1, 1), [0], [-1], [air])
        invalid_grass = {'bg_vampirebiome:placed': 2}
        cases = (
            (make_bedrock((1, 1, 1), [0], [-1], [air, (GRASS, invalid_grass)]),
             f'unsupported block state: {GRASS} {invalid_grass}'),
            (make_bedrock((1, 1, 1), [0], [0], [air]), 'secondary block layer is not empty'),
        )
        for invalid, error in cases:
            with self.subTest(error=error), tempfile.TemporaryDirectory() as temp:
                archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
                target = LAKES / '1/1.nbt'
                (output / target).parent.mkdir(parents=True)
                (output / target).write_bytes(b'existing')
                self.write_fixture(archive, good, invalid)
                result = self.run_cli(archive, output)
                member = MEMBERS[Path('9/4.nbt')]
                self.assertEqual((1, '', f'conversion failed: dry_lakes/{member}: {error}\n'),
                                 (result.returncode, result.stdout, result.stderr))
                self.assertEqual({target: b'existing'}, snapshot(output))


if __name__ == '__main__':
    unittest.main()
