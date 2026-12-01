import json
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
NAME = 'skull_with_candle'
ID = f'bg_vampirebiome:{NAME}'
ASSETS = 'assets/bg_vampirebiome'
MODEL = f'bg_vampirebiome:block/{NAME}'
MODEL_PATH = f'{ASSETS}/models/block/{NAME}.json'
STATE_PATH = f'{ASSETS}/blockstates/{NAME}.json'
TEXTURE_PATH = f'{ASSETS}/textures/block/{NAME}.png'


class SkullWithCandle(unittest.TestCase):
    def test_four_facing_variants_ignore_lit(self):
        variants = json.loads((RESOURCES / STATE_PATH).read_bytes())
        self.assertEqual(variants, {'variants': {
            'facing=north': {'model': MODEL, 'y': 180},
            'facing=east': {'model': MODEL, 'y': 270},
            'facing=south': {'model': MODEL},
            'facing=west': {'model': MODEL, 'y': 90},
        }})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_checked_in_model_and_texture_match_bedrock(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/', 1)[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))

            def read_json(path):
                return json.loads(archive.read(path).decode('utf-8-sig'))

            block = read_json(f'{bp}/blocks/vb/construction/{NAME}.json')['minecraft:block']
            components = block['components']
            materials = components['minecraft:material_instances']
            geometry, = (g for g in read_json(f'{rp}/models/blocks/bg/{NAME}.json')['minecraft:geometry']
                         if g['description']['identifier'] == components['minecraft:geometry']['identifier'])
            atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
            sprite = atlas[materials['*']['texture']]['textures']
            source_png = archive.read(f'{rp}/{sprite}.png')

        model = json.loads((RESOURCES / MODEL_PATH).read_bytes())
        self.assertEqual(set(model), {'ambientocclusion', 'textures', 'elements'})
        self.assertFalse(model['ambientocclusion'])
        self.assertEqual(model['textures'], {'body': MODEL, 'particle': '#body'})
        self.assertEqual({(m['texture'], m['ambient_occlusion']) for m in materials.values()}, {(ID, False)})
        self.assertEqual((geometry['description']['texture_width'], geometry['description']['texture_height']), (32, 32))
        bone, = geometry['bones']
        self.assertEqual(bone['pivot'], [0, 0.05, 0])  # An unrotated pivot is not an offset.
        elements = model['elements']
        self.assertEqual([len(e['faces']) for e in elements], [6, 3, 5, 1, 1])
        self.assertEqual(elements[3]['from'][0], elements[3]['to'][0])
        self.assertEqual(elements[4]['from'][2], elements[4]['to'][2])
        for cube, element, material in zip(bone['cubes'], elements, ('skull', 'skull', 'candle', 'candle', 'candle'),
                                           strict=True):
            with self.subTest(origin=cube['origin']):
                offset = (8, 0, 8)
                fields = {'from', 'to', 'faces'}
                for i, shift in enumerate(offset):
                    self.assertAlmostEqual(element['from'][i] - shift, cube['origin'][i])
                    self.assertAlmostEqual(element['to'][i] - element['from'][i], cube['size'][i])
                self.assertEqual(set(element['faces']), set(cube['uv']))
                for face, source in cube['uv'].items():
                    u, v, du, dv = (*source['uv'], *source['uv_size'])
                    self.assertEqual(element['faces'][face], {'texture': '#body',
                                                             'uv': [u / 2, v / 2, (u + du) / 2, (v + dv) / 2]})
                if 'rotation' in cube:
                    fields.add('rotation')
                    self.assertEqual(cube['rotation'], [-10.5, 0, 0])
                    self.assertEqual(element['rotation'], {'origin': [9.5, 2.2, 6.25], 'axis': 'x', 'angle': -10.5})
                    self.assertEqual(cube['pivot'], [1.5, 2.2, -1.75])
                shade = materials[material].get('face_dimming', True)
                self.assertIs(element.get('shade', True), shade)
                if not shade:
                    fields.add('shade')
                self.assertEqual(set(element), fields)

        rotations = {p['condition']: p['components']['minecraft:transformation']['rotation']
                     for p in block['permutations'] if 'minecraft:transformation' in p['components']}
        variants = json.loads((RESOURCES / STATE_PATH).read_bytes())['variants']
        for selector, variant in variants.items():
            direction = selector.removeprefix('facing=')
            source = rotations[f"query.block_state('minecraft:cardinal_direction') == '{direction}'"]
            self.assertEqual(source, [0, -variant.get('y', 0) % 360, 0])
        self.assertEqual(len(rotations), len(variants))

        self.assertEqual(source_png[:16], b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR')
        self.assertEqual(struct.unpack('>II', source_png[16:24]), (32, 32))
        self.assertEqual((RESOURCES / TEXTURE_PATH).read_bytes(), source_png)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_cli_regenerates_only_its_three_block_assets(self):
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp)
            unrelated = f'{ASSETS}/models/block/skull_block.json'
            (output / unrelated).parent.mkdir(parents=True)
            preserved = b'existing unrelated resource\n'
            (output / unrelated).write_bytes(preserved)
            for _ in range(2):
                result = subprocess.run([sys.executable, '-B', str(ROOT / 'tools/content/generate_skull_with_candle.py'),
                                         str(ARCHIVE), str(output)], capture_output=True, text=True)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Imported 3 visual resources for Skull with Candle.\n', ''))
                expected = {path: (RESOURCES / path).read_bytes() for path in (MODEL_PATH, STATE_PATH, TEXTURE_PATH)}
                expected[unrelated] = preserved
                self.assertEqual({p.relative_to(output).as_posix(): p.read_bytes()
                                  for p in output.rglob('*') if p.is_file()}, expected)


if __name__ == '__main__':
    unittest.main()
