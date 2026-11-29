import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
MODEL = ROOT / 'src/gameplay/resources/assets/bg_vampirebiome/models/entity/vampire_hunter.json'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
ZERO = [0, 0, 0]


def relative(point, origin):
    return [round(value - offset, 6) for value, offset in zip(point, origin, strict=True)]


class VampireHunterGeometry(unittest.TestCase):
    def test_packaged_geometry_keeps_source_structure(self):
        model = json.loads(MODEL.read_text(encoding='utf-8'))
        self.assertEqual(model['texture_size'], [128, 128])
        bones = model['bones']
        self.assertEqual(len(bones), 26)
        seen = set()
        cubes = []
        roots = []
        for bone in bones:
            self.assertNotIn(bone['name'], seen)
            if bone['parent'] is None:
                roots.append(bone['name'])
            else:
                self.assertIn(bone['parent'], seen)
            seen.add(bone['name'])
            cubes.extend(bone['cubes'])
        self.assertEqual(roots, ['root'])
        self.assertEqual(len(cubes), 64)
        self.assertEqual(sum(len(cube['faces']) for cube in cubes), 320)
        self.assertEqual(sum(0 in cube['size'] for cube in cubes), 10)
        self.assertEqual(sum(bone['rotation'] != ZERO for bone in bones), 2)
        self.assertEqual(sum(cube['rotation'] != ZERO for cube in cubes), 19)
        self.assertEqual(sum(cube['inflate'] != 0 for cube in cubes), 6)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_every_geometry_field_matches_the_active_source_model(self):
        model = json.loads(MODEL.read_text(encoding='utf-8'))
        with ZipFile(ARCHIVE) as archive:
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}

            def read(path):
                return json.loads(archive.read(f'{rp}/{path}').decode('utf-8-sig'))

            client = read('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']
            controller_id, = client['render_controllers']
            controller = read('render_controllers/vb/vampire_hunter.json')['render_controllers'][controller_id]
            self.assertEqual(controller['geometry'], 'Array.geo[query.skin_id]')
            geometry_slot, = controller['arrays']['geometries']['Array.geo']
            identifier = client['geometry'][geometry_slot.removeprefix('Geometry.')]
            source, = (geometry for geometry in read('models/entity/bg/vampire_hunter.json')['minecraft:geometry']
                       if geometry['description']['identifier'] == identifier)

        # Parent-local bone pivots and bone-local cube coordinates, in source Y-up model units.
        # The future renderer converts the basis when baking; UV endpoints stay in atlas pixels.
        pivots = {bone['name']: bone['pivot'] for bone in source['bones']}
        expected = []
        for bone in source['bones']:
            parent = bone.get('parent')
            pivot = bone['pivot']
            cubes = []
            for cube in bone.get('cubes', []):
                faces = {}
                for direction, uv in cube['uv'].items():
                    u, v = uv['uv']
                    du, dv = uv['uv_size']
                    faces[direction] = [u, v, u + du, v + dv]
                cubes.append({'origin': relative(cube['origin'], pivot), 'size': cube['size'],
                              'pivot': relative(cube['pivot'], pivot) if 'pivot' in cube else ZERO,
                              'rotation': cube.get('rotation', ZERO), 'inflate': cube.get('inflate', 0),
                              'faces': faces})
            expected.append({'name': bone['name'], 'parent': parent,
                             'pivot': relative(pivot, pivots[parent]) if parent is not None else pivot,
                             'rotation': bone.get('rotation', ZERO),
                             'locators': {name: relative(point, pivot) for name, point in bone.get('locators', {}).items()},
                             'cubes': cubes})
        description = source['description']
        self.assertEqual(model, {'texture_size': [description['texture_width'], description['texture_height']],
                                 'bones': expected})


if __name__ == '__main__':
    unittest.main()
