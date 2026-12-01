"""Compare the Java door bindings with both vanilla and the source pack."""

from itertools import product
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
VANILLA = next(ROOT.glob('.gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-*/26.3/*26.3.jar'), None)
GENERATOR = ROOT / 'tools/content/generate_door_blockstates.py'
DOORS = ('dead_door', 'plasmatic_door', 'profane_door')


def read_json(path):
    return json.loads(path.read_bytes())


def selectors(document):
    return [(dict(term.split('=') for term in key.split(',')), variant)
            for key, variant in document['variants'].items()]


def variant_for(variants, state):
    variant, = [variant for terms, variant in variants if terms.items() <= state.items()]
    return variant


def java_bounds(element, yaw):
    # Java blockstate Y rotates around the center, without UV lock here.
    points = []
    for x, z in product(*zip(element['from'][::2], element['to'][::2])):
        for _ in range(yaw // 90):
            x, z = 16 - z, x
        points.append((x, z))
    return tuple(map(min, zip(*points))), tuple(map(max, zip(*points)))


def bedrock_box(box, rotation):
    # Independent source-space matrix, applied about the block center.
    a, _, b = box['origin']
    w, _, d = box['size']
    points = []
    for x, z in product((a, a + w), (b, b + d)):
        x, z = {0: (x, z), 90: (z, -x), 180: (-x, -z), 270: (-z, x)}[rotation]
        points.append((x + 8, z + 8))
    return tuple(map(min, zip(*points))), tuple(map(max, zip(*points)))


class DoorBlockstates(unittest.TestCase):
    def test_all_native_states_resolve_to_24_existing_models_without_powered_variants(self):
        for name in DOORS:
            with self.subTest(door=name):
                variants = selectors(read_json(RESOURCES / ASSETS / f'blockstates/{name}.json'))
                self.assertEqual(len(variants), 32)
                used = set()
                for terms, binding in variants:
                    self.assertEqual(set(terms), {'facing', 'half', 'hinge', 'open'})
                    self.assertTrue(binding.keys() <= {'model', 'y'})
                for facing, half, hinge, opened in product(('north', 'east', 'south', 'west'), ('lower', 'upper'),
                                                          ('left', 'right'), ('false', 'true')):
                    state = dict(facing=facing, half=half, hinge=hinge, open=opened)
                    off = variant_for(variants, dict(state, powered='false'))
                    self.assertEqual(off, variant_for(variants, dict(state, powered='true')))
                    model = off['model'].removeprefix('bg_vampirebiome:block/')
                    side = 'bottom' if half == 'lower' else 'top'
                    pose = ('_open' if opened == 'true' else '_closed') + ('_flipped' if hinge == 'left' else '')
                    self.assertEqual(model, f'{name}_{side}' + ('' if pose == '_closed' else pose))
                    self.assertTrue((RESOURCES / ASSETS / f'models/block/{model}.json').is_file())
                    used.add(model)
                self.assertEqual(len(used), 8)

    @unittest.skipUnless(ARCHIVE.is_file() and VANILLA, 'local Bedrock archive or vanilla 26.3 jar unavailable')
    def test_source_transformed_box_matches_vanilla_physical_side_for_every_pose(self):
        with ZipFile(ARCHIVE) as source, ZipFile(VANILLA) as vanilla:
            bp, = {p.split('/')[0] for p in source.namelist() if p.split('/')[0].endswith(' BP')}
            oak = json.loads(vanilla.read('assets/minecraft/blockstates/oak_door.json'))['variants']
            for name in DOORS:
                block = json.loads(source.read(f'{bp}/blocks/vb/{name.removesuffix("_door")}/door.json'))['minecraft:block']
                permutations = {p['condition']: p['components'] for p in block['permutations']}
                variants = read_json(RESOURCES / ASSETS / f'blockstates/{name}.json')['variants']
                self.assertEqual(set(oak), set(variants))
                for key, reference in oak.items():
                    with self.subTest(door=name, state=key):
                        state = dict(term.split('=') for term in key.split(','))
                        half = '!' if state['half'] == 'lower' else ''
                        facing = state['facing']
                        condition = f"{half}q.block_state('bg_vampirebiome:upper_block_bit') && query.block_state('minecraft:cardinal_direction') == '{facing}'"
                        transform = permutations[condition]['minecraft:transformation']
                        components = block['components']
                        if state['open'] == 'true':
                            negated = '!' if state['hinge'] == 'right' else ''
                            components = permutations["q.block_state('bg_vampirebiome:open_bit') && "
                                                      f"{negated}q.block_state('bg_vampirebiome:door_hinge_bit')"]
                        box = components['minecraft:collision_box']
                        self.assertEqual(components['minecraft:selection_box'], box)
                        expected = bedrock_box(box, transform.get('rotation', (0, 0, 0))[1])
                        model = reference['model']
                        while True:
                            definition = json.loads(vanilla.read(f"assets/minecraft/models/{model.split(':')[1]}.json"))
                            if 'elements' in definition:
                                break
                            model = definition['parent']
                        element, = definition['elements']
                        self.assertEqual(java_bounds(element, reference.get('y', 0)), expected)
                        actual = variants[key]
                        self.assertEqual(actual.get('y', 0), -transform.get('rotation', (0, 0, 0))[1] % 360)
                        model = read_json(RESOURCES / ASSETS / f"models/{actual['model'].split(':')[1]}.json")
                        # Upper cap offsets are source details, not collision boundaries;
                        # compare the full-height panels, then check side within 0.051 px.
                        panels = [e for e in model['elements'] if e['from'][1] == 0 and e['to'][1] == 16]
                        bounds = [java_bounds(e, actual.get('y', 0)) for e in panels]
                        for axis in (0, 1):
                            self.assertLessEqual(round(abs(min(lo[axis] for lo, _ in bounds) - expected[0][axis]), 9), 0.051)
                            self.assertLessEqual(round(abs(max(hi[axis] for _, hi in bounds) - expected[1][axis]), 9), 0.051)

    def test_cli_is_deterministic_and_writes_only_three_blockstates(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            expected = {ASSETS / f'blockstates/{name}.json' for name in DOORS}
            for _ in range(2):
                result = subprocess.run([sys.executable, '-B', str(GENERATOR), str(output)], cwd=ROOT,
                                        capture_output=True, text=True, check=False)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Generated 3 door blockstates.\n', ''))
                self.assertEqual({p.relative_to(output) for p in output.rglob('*') if p.is_file()}, expected)
                for path in expected:
                    self.assertEqual((output / path).read_bytes(), (RESOURCES / path).read_bytes())


if __name__ == '__main__':
    unittest.main()
