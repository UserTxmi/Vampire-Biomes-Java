from itertools import product
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

from test_structures import (
    ALL_FALLEN_LOG_KEYS, DEAD_TREE_MEMBERS, DEAD_TREES, DRY_LAKE_MEMBERS, DRY_LAKES, FALLEN_LOGS, PORTALS, PORTAL_MEMBERS, PROFANE, RESOURCES, ROOT, SCARY, TOOL,
    TREE_MEMBERS, TREES,
    locations, make_bedrock, read_java, read_nbt,
)

BUSHES = Path('data/bg_vampirebiome/structure/profane/bushes')
SOURCE = '/structures/bg_vb/profane/bushes/'
MEMBERS = {
    Path(f'{variant}/{rotation}.nbt'): f'{variant}/bg_vp_lf_{variant}_rotation_{rotation}.mcstructure'
    for variant in range(1, 4)
    for rotation in range(1, 5)
}
SOURCE_STATE = {'bg_vampirebiome:persistent_bit': 0, 'bg_vampirebiome:placed': 0}
JAVA_STATE = {'id': PROFANE, 'properties': dict.fromkeys(('persistent_bit', 'placed', 'updated_bit'), 'false')}


def snapshot(root):
    return {path.relative_to(root): path.read_bytes() for path in root.rglob('*') if path.is_file()}


class ProfaneBushes(unittest.TestCase):
    def run_cli(self, source, output):
        return subprocess.run([sys.executable, '-B', str(TOOL), '--slice', 'profane-bushes', str(source), str(output)],
                              capture_output=True, text=True)

    def write_fixture(self, archive, invalid_last=False):
        with zipfile.ZipFile(archive, 'w') as source:
            for index, member in enumerate(MEMBERS.values()):
                palette = [(PROFANE, SOURCE_STATE)]
                if invalid_last and index == len(MEMBERS) - 1:
                    palette.append((SCARY, SOURCE_STATE))  # Unused entries are validated too.
                fixture = make_bedrock((2, 2, 3), [0 if n == index else -1 for n in range(12)], [-1] * 12, palette)
                source.writestr('Synthetic BP' + SOURCE + member, fixture)

    def test_explicit_slice_converts_only_bushes_and_preserves_previous_templates(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            self.write_fixture(archive)
            originals = {p: data for p, data in snapshot(RESOURCES).items() if not p.is_relative_to(BUSHES)}
            fallen_logs = {path for path in originals if path.is_relative_to(FALLEN_LOGS)}
            self.assertEqual({FALLEN_LOGS / f'{variant}/{rotation}.nbt'
                              for variant, rotation in ALL_FALLEN_LOG_KEYS},
                             fallen_logs)
            trees = {path for path in originals if path.is_relative_to(TREES)}
            self.assertEqual({TREES / path for path in TREE_MEMBERS}, trees)
            portals = {path for path in originals if path.is_relative_to(PORTALS.parent)}
            self.assertEqual({PORTALS / f'{rotation}.nbt' for rotation in PORTAL_MEMBERS}, portals)
            dead_trees = {path for path in originals if path.is_relative_to(DEAD_TREES)}
            self.assertEqual({DEAD_TREES / f'{v}/{r}.nbt' for v, r in DEAD_TREE_MEMBERS}, dead_trees)
            dry_lakes = {path for path in originals if path.is_relative_to(DRY_LAKES)}
            self.assertEqual({DRY_LAKES / path for path in DRY_LAKE_MEMBERS}, dry_lakes)
            self.assertEqual(84, len(originals.keys() - fallen_logs - trees - portals - dead_trees - dry_lakes))
            for path, data in originals.items():
                target = output / path
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(data)

            result = self.run_cli(archive, output)
            self.assertEqual((0, 'Converted 12 structures.\n', ''), (result.returncode, result.stdout, result.stderr))
            after = snapshot(output)
            self.assertEqual(set(originals) | {BUSHES / path for path in MEMBERS}, after.keys())
            self.assertEqual(originals, {path: after[path] for path in originals})
            for path, pos in zip(MEMBERS, product(range(2), range(2), range(3)), strict=True):
                with self.subTest(path=path):
                    self.assertEqual({pos: JAVA_STATE}, locations(read_java(output / BUSHES / path)))

    def test_unsupported_final_palette_leaves_output_unchanged(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, output = Path(temp) / 'source.zip', Path(temp) / 'resources'
            self.write_fixture(archive, invalid_last=True)
            existing = BUSHES / '1/1.nbt'
            target = output / existing
            target.parent.mkdir(parents=True)
            target.write_bytes(b'existing')

            result = self.run_cli(archive, output)
            error = f'conversion failed: bushes/{MEMBERS[Path("3/4.nbt")]}: unsupported block state: {SCARY} {SOURCE_STATE}\n'
            self.assertEqual((1, '', error, {existing: b'existing'}),
                             (result.returncode, result.stdout, result.stderr, snapshot(output)))

    def test_archive_cli_matches_all_saved_grids_and_shipped_templates(self):
        archive = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
        if not archive.is_file():
            self.skipTest('local source archive not present')
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(archive) as source:
            output = Path(temp)
            result = self.run_cli(archive, output)
            self.assertEqual((0, 'Converted 12 structures.\n', ''), (result.returncode, result.stdout, result.stderr))
            self.assertEqual({BUSHES / path for path in MEMBERS}, snapshot(output).keys())
            names = [name for name in source.namelist() if SOURCE in name and name.endswith('.mcstructure')]
            self.assertCountEqual(MEMBERS.values(), [name.split(SOURCE, 1)[1] for name in names])
            for path, member in MEMBERS.items():
                with self.subTest(path=path):
                    name, = [name for name in names if name.endswith(SOURCE + member)]
                    bedrock = read_nbt(source.read(name), '<')
                    size, structure = bedrock['size'], bedrock['structure']
                    primary, secondary = structure['block_indices']
                    palette = structure['palette']['default']
                    self.assertEqual([], structure['entities'])
                    self.assertEqual([-1] * len(primary), secondary)
                    self.assertEqual({}, palette['block_position_data'])
                    self.assertEqual([(PROFANE, SOURCE_STATE)],
                                     [(entry['name'], entry['states']) for entry in palette['block_palette']])
                    self.assertEqual({-1, 0}, set(primary))
                    cells = product(*(range(dimension) for dimension in size))
                    grid = {pos: JAVA_STATE for pos, index in zip(cells, primary, strict=True) if index == 0}
                    java = read_java(output / BUSHES / path)
                    self.assertEqual({'DataVersion', 'size', 'entities', 'palette', 'blocks'}, java.keys())
                    self.assertEqual((5023, size, [], [JAVA_STATE]),
                                     (java['DataVersion'], java['size'], java['entities'], java['palette']))
                    self.assertEqual(len(grid), len(java['blocks']))
                    self.assertEqual(grid, locations(java))
                    self.assertEqual(java, read_java(RESOURCES / BUSHES / path))


if __name__ == '__main__':
    unittest.main()
