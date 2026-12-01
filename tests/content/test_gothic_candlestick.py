"""Static Gothic Candlestick floor model and public importer checks."""

import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / NAME for p in (ROOT, *ROOT.parents) if (p / NAME).is_file()), ROOT / NAME)
STAGE = ROOT / '.local/toolkit-v074/specialized/v074'
GEOMETRY = 'geometry.bg_vampirebiome_gothic_candlestick_floor'
EXPORT = STAGE / 'export-models' / f'{GEOMETRY}.json'
WALL_EXPORT = EXPORT.with_name(EXPORT.name.replace('_floor', '_wall'))
MESHES = {'floor': ('ground_0', 'ground_1', 'ground_2', 'ground_3'), 'wall': ('wall_0', 'wall_1', 'wall_2')}
MODELS = {name: Path(f'assets/bg_vampirebiome/models/block/gothic_candlestick_{name}.json')
          for names in MESHES.values() for name in names}
IMPORTER = ROOT / 'tools/content/generate_gothic_candlestick.py'
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
MODEL = ASSETS / 'models/block/gothic_candlestick_ground_0.json'
PNG = ASSETS / 'textures/block/gothic_candlestick.png'
RP = 'Vampire Biomes Add-On 1.0.0 RP'
BP = 'Vampire Biomes Add-On 1.0.0 BP'
SOURCE = f'{RP}/models/blocks/bg/gothic_candlesticks_floor.json'


def invoke(export, output, *args):
    result = subprocess.run([sys.executable, '-B', str(IMPORTER), str(ARCHIVE), str(export), str(output), *map(str, args)],
                            cwd=ROOT, capture_output=True, text=True, check=False)
    return result.returncode, result.stdout, result.stderr


def snapshot(root):
    return {p.relative_to(root): (p.read_bytes(), p.stat().st_mtime_ns)
            for p in root.rglob('*') if p.is_file()}


class GothicCandlestick(unittest.TestCase):
    def test_exact_sprite(self):
        png = (RESOURCES / PNG).read_bytes()
        self.assertEqual(png[16:24].hex(), '0000002000000020')
        self.assertEqual(hashlib.sha256(png).hexdigest(),
                         '843a945a5af19bc8f1356558f7894cb82ec57515aa065fa9b2ad705c344e20d3')

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_static_model_matches_visible_bone_and_materials(self):
        with ZipFile(ARCHIVE) as z:
            block = json.loads(z.read(f'{BP}/blocks/vb/gothic_candlestick.json'))['minecraft:block']
            original, = json.loads(z.read(SOURCE))['minecraft:geometry']
            atlas = json.loads(z.read(f'{RP}/textures/terrain_texture.json'))['texture_data']
            components = block['components']
            binding = components['minecraft:geometry']
            self.assertEqual(binding['identifier'], GEOMETRY)
            self.assertEqual(binding['bone_visibility']['ground_0'],
                             "query.block_state('bg_vampirebiome:amount') == 0 && query.block_state('minecraft:block_face') == 'up'")
            materials = components['minecraft:material_instances']
            for label in ('pedestal', 'candle'):
                self.assertFalse(materials[label]['ambient_occlusion'])
                self.assertEqual(materials[label]['render_method'], 'alpha_test_single_sided')
                sprite = atlas[materials[label]['texture']]['textures']
                self.assertEqual((RESOURCES / PNG).read_bytes(), z.read(f'{RP}/{sprite}.png'))
        ground = next(b for b in original['bones'] if b['name'] == 'ground_0')
        self.assertEqual(ground['pivot'], [0, 1, 0])
        elements = []
        for cube in ground['cubes']:
            x, y, z = cube['origin']
            dx, dy, dz = cube['size']
            faces = {}
            for side, face in cube['uv'].items():
                u, v = face['uv']
                du, dv = face['uv_size']
                if du and dv:
                    faces[side] = {'texture': '#' + face['material_instance'],
                                   'uv': [u / 2, v / 2, (u + du) / 2, (v + dv) / 2]}
            elements.append({'from': [x + 8, y, z + 8], 'to': [x + dx + 8, y + dy, z + dz + 8], 'faces': faces})
        self.assertEqual(len(elements), 6)
        self.assertEqual(sum(len(e['faces']) for e in elements), 32)
        self.assertEqual(set(elements[2]['faces']), {'north', 'south'})
        self.assertEqual(json.loads((RESOURCES / MODEL).read_bytes()), {
            'ambientocclusion': False,
            'textures': {'candle': 'bg_vampirebiome:block/gothic_candlestick',
                         'pedestal': 'bg_vampirebiome:block/gothic_candlestick', 'particle': '#pedestal'},
            'elements': elements,
        })

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local Bedrock archive or Toolkit export unavailable')
    def test_regenerates_only_model_and_sprite_twice(self):
        report = json.loads((STAGE / 'export-models.stdout').read_bytes())
        entry = next(e for e in report['selected'] if e['id'] == GEOMETRY)
        self.assertEqual((entry['source'], entry['entry'], entry['output']), (SOURCE, 'minecraft:geometry[0]', EXPORT.name))
        with ZipFile(ARCHIVE) as archive:
            self.assertEqual(entry['source_sha256'], hashlib.sha256(archive.read(SOURCE)).hexdigest())
        with tempfile.TemporaryDirectory() as directory:
            for name in ('first', 'second'):
                output = Path(directory) / name
                self.assertEqual(invoke(EXPORT, output), (0, 'Imported 2 static Gothic Candlestick resources.\n', ''))
                generated = snapshot(output)
                self.assertEqual(set(generated), {MODEL, PNG})
                for path, (payload, _) in generated.items():
                    self.assertEqual(payload, (RESOURCES / path).read_bytes(), path)

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local Bedrock archive or Toolkit export unavailable')
    def test_rejects_corrupt_intermediate_without_writes(self):
        with tempfile.TemporaryDirectory() as directory:
            scratch = Path(directory)
            invalid = scratch / EXPORT.name
            output = scratch / 'resources'
            for path in (MODEL, PNG):
                target = output / path
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(str(path).encode())
            before = snapshot(output)
            for field in ('origin', 'uv', 'material', 'boolean_pivot'):
                with self.subTest(field=field):
                    export = json.loads(EXPORT.read_bytes())
                    bone = export['data']['bones'][0]
                    cube = bone['cubes'][0]
                    if field == 'origin':
                        cube['origin'][1] += 1
                    elif field == 'uv':
                        cube['faces']['east'][0] += 1
                    elif field == 'material':
                        cube['source_material_instances']['east'] = 'candle'
                    else:
                        bone['pivot'][0] = False
                    invalid.write_text(json.dumps(export), encoding='utf-8')
                    self.assertEqual(invoke(invalid, output), (
                        1, '', 'Gothic Candlestick import failed: Toolkit export does not match original floor geometry\n',
                    ))
                    self.assertEqual(snapshot(output), before)
                    absent = scratch / 'absent'
                    self.assertEqual(invoke(invalid, absent)[0], 1)
                    self.assertFalse(absent.exists())


    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_all_state_local_models_match_source(self):
        counts = [(6, 32), (10, 44), (13, 58), (18, 76), (6, 32), (11, 50), (13, 58)]
        with ZipFile(ARCHIVE) as archive:
            block = json.loads(archive.read(f'{BP}/blocks/vb/gothic_candlestick.json'))['minecraft:block']
            self.assertEqual(block['description']['states'], {'bg_vampirebiome:amount': [0, 1, 2, 3],
                                                            'bg_vampirebiome:is_lit': [False, True]})
            key = 'minecraft:geometry'
            changes = [p for p in block['permutations'] if key in p['components']]
            wall, = changes
            self.assertEqual(wall['condition'], "query.block_state('minecraft:block_face') != 'up'")
            atlas = json.loads(archive.read(f'{RP}/textures/terrain_texture.json'))['texture_data']
            lit = [p for p in block['permutations'] if 'minecraft:material_instances' in p['components']]
            self.assertEqual(len(lit), 4)
            for amount, perm in enumerate(lit):
                self.assertEqual(perm['condition'], "query.block_state('bg_vampirebiome:is_lit') && "
                                 f"query.block_state('bg_vampirebiome:amount') == {amount}")
                self.assertEqual(set(perm['components']), {'minecraft:material_instances', 'minecraft:light_emission'})
                for label in ('candle', 'pedestal'):
                    sprite = atlas[perm['components']['minecraft:material_instances'][label]['texture']]['textures']
                    self.assertEqual(archive.read(f'{RP}/{sprite}.png'), (RESOURCES / PNG).read_bytes())
            for kind, names in MESHES.items():
                source = SOURCE.replace('_floor', '_' + kind)
                geometry, = json.loads(archive.read(source))['minecraft:geometry']
                binding = block['components'][key] if kind == 'floor' else wall['components'][key]
                self.assertEqual(binding['identifier'], geometry['description']['identifier'])
                face_op = '==' if kind == 'floor' else '!='
                self.assertEqual(binding['bone_visibility'], {
                    name: f"query.block_state('bg_vampirebiome:amount') == {i} && "
                          f"query.block_state('minecraft:block_face') {face_op} 'up'" for i, name in enumerate(names)
                })
                self.assertEqual(tuple(b['name'] for b in geometry['bones']), names)
                for bone in geometry['bones']:
                    name = bone['name']
                    with self.subTest(bone=name):
                        elements = []
                        for cube in bone['cubes']:
                            x, y, z = cube['origin']
                            dx, dy, dz = cube['size']
                            element = {'from': [x + 8, y, z + 8], 'to': [x + dx + 8, y + dy, z + dz + 8], 'faces': {}}
                            for side, face in cube['uv'].items():
                                u, v = face['uv']
                                du, dv = face['uv_size']
                                if du and dv:
                                    element['faces'][side] = {'texture': f"#{face['material_instance']}",
                                                              'uv': [u / 2, v / 2, (u + du) / 2, (v + dv) / 2]}
                            if 'rotation' in cube:
                                (axis, angle), = [(a, n) for a, n in zip('xyz', cube['rotation'], strict=True) if n]
                                px, py, pz = cube['pivot']
                                element['rotation'] = {'origin': [px + 8, py, pz + 8], 'axis': axis, 'angle': angle}
                            elements.append(element)
                        self.assertEqual((len(elements), sum(len(e['faces']) for e in elements)), counts[list(MODELS).index(name)])
                        model = json.loads((RESOURCES / MODELS[name]).read_bytes())
                        for actual, expected in zip(model['elements'], elements, strict=True):
                            for point in ('from', 'to'):
                                self.assertEqual(len(actual[point]), 3)
                                for got, want in zip(actual.pop(point), expected.pop(point), strict=True):
                                    self.assertAlmostEqual(got, want)
                            self.assertEqual(actual, expected)
                        self.assertEqual(model['textures'], {'candle': 'bg_vampirebiome:block/gothic_candlestick',
                                          'pedestal': 'bg_vampirebiome:block/gothic_candlestick', 'particle': '#pedestal'})
                        self.assertIs(model['ambientocclusion'], False)

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file() and WALL_EXPORT.is_file(),
                         'local Bedrock archive or both Toolkit exports unavailable')
    def test_full_import_reuses_sprite_and_regenerates_seven_models(self):
        report = json.loads((STAGE / 'export-models.stdout').read_bytes())
        wall = next(e for e in report['selected'] if e['id'] == GEOMETRY.replace('_floor', '_wall'))
        with ZipFile(ARCHIVE) as archive:
            source = SOURCE.replace('_floor', '_wall')
            self.assertEqual((wall['source'], wall['entry'], wall['output']), (source, 'minecraft:geometry[0]', WALL_EXPORT.name))
            self.assertEqual(wall['source_sha256'], hashlib.sha256(archive.read(source)).hexdigest())
        with tempfile.TemporaryDirectory() as directory:
            for name in ('first', 'second'):
                output = Path(directory) / name
                sprite = output / PNG
                sprite.parent.mkdir(parents=True)
                sprite.write_bytes((RESOURCES / PNG).read_bytes())
                before = snapshot(output)
                self.assertEqual(invoke(EXPORT, output, '--wall-export', WALL_EXPORT),
                                 (0, 'Imported 7 static Gothic Candlestick resources.\n', ''))
                generated = snapshot(output)
                self.assertEqual(set(generated), {*MODELS.values(), PNG})
                self.assertEqual(generated[PNG], before[PNG])
                for path in MODELS.values():
                    self.assertEqual(generated[path][0], (RESOURCES / path).read_bytes(), path)
                self.assertEqual(hashlib.sha256(generated[MODEL][0]).hexdigest(),
                                 '750f1210993ab532b4daacd39feab2ee323624b124e942bc743515fb9b965353')

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file() and WALL_EXPORT.is_file(),
                         'local Bedrock archive or both Toolkit exports unavailable')
    def test_full_import_rejects_bad_wall_without_writing_floor_or_wall(self):
        with tempfile.TemporaryDirectory() as directory:
            scratch = Path(directory)
            output = scratch / 'resources'
            for path in (MODEL, MODELS['wall_0'], PNG):
                target = output / path
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(str(path).encode())
            before = snapshot(output)
            bad = scratch / 'invalid.json'
            for field in ('rotation', 'pivot', 'json'):
                with self.subTest(field=field):
                    data = json.loads(WALL_EXPORT.read_bytes())
                    cube = next(c for c in data['data']['bones'][0]['cubes'] if any(c['rotation']))
                    if field != 'json':
                        cube[field][0] += 1
                    bad.write_text('null' if field == 'json' else json.dumps(data), encoding='utf-8')
                    expected = (1, '', 'Gothic Candlestick import failed: Toolkit export does not match original wall geometry\n')
                    self.assertEqual(invoke(EXPORT, output, '--wall-export', bad), expected)
                    self.assertEqual(snapshot(output), before)
                    absent = scratch / 'absent'
                    self.assertEqual(invoke(EXPORT, absent, '--wall-export', bad), expected)
                    self.assertFalse(absent.exists())


    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file() and WALL_EXPORT.is_file(),
                         'local Bedrock archive or both Toolkit exports unavailable')
    def test_full_import_does_not_create_or_replace_sprite(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / 'resources'
            expected = (1, '', 'Gothic Candlestick import failed: Expected the original Batch 17 terrain sprite in the output resource root\n')
            self.assertEqual(invoke(EXPORT, output, '--wall-export', WALL_EXPORT), expected)
            self.assertFalse(output.exists())
            sprite = output / PNG
            sprite.parent.mkdir(parents=True)
            sprite.write_bytes(b'not the archived sprite')
            before = snapshot(output)
            self.assertEqual(invoke(EXPORT, output, '--wall-export', WALL_EXPORT), expected)
            self.assertEqual(snapshot(output), before)


if __name__ == '__main__':
    unittest.main()
