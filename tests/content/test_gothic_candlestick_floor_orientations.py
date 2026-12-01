"""Compare Batch 19 floor faces with the original archive, not Batch 17 models."""

from copy import deepcopy
from hashlib import sha256
from itertools import product
import json
from math import cos, radians, sin
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
PACK = 'Vampire Biomes Add-On 1.0.0'
ARCHIVE = ROOT / f'{PACK} (addon).mcaddon'
SOURCE = f'{PACK} RP/models/blocks/bg/gothic_candlesticks_floor.json'
STAGE = ROOT / '.local/toolkit-v074/specialized/v074'
REPORT = STAGE / 'export-models.stdout'
ASSETS = ROOT / 'src/gameplay/resources/assets'
NAME = 'gothic_candlestick'
FACINGS = ('north', 'east', 'south', 'west')
FACE_BOUNDS = {'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1),
               'north': (2, 0), 'south': (2, 1)}


def corners(low, high, side):
    axis, end = FACE_BOUNDS[side]
    axes = list(zip(low, high))
    axes[axis] = (axes[axis][end],)
    return product(*axes)


def bedrock_vertex(point, transform):
    # Source mesh is centered in X/Z. Apply its right-handed Y rotation,
    # then the archived world-axis translation in block units.
    x, y, z = point
    angle = radians(transform['rotation'][1])
    tx, ty, tz = transform['translation']
    return (8 + x * cos(angle) + z * sin(angle) + 16 * tx,
            y + 16 * ty,
            8 - x * sin(angle) + z * cos(angle) + 16 * tz)


def java_vertex(point, y_rotation):
    # Java blockstate quarter-turns are clockwise around the block center.
    x, y, z = point
    for _ in range(y_rotation // 90):
        x, z = 16 - z, x
    return x, y, z


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
class GothicCandlestickFloorOrientations(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with ZipFile(ARCHIVE) as archive:
            cls.source_bytes = archive.read(SOURCE)
            cls.geometry, = json.loads(cls.source_bytes)['minecraft:geometry']
            cls.block = json.loads(archive.read(f'{PACK} BP/blocks/vb/{NAME}.json'))['minecraft:block']
        cls.ground, = [b for b in cls.geometry['bones'] if b['name'] == 'ground_0']

    def load_variants(self):
        states = json.loads((ASSETS / f'bg_vampirebiome/blockstates/{NAME}.json').read_bytes())['variants']
        self.assertEqual(set(states), {f'amount={amount},facing={facing},is_lit={lit}'
                                       for amount in range(4) for facing in FACINGS for lit in ('false', 'true')})
        for facing in FACINGS:
            variant = states[f'amount=0,facing={facing},is_lit=false']
            namespace, model_path = variant['model'].split(':', 1)
            model = json.loads((ASSETS / namespace / f'models/{model_path}.json').read_bytes())
            yield facing, variant, model

    def source_transform(self, facing):
        condition = f"query.block_state('minecraft:cardinal_direction') == '{facing}'"
        transform, = [p['components']['minecraft:transformation'] for p in self.block['permutations']
                      if p['condition'] == condition]
        return transform

    def assert_floor_faces(self, facing, variant, model):
        # No UV lock, X tilt, local rotations or face-specific UV rotations in this slice.
        self.assertLessEqual(set(variant), {'model', 'y'})
        angle = variant.get('y', 0)
        self.assertIn(angle, (0, 90, 180, 270))
        transform = self.source_transform(facing)
        self.assertEqual(transform['rotation'][::2], [0, 0])
        description = self.geometry['description']
        width, height = description['texture_width'], description['texture_height']
        cubes, elements = self.ground['cubes'], model['elements']
        self.assertEqual((len(cubes), len(elements)), (6, 6))
        face_count = 0
        for index, (cube, element) in enumerate(zip(cubes, elements)):
            self.assertEqual(set(cube), {'origin', 'size', 'uv'})
            self.assertEqual(set(element), {'from', 'to', 'faces'})
            low = cube['origin']
            high = [start + size for start, size in zip(low, cube['size'])]
            visible = {side for side, face in cube['uv'].items() if all(face['uv_size'])}
            self.assertEqual(set(element['faces']), visible, f'{facing} cube {index} faces')
            for side in visible:
                label = f'{facing} cube {index} {side}'
                face = cube['uv'][side]
                u, v = face['uv']
                du, dv = face['uv_size']
                self.assertEqual(element['faces'][side], {
                    'texture': '#' + face['material_instance'],
                    'uv': [16 * u / width, 16 * v / height, 16 * (u + du) / width, 16 * (v + dv) / height],
                }, f'{label} signed UV/material')
                expected = [bedrock_vertex(p, transform) for p in corners(low, high, side)]
                actual = [java_vertex(p, angle) for p in corners(element['from'], element['to'], side)]
                for vertex, source_vertex in zip(actual, expected, strict=True):
                    for got, want in zip(vertex, source_vertex, strict=True):
                        self.assertAlmostEqual(got, want, msg=f'{label} transformed vertex')
            face_count += len(visible)
        self.assertEqual(face_count, 32)

    def test_all_four_orientations_match_archive(self):
        binding = self.block['components']['minecraft:geometry']
        self.assertEqual(binding['identifier'], self.geometry['description']['identifier'])
        self.assertEqual(binding['bone_visibility']['ground_0'],
                         "query.block_state('bg_vampirebiome:amount') == 0 && "
                         "query.block_state('minecraft:block_face') == 'up'")
        self.assertNotIn('rotation', self.ground)
        for facing, variant, model in self.load_variants():
            with self.subTest(facing=facing):
                self.assert_floor_faces(facing, variant, model)

    def test_rejects_wrong_transform_and_signed_uv(self):
        variants = {facing: (variant, model) for facing, variant, model in self.load_variants()}
        north, north_model = variants['north']
        missing_offset = deepcopy(north_model)
        offset_z = self.source_transform('north')['translation'][2] * 16
        for element in missing_offset['elements']:
            for bound in ('from', 'to'):
                element[bound][2] -= offset_z
        with self.assertRaisesRegex(AssertionError, 'transformed vertex'):
            self.assert_floor_faces('north', north, missing_offset)
        for facing in ('east', 'west'):
            with self.subTest(reversed_rotation=facing):
                variant, model = variants[facing]
                with self.assertRaisesRegex(AssertionError, 'transformed vertex'):
                    self.assert_floor_faces(facing, dict(variant, y=360 - variant['y']), model)
        model = deepcopy(north_model)
        down_uv = model['elements'][0]['faces']['down']['uv']
        down_uv[1], down_uv[3] = down_uv[3], down_uv[1]
        with self.assertRaisesRegex(AssertionError, 'signed UV/material'):
            self.assert_floor_faces('north', north, model)

    @unittest.skipUnless(REPORT.is_file(), 'local Toolkit export report unavailable')
    def test_specialized_floor_export_matches_archived_ground_bone(self):
        # The export describes local geometry only; it is not the placement oracle.
        identifier = self.geometry['description']['identifier']
        entry, = [entry for entry in json.loads(REPORT.read_bytes())['selected'] if entry['id'] == identifier]
        self.assertEqual((entry['source'], entry['entry'], entry['source_sha256']),
                         (SOURCE, 'minecraft:geometry[0]', sha256(self.source_bytes).hexdigest()))
        export = json.loads((STAGE / 'export-models' / entry['output']).read_bytes())
        ground, = [b for b in export['data']['bones'] if b['name'] == 'ground_0']
        self.assertEqual(ground['rotation'], [0, 0, 0])
        for packed, source in zip(ground['cubes'], self.ground['cubes'], strict=True):
            x, y, z = packed['origin']
            dx, dy, _ = packed['size']
            px, py, pz = ground['pivot']
            self.assertEqual([-x - px - dx, -y - py - dy, z + pz], source['origin'])
            self.assertEqual(packed['size'], source['size'])
            for side, face in source['uv'].items():
                exported_side = {'east': 'west', 'west': 'east'}.get(side, side)
                u, v = face['uv']
                du, dv = face['uv_size']
                self.assertEqual(packed['faces'][exported_side], [u, v, u + du, v + dv])
                self.assertEqual(packed['source_material_instances'][exported_side], face['material_instance'])
