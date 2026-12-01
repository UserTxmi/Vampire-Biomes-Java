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
IMPORTER = ROOT / 'tools/content/generate_gothic_candlestick.py'
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
MODEL = ASSETS / 'models/block/gothic_candlestick_ground_0.json'
PNG = ASSETS / 'textures/block/gothic_candlestick.png'
RP = 'Vampire Biomes Add-On 1.0.0 RP'
BP = 'Vampire Biomes Add-On 1.0.0 BP'
SOURCE = f'{RP}/models/blocks/bg/gothic_candlesticks_floor.json'


def invoke(export, output):
    result = subprocess.run([sys.executable, '-B', str(IMPORTER), str(ARCHIVE), str(export), str(output)],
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


if __name__ == '__main__':
    unittest.main()
