"""Archive-backed tests for native trapdoor visual states."""

import json
import math
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
SCRIPT = ROOT / 'tools/content/generate_trapdoor_visuals.py'
RESOURCES = ROOT / 'src/gameplay/resources'
NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
FAMILIES = ('dead', 'profane', 'plasmatic')


def run(output, archive=ARCHIVE):
    p = subprocess.run([sys.executable, '-B', str(SCRIPT), str(archive), str(output)],
                       cwd=ROOT, capture_output=True, text=True)
    return p.returncode, p.stdout, p.stderr


def snapshot(root):
    return {p.relative_to(root): p.read_bytes() for p in root.rglob('*') if p.is_file()}


# Java FaceInfo corner order (vertex 0 through 3); 0=min, 1=max.
CORNERS = {
    'down': ('001', '000', '100', '101'), 'up': ('010', '011', '111', '110'),
    'north': ('110', '100', '000', '010'), 'south': ('011', '001', '101', '111'),
    'west': ('010', '000', '001', '011'), 'east': ('111', '101', '100', '110'),
}
OPPOSITE = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}
OPEN_BOUNDS = {'north': (2, 13, 16), 'south': (2, 0, 3), 'east': (0, 0, 3), 'west': (0, 13, 16)}


def transform(point, rotation):
    point = [value - 8 for value in point]
    for a, b, angle in zip((1, 2, 0), (2, 0, 1), rotation, strict=True):
        cosine, sine = round(math.cos(math.radians(angle))), round(math.sin(math.radians(angle)))
        point[a], point[b] = point[a] * cosine - point[b] * sine, point[a] * sine + point[b] * cosine
    return tuple(value + 8 for value in point)


def directed_faces(element, rotation):
    result = set()
    for side, face in element['faces'].items():
        u0, v0, u1, v1 = face['uv']
        uv = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
        vertices = [transform([element['to' if bit == '1' else 'from'][axis]
                               for axis, bit in enumerate(corner)], rotation) for corner in CORNERS[side]]
        corners = tuple((p, uv[(i + face.get('rotation', 0) // 90) % 4]) for i, p in enumerate(vertices))
        # Ignore the starting corner, but preserve winding and the UV attached to each point.
        result.add(min(corners[i:] + corners[:i] for i in range(4)))
    return result


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
class TrapdoorVisuals(unittest.TestCase):
    def test_canonical_models_and_sprites_are_deterministic(self):
        with TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            a, b = (Path(directory) / name for name in ('a', 'b'))
            for out in (a, b):
                self.assertEqual(run(out), (0, 'Generated 18 static trapdoor resources.\n', ''))
            generated = snapshot(a)
            self.assertEqual(generated, snapshot(b))
            bp, = {n.split('/')[0] for n in archive.namelist() if ' BP/' in n}
            rp, = {n.split('/')[0] for n in archive.namelist() if ' RP/' in n}
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            condition = ("q.block_state('minecraft:vertical_half') == 'bottom' && "
                         "q.block_state('minecraft:cardinal_direction') == 'north' && "
                         "!q.block_state('bg_vampirebiome:open')")
            expected = set()
            for family in FAMILIES:
                with self.subTest(family=family):
                    name = f'{family}_trapdoor'
                    block = json.loads(archive.read(f'{bp}/blocks/vb/{family}/trapdoor.json'))['minecraft:block']
                    active, = [p['components'] for p in block['permutations'] if p['condition'] == condition]
                    self.assertEqual(active['minecraft:transformation'], {'rotation': [0, 0, 0]})
                    comps = block['components']
                    geom, = json.loads(archive.read(f'{rp}/models/blocks/bg/trapdoor.json'))['minecraft:geometry']
                    self.assertEqual(comps['minecraft:geometry'], geom['description']['identifier'])
                    cube, = geom['bones'][0]['cubes']
                    self.assertEqual((cube['origin'], cube['size']), ([-8, 0, -8], [16, 3, 16]))
                    faces = {}
                    for side, face in cube['uv'].items():
                        u, v = face['uv']
                        du, dv = face['uv_size']
                        faces[side] = {'texture': '#trapdoor', 'uv': [u, v, u + du, v + dv]}
                    model = ASSETS / f'models/block/{name}_bottom.json'
                    png = ASSETS / f'textures/block/{name}.png'
                    self.assertEqual(json.loads(generated[model]), {
                        'textures': {'trapdoor': f'{NS}:block/{name}', 'particle': '#trapdoor'},
                        'elements': [{'from': [0, 0, 0], 'to': [16, 3, 16], 'faces': faces}],
                    })
                    sprite = atlas[comps['minecraft:material_instances']['*']['texture']]['textures']
                    self.assertEqual(generated[png], archive.read(f'{rp}/{sprite}.png'))
                    for path in (model, png):
                        self.assertEqual(generated[path], (RESOURCES / path).read_bytes())
                        expected.add(path)
                    bindings = ASSETS / f'blockstates/{name}.json'
                    variants = json.loads(generated[bindings])['variants']
                    self.assertEqual(len(variants), 16)
                    expected.add(bindings)
                    self.assertEqual(generated[bindings], (RESOURCES / bindings).read_bytes())
                    referenced = set()
                    for perm in block['permutations']:
                        half, facing = [part.split("'")[3] for part in perm['condition'].split(' && ')[:2]]
                        opened = '!' not in perm['condition']
                        java_facing = OPPOSITE[facing]
                        key = f'facing={java_facing},half={half},open={str(opened).lower()}'
                        binding = variants[key]
                        path = ASSETS / f'models/{binding["model"].split(":")[1]}.json'
                        referenced.add(path)
                        candidate = json.loads(generated[path])
                        self.assertEqual(candidate['textures']['trapdoor'], f'{NS}:block/{name}')
                        element, = candidate['elements']
                        self.assertEqual(len(element['faces']), 6)
                        rotation = [0, -binding.get('y', 0), 0]
                        actual = directed_faces(element, rotation)
                        source_rot = perm['components']['minecraft:transformation']['rotation']
                        canonical = {'from': [0, 0, 0], 'to': [16, 3, 16], 'faces': faces}
                        self.assertEqual(actual, directed_faces(canonical, source_rot), key)
                        points = {point for face in actual for point, _ in face}
                        axis, low, high = OPEN_BOUNDS[java_facing] if opened else (1, 13, 16) if half == 'top' else (1, 0, 3)
                        self.assertEqual({point[axis] for point in points}, {low, high}, key)
                    self.assertEqual(len(referenced), 4)
                    for path in referenced:
                        self.assertEqual(generated[path], (RESOURCES / path).read_bytes())
                    expected.update(referenced)
            self.assertEqual(set(generated), expected)

    def test_existing_target_rejects_entire_batch(self):
        with TemporaryDirectory() as directory:
            output = Path(directory)
            relative = ASSETS / 'textures/block/profane_trapdoor.png'
            target = output / relative
            target.parent.mkdir(parents=True)
            target.write_bytes(b'keep')
            self.assertEqual(run(output), (1, '', f'Trapdoor import failed: output already exists: {relative.as_posix()}\n'))
            self.assertEqual(snapshot(output), {relative: b'keep'})

    def test_changed_canonical_transform_rejected_without_outputs(self):
        self.assert_rejected_transform(8, [0, 90, 0], 'unexpected profane closed-bottom north visual')

    def test_invalid_open_pose_rejected_without_outputs(self):
        for malformed in ([0, 0, 45], [0, 0, 0]):
            with self.subTest(rotation=malformed):
                self.assert_rejected_transform(4, malformed, 'unexpected profane top north open visual')

    def assert_rejected_transform(self, index, rotation, error):
        with TemporaryDirectory() as directory, ZipFile(ARCHIVE) as original:
            root = Path(directory)
            archive = root / 'changed.mcaddon'
            target, = [p for p in original.namelist() if p.endswith('/blocks/vb/profane/trapdoor.json')]
            with ZipFile(archive, 'x') as copy:
                for member in original.namelist():
                    raw = original.read(member)
                    if member == target:
                        block = json.loads(raw)
                        components = block['minecraft:block']['permutations'][index]['components']
                        components['minecraft:transformation']['rotation'] = rotation
                        raw = json.dumps(block).encode()
                    copy.writestr(member, raw)
            out = root / 'out'
            self.assertEqual(run(out, archive), (1, '', f'Trapdoor import failed: {error}\n'))
            self.assertFalse(out.exists())
