"""Check block-only altar assets against Bedrock and the staged Toolkit export."""

import hashlib
import itertools
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
STAGE = ROOT / '.local/toolkit-v073/altar-model-FTkY3C'
EXPORT = STAGE / 'export/geometry.bg_vampirebiome_ritual_altar.json'
IMPORTER = ROOT / 'tools/content/generate_ritual_altar.py'
RESOURCES = ROOT / 'src/gameplay/resources'
NS = 'bg_vampirebiome'
NAME = 'ritual_altar'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:block/{NAME}'
GEOMETRY = f'geometry.{NS}_{NAME}'
STATE_PATH = Path(f'assets/{NS}/blockstates/{NAME}.json')
MODEL_PATH = Path(f'assets/{NS}/models/block/{NAME}.json')
PNG_PATH = Path(f'assets/{NS}/textures/block/{NAME}.png')
SPRITE_SHA256 = '48e4956531f2459ed8fb825e1f81e593238fe530536e4bc4181709d925e2cf76'
SCROLLS = ('none', 'ritual_scroll_bat_troop', 'ritual_scroll_flying_bat', 'ritual_scroll_hunter_metamorphosis',
           'ritual_scroll_paralisis', 'ritual_scroll_speed_and_strength', 'ritual_scroll_sun_resistance',
           'ritual_scroll_vampire_troop')


def original():
    with ZipFile(ARCHIVE) as archive:
        bp, = {p.split('/')[0] for p in archive.namelist() if p.split('/')[0].endswith(' BP')}
        rp, = {p.split('/')[0] for p in archive.namelist() if p.split('/')[0].endswith(' RP')}
        block = json.loads(archive.read(f'{bp}/blocks/vb/construction/{NAME}.json'))['minecraft:block']
        geometry_bytes = archive.read(f'{rp}/models/blocks/bg/{NAME}.json')
        atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
        sprite_path = atlas[ID]['textures']
        sprite = archive.read(f'{rp}/{sprite_path}.png')
    return block, geometry_bytes, sprite_path, sprite


def read_json(path):
    return json.loads(path.read_bytes())


def expected_element(cube):
    # Derive Java BLOCK coordinates directly from the source, never from the export.
    starts = [v + offset for v, offset in zip(cube['origin'], (8, 0, 8), strict=True)]
    ends = [p + size for p, size in zip(starts, cube['size'], strict=True)]
    faces = {}
    for direction, face in cube['uv'].items():
        u, v = face['uv']
        du, dv = face['uv_size']
        faces[direction] = {'texture': '#altar', 'uv': [u / 2, v / 2, (u + du) / 2, (v + dv) / 2]}
    return {'from': starts, 'to': ends, 'faces': faces}


class RitualAltar(unittest.TestCase):
    def test_one_variant_matches_all_sixteen_native_states(self):
        variants = read_json(RESOURCES / STATE_PATH)['variants']
        states = list(itertools.product(SCROLLS, ('false', 'true')))
        self.assertEqual(len(states), 16)
        for scroll, offers in states:
            with self.subTest(scroll_used=scroll, accepts_offers=offers):
                state = {'scroll_used': scroll, 'accepts_offers': offers}
                self.assertEqual([
                    model for predicate, model in variants.items()
                    if all(state[k] == v for k, v in (term.split('=') for term in predicate.split(',') if term))
                ], [{'model': MODEL}])
        self.assertEqual(variants, {'': {'model': MODEL}})

    def test_block_png_is_exact_original_sprite(self):
        sprite = (RESOURCES / PNG_PATH).read_bytes()
        self.assertEqual(hashlib.sha256(sprite).hexdigest(), SPRITE_SHA256)
        self.assertEqual(sprite[16:24], b'\0\0\0 \0\0\0 ')

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_native_model_matches_source_cuboids_and_directed_face_uvs(self):
        block, geometry_bytes, atlas_path, sprite = original()
        self.assertEqual(block['description']['states'], {
            f'{NS}:scroll_used': [SCROLLS[0], *(f'{NS}:{scroll}' for scroll in SCROLLS[1:])],
            f'{NS}:accepts_offers': [False, True],
        })
        components = block['components']
        self.assertEqual(components['minecraft:geometry'], GEOMETRY)
        self.assertEqual(components['minecraft:material_instances'], {
            '*': {'texture': ID, 'render_method': 'alpha_test'},
        })
        visual = {'minecraft:geometry', 'minecraft:material_instances', 'minecraft:transformation'}
        self.assertNotIn('minecraft:transformation', components)
        for permutation in block['permutations']:
            self.assertFalse(visual & permutation['components'].keys())
        self.assertEqual(atlas_path, 'textures/wypnt/vb/blocks/decoration/ritual_altar')
        geometry, = json.loads(geometry_bytes)['minecraft:geometry']
        self.assertEqual((geometry['description']['texture_width'], geometry['description']['texture_height']), (32, 32))
        bone, = geometry['bones']
        self.assertEqual(bone, {'name': NAME, 'pivot': [0, 0, 0], 'cubes': bone['cubes']})
        self.assertEqual([len(cube['uv']) for cube in bone['cubes']], [6, 4, 4, 6])
        for cube in bone['cubes']:
            self.assertEqual(set(cube), {'origin', 'size', 'uv'})
            for face in cube['uv'].values():
                self.assertEqual(set(face), {'uv', 'uv_size'})
        self.assertEqual(read_json(RESOURCES / MODEL_PATH), {
            'textures': {'altar': MODEL, 'particle': '#altar'},
            'elements': [expected_element(cube) for cube in bone['cubes']],
        })
        self.assertEqual((RESOURCES / PNG_PATH).read_bytes(), sprite)

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local Bedrock archive or Toolkit export unavailable')
    def test_toolkit_export_retains_geometry_but_not_material_binding(self):
        block, geometry_bytes, _, _ = original()
        report = read_json(STAGE / 'report.json')
        self.assertEqual(report['mode'], 'models_only')
        selected, = report['selected']
        self.assertEqual((selected['id'], selected['entry'], selected['output']), (GEOMETRY, 'minecraft:geometry[0]', EXPORT.name))
        self.assertEqual(selected['source_sha256'], hashlib.sha256(geometry_bytes).hexdigest())
        source, = json.loads(geometry_bytes)['minecraft:geometry']
        bone, = source['bones']
        exported = read_json(EXPORT)
        self.assertEqual(exported['id'], source['description']['identifier'])
        data = exported['data']
        desc = source['description']
        for key in ('texture_width', 'texture_height', 'visible_bounds_width', 'visible_bounds_height'):
            self.assertEqual(data[key], desc[key])
        x, y, z = desc['visible_bounds_offset']
        self.assertEqual(data['visible_bounds_offset'], [-x, -y, z])
        exported_bone, = data['bones']
        self.assertEqual((exported_bone['name'], exported_bone['parent'], exported_bone['pivot'], exported_bone['rotation']),
                         (bone['name'], None, bone['pivot'], [0, 0, 0]))
        elements = [expected_element(cube) for cube in bone['cubes']]
        for cube, element in zip(exported_bone['cubes'], elements, strict=True):
            self.assertEqual(set(cube), {'origin', 'size', 'faces', 'pivot', 'rotation', 'inflate', 'uv_mode'})
            self.assertEqual((cube['pivot'], cube['rotation'], cube['inflate'], cube['uv_mode']),
                             ([0, 0, 0], [0, 0, 0], 0, 'faces'))
            x, y, z = cube['origin']
            dx, dy, dz = cube['size']
            self.assertEqual([8 - x - dx, -y - dy, z + 8], element['from'])
            self.assertEqual([8 - x, -y, z + dz + 8], element['to'])
            self.assertEqual(cube['faces'], {
                {'east': 'west', 'west': 'east'}.get(side, side): [2 * uv for uv in face['uv']]
                for side, face in element['faces'].items()
            })
        self.assertEqual(set(exported), {'id', 'units', 'data'})
        self.assertEqual(set(data), {'bones', 'texture_width', 'texture_height', 'visible_bounds_width',
                                     'visible_bounds_height', 'visible_bounds_offset'})
        self.assertEqual(block['components']['minecraft:material_instances']['*']['texture'], ID)

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local Bedrock archive or Toolkit export unavailable')
    def test_cli_regenerates_only_three_byte_identical_block_assets(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            result = self.run_importer(EXPORT, output)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (
                0, 'Imported 3 block resources for the Ritual Altar.\n', '',
            ))
            self.assertEqual({p.relative_to(output) for p in output.rglob('*') if p.is_file()},
                             {STATE_PATH, MODEL_PATH, PNG_PATH})
            for path in (STATE_PATH, MODEL_PATH, PNG_PATH):
                self.assertEqual((output / path).read_bytes(), (RESOURCES / path).read_bytes())

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local Bedrock archive or Toolkit export unavailable')
    def test_cli_rejects_changed_export_before_touching_output(self):
        with tempfile.TemporaryDirectory() as directory:
            scratch = Path(directory)
            changed = read_json(EXPORT)
            changed['data']['bones'][0]['cubes'][0]['faces']['north'][0] += 1
            bad_export = scratch / EXPORT.name
            bad_export.write_text(json.dumps(changed), encoding='utf-8')
            output = scratch / 'resources'
            target = output / MODEL_PATH
            target.parent.mkdir(parents=True)
            target.write_bytes(b'untouched')
            result = self.run_importer(bad_export, output)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (
                1, '', 'Ritual Altar import failed: Toolkit export does not match original altar geometry\n',
            ))
            self.assertEqual([p for p in output.rglob('*') if p.is_file()], [target])
            self.assertEqual(target.read_bytes(), b'untouched')

    @staticmethod
    def run_importer(export, output):
        return subprocess.run([sys.executable, '-B', str(IMPORTER), str(ARCHIVE), str(export), str(output)],
                              cwd=ROOT, capture_output=True, text=True, check=False)


if __name__ == '__main__':
    unittest.main()
