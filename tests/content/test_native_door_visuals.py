"""Compare the bounded door CLI's six models and six sprites with the archive."""

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
EXPORTS = ROOT / '.local/toolkit-v074/specialized/v074/export-models'
IMPORTER = ROOT / 'tools/content/generate_native_door_visuals.py'
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
FAMILIES = ('dead', 'profane', 'plasmatic')


def model_path(family, half):
    return ASSETS / f'models/block/{family}_door_{half}.json'


def snapshot(output):
    return {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}


def run_importer(output, exports=EXPORTS):
    return subprocess.run([sys.executable, '-B', str(IMPORTER), str(ARCHIVE), str(exports), str(output)],
                          cwd=ROOT, capture_output=True, text=True, check=False)


def expected_elements(geometry, transform):
    # Independent Bedrock-space oracle: absolute source points, positively
    # oriented quarter-turns, then the permutation's center-relative scale.
    bone, = [b for b in geometry['bones'] if b['name'] == 'door_closed']
    elements = []
    for cube in bone['cubes']:
        turn = tuple(cube.get('rotation', (0, 0, 0)))
        side_map = {
            (0, 0, 0): {}, (90, 0, 0): {'south': 'up'},
            (0, -90, 0): {'north': 'east'}, (0, 90, 0): {'north': 'west'},
        }[turn]

        def block_point(point):
            if turn != (0, 0, 0):
                px, py, pz = cube['pivot']
                x, y, z = point[0] - px, point[1] - py, point[2] - pz
                x, y, z = {(90, 0, 0): (x, -z, y), (0, -90, 0): (-z, y, x),
                           (0, 90, 0): (z, y, -x)}[turn]
                point = (x + px, y + py, z + pz)
            x, y, z = point
            return [round(x + 8, 9), round(8 + (y - 8) * transform['scale'][1]
                    + 16 * transform['translation'][1], 9), round(z + 8, 9)]

        a = block_point(cube['origin'])
        b = block_point([p + s for p, s in zip(cube['origin'], cube['size'], strict=True)])
        faces = {}
        for source_side, raw in cube['uv'].items():
            u, v = raw['uv']
            w, h = raw['uv_size']
            # Negative Y scale reverses vertical vertex order (including the
            # upper cap after its quarter turn); do not sort either interval.
            v0, v1 = (v + h, v) if transform['scale'][1] < 0 else (v, v + h)
            faces[side_map.get(source_side, source_side)] = {'texture': '#door', 'uv': [u, v0, u + w, v1]}
        elements.append({'from': list(map(min, zip(a, b))), 'to': list(map(max, zip(a, b))), 'faces': faces})
    return elements


@unittest.skipUnless(ARCHIVE.is_file() and EXPORTS.is_dir(), 'local Bedrock archive or v074 export directory unavailable')
class NativeDoorVisuals(unittest.TestCase):
    def assert_success(self, result):
        self.assertEqual((result.returncode, result.stdout, result.stderr),
                         (0, 'Generated 12 static door resources.\n', ''))

    def test_default_models_and_pngs_match_source_and_regenerate_deterministically(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            root = Path(directory)
            first, second = root / 'first', root / 'second'
            self.assert_success(run_importer(first))
            self.assert_success(run_importer(second))
            generated = snapshot(first)
            self.assertEqual(generated, snapshot(second))
            expected_paths = set()
            bp, = {p.split('/')[0] for p in archive.namelist() if p.split('/')[0].endswith(' BP')}
            rp, = {p.split('/')[0] for p in archive.namelist() if p.split('/')[0].endswith(' RP')}
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            for family in FAMILIES:
                block = json.loads(archive.read(f'{bp}/blocks/vb/{family}/door.json'))['minecraft:block']
                self.assertEqual(block['description']['states']['bg_vampirebiome:open_bit'][0], False)
                self.assertEqual(block['description']['states']['bg_vampirebiome:door_hinge_bit'][0], False)
                for half, mesh, material in [('bottom', 'lower', 'bottom_half'), ('top', 'upper', 'upper_half')]:
                    with self.subTest(family=family, half=half):
                        half_query = "q.block_state('bg_vampirebiome:upper_block_bit')"
                        if half == 'bottom':
                            half_query = '!' + half_query
                        condition = half_query + " && query.block_state('minecraft:cardinal_direction') == 'north'"
                        active, = [p['components'] for p in block['permutations'] if p['condition'] == condition]
                        binding = active['minecraft:geometry']
                        self.assertEqual(binding['bone_visibility']['door_closed'],
                                         "!q.block_state('bg_vampirebiome:open_bit') && !q.block_state('bg_vampirebiome:door_hinge_bit')")
                        self.assertIs(binding['bone_visibility']['null'], False)
                        geometry, = json.loads(archive.read(f'{rp}/models/blocks/bg/door_{mesh}.json'))['minecraft:geometry']
                        self.assertEqual(geometry['description']['identifier'], binding['identifier'])
                        for cube in next(b['cubes'] for b in geometry['bones'] if b['name'] == 'door_closed'):
                            self.assertEqual({uv['material_instance'] for uv in cube['uv'].values()}, {material})
                        sprite_key = active['minecraft:material_instances'][material]['texture']
                        source_png = archive.read(f"{rp}/{atlas[sprite_key]['textures']}.png")
                        name = f'{family}_door_{half}'
                        model = model_path(family, half)
                        png = ASSETS / f'textures/block/{name}.png'
                        expected_paths.update((model, png))
                        expected = expected_elements(geometry, active['minecraft:transformation'])
                        self.assertEqual([len(e['faces']) for e in expected], [5] if half == 'bottom' else [1] * 5)
                        self.assertEqual(json.loads(generated[model]), {
                            'textures': {'door': f'bg_vampirebiome:block/{name}', 'particle': '#door'},
                            'elements': expected,
                        })
                        self.assertEqual(generated[png], source_png)
                        for path in (model, png):
                            self.assertEqual(generated[path], (RESOURCES / path).read_bytes())
            self.assertEqual(set(generated), expected_paths)

    def test_existing_late_target_rejects_entire_batch_without_overwrite(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            relative = ASSETS / 'textures/block/profane_door_top.png'
            target = output / relative
            target.parent.mkdir(parents=True)
            target.write_bytes(b'leave this alone')
            result = run_importer(output)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (1, '', f'Door visual import failed: output already exists: {relative.as_posix()}\n'))
            self.assertEqual(snapshot(output), {relative: b'leave this alone'})

    def test_changed_selected_mesh_rejected_before_any_output(self):
        for mesh in ('lower', 'upper'):
            with self.subTest(mesh=mesh), tempfile.TemporaryDirectory() as directory:
                scratch = Path(directory)
                for half in ('lower', 'upper'):
                    name = f'geometry.bg_vampirebiome_door_{half}.json'
                    export = json.loads((EXPORTS / name).read_bytes())
                    if half == mesh:
                        selected, = [b for b in export['data']['bones'] if b['name'] == 'door_closed']
                        selected['cubes'][0]['faces']['north'][0] -= 1
                    (scratch / name).write_text(json.dumps(export), encoding='utf-8')
                output = scratch / 'out'
                result = run_importer(output, scratch)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (1, '', f'Door visual import failed: {mesh} export does not match archive closed bone\n'))
                self.assertFalse(output.exists())


if __name__ == '__main__':
    unittest.main()
