"""Source parity and deterministic generation checks for Bone Ribs visuals."""

import hashlib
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
STAGE = ROOT / '.local/toolkit-v073/batch14-bone-ribs'
GEOMETRY = 'geometry.bg_vampirebiome_bone_ribs'
EXPORT = STAGE / 'export' / f'{GEOMETRY}.json'
IMPORTER = ROOT / 'tools/content/generate_bone_ribs.py'
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
LANG = Path('assets/vampirebiomes_bone_ribs/lang')
STATE = ASSETS / 'blockstates/bone_ribs.json'
BLOCK_MODEL = ASSETS / 'models/block/bone_ribs.json'
ITEM_MODEL = ASSETS / 'models/item/bone_ribs.json'
BINDING = ASSETS / 'items/bone_ribs.json'
BLOCK_PNG = ASSETS / 'textures/block/bone_ribs.png'
ITEM_PNG = ASSETS / 'textures/item/bone_ribs.png'
BLOCK_ID = 'bg_vampirebiome:block/bone_ribs'
ITEM_ID = 'bg_vampirebiome:item/bone_ribs'
LOCALES = {'en_US': 'Bone Ribs', 'es_ES': 'Costillas De Hueso',
           'es_MX': 'Costillas De Hueso', 'pt_BR': 'Costelas Ósseas'}
OUTPUTS = {STATE, BLOCK_MODEL, ITEM_MODEL, BINDING, BLOCK_PNG, ITEM_PNG,
           *(LANG / f'{locale.lower()}.json' for locale in LOCALES)}
ROTATIONS = {'north': 180, 'south': 0, 'east': 270, 'west': 90}
ID = 'bg_vampirebiome:bone_ribs'
BP = 'Vampire Biomes Add-On 1.0.0 BP'
RP = 'Vampire Biomes Add-On 1.0.0 RP'
SOURCE = f'{RP}/models/blocks/bg/bone_ribs.json'


def read_json(path):
    return json.loads(path.read_bytes())


def snapshot(root):
    return {p.relative_to(root): (p.read_bytes(), p.stat().st_mtime_ns)
            for p in root.rglob('*') if p.is_file()}


def run_importer(export, output):
    return subprocess.run([sys.executable, '-B', str(IMPORTER), str(ARCHIVE), str(export), str(output)],
                          cwd=ROOT, capture_output=True, text=True, check=False)


class BoneRibs(unittest.TestCase):
    def test_native_variants_and_inventory_binding(self):
        self.assertEqual(read_json(RESOURCES / STATE), {'variants': {
            f'facing={face}': {'model': BLOCK_ID, **({'y': y} if y else {})} for face, y in ROTATIONS.items()
        }})
        self.assertEqual(read_json(RESOURCES / ITEM_MODEL), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': ITEM_ID},
        })
        self.assertEqual(read_json(RESOURCES / BINDING), {'model': {'type': 'minecraft:model', 'model': ITEM_ID}})

    def test_original_sprite_hashes_and_four_locales(self):
        for path, sha256 in (
            (BLOCK_PNG, '609320a2e6ca3ec837271021cf0f0dabdea058f4dbc802a8e0e426586e08d110'),
            (ITEM_PNG, 'aa5333a65a8bce2fed85c12e066ccc542a13005274a27485cf1317b7a540fc06'),
        ):
            with self.subTest(path=path):
                png = (RESOURCES / path).read_bytes()
                self.assertEqual(png[16:24], b'\0\0\0\x10\0\0\0\x10')
                self.assertEqual(hashlib.sha256(png).hexdigest(), sha256)
        for locale, label in LOCALES.items():
            with self.subTest(locale=locale):
                self.assertEqual(read_json(RESOURCES / LANG / f'{locale.lower()}.json'), {
                    'block.bg_vampirebiome.bone_ribs': label, 'item.bg_vampirebiome.bone_ribs': label,
                })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_model_matches_all_source_cuboids_and_signed_uvs(self):
        with ZipFile(ARCHIVE) as archive:
            geometry, = json.loads(archive.read(SOURCE))['minecraft:geometry']
        self.assertEqual([geometry['description'][k] for k in ('texture_width', 'texture_height')], [16, 16])
        bone, = geometry['bones']
        self.assertEqual({k: v for k, v in bone.items() if k != 'cubes'}, {'name': 'bb_main', 'pivot': [0, 0.6, 0]})
        elements = []
        self.assertEqual(len(bone['cubes']), 12)
        for cube in bone['cubes']:
            self.assertEqual(set(cube), {'origin', 'size', 'uv'})
            self.assertEqual(set(cube['uv']), {'north', 'south', 'east', 'west', 'up', 'down'})
            start = [coord + offset for coord, offset in zip(cube['origin'], (8, 0, 8), strict=True)]
            end = [coord + size for coord, size in zip(start, cube['size'], strict=True)]
            faces = {}
            for side, face in cube['uv'].items():
                self.assertEqual(set(face), {'uv', 'uv_size'})
                u, v = face['uv']
                du, dv = face['uv_size']
                faces[side] = {'texture': '#ribs', 'uv': [u, v, u + du, v + dv]}
            elements.append({'from': start, 'to': end, 'faces': faces})
        self.assertEqual(read_json(RESOURCES / BLOCK_MODEL), {
            'ambientocclusion': False, 'textures': {'ribs': BLOCK_ID, 'particle': '#ribs'}, 'elements': elements,
        })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_placement_trait_permutations_and_materials_are_active(self):
        with ZipFile(ARCHIVE) as archive:
            block = json.loads(archive.read(f'{BP}/blocks/vb/nature/bone_ribs.json'))['minecraft:block']
            item = json.loads(archive.read(f'{BP}/items/bg/bone_ribs.json'))['minecraft:item']
            self.assertEqual(block['description']['traits'], {
                'minecraft:placement_direction': {'enabled_states': ['minecraft:cardinal_direction']},
            })
            components = block['components']
            self.assertNotIn('minecraft:transformation', components)
            self.assertEqual(components['minecraft:placement_filter'], {'conditions': [{'allowed_faces': ['up']}]})
            self.assertCountEqual(block['permutations'], [
                {'condition': f"query.block_state('minecraft:cardinal_direction') == '{face}'",
                 'components': {'minecraft:transformation': {'rotation': [0, y, 0]}}}
                for face, y in (('north', 180), ('south', 0), ('east', 90), ('west', 270))
            ])
            self.assertEqual(item['components']['minecraft:block_placer'], {'block': ID, 'replace_block_item': True})
            self.assertEqual(components['minecraft:material_instances'], {
                '*': {'texture': ID, 'render_method': 'opaque', 'ambient_occlusion': False},
            })
            for atlas, key, path in (
                ('terrain', components['minecraft:material_instances']['*']['texture'], BLOCK_PNG),
                ('item', item['components']['minecraft:icon']['textures']['default'], ITEM_PNG),
            ):
                sprite = json.loads(archive.read(f'{RP}/textures/{atlas}_texture.json'))['texture_data'][key]['textures']
                self.assertEqual((RESOURCES / path).read_bytes(), archive.read(f'{RP}/{sprite}.png'))
            for locale, label in LOCALES.items():
                lines = archive.read(f'{RP}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                self.assertIn(f'tile.{ID}.name={label}', lines)
                self.assertIn(f'item.{ID}={label}', lines)

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local Bedrock archive or Toolkit export unavailable')
    def test_regenerates_exactly_ten_resources_twice(self):
        with ZipFile(ARCHIVE) as archive:
            report = read_json(STAGE / 'report.json')
            selected, = report['selected']
            self.assertEqual((report['mode'], report['requested'], report['unmatched']), ('models_only', [GEOMETRY], []))
            self.assertEqual((selected['id'], selected['source'], selected['entry'], selected['output']),
                             (GEOMETRY, SOURCE, 'minecraft:geometry[0]', EXPORT.name))
            self.assertEqual(selected['source_sha256'], hashlib.sha256(archive.read(SOURCE)).hexdigest())
        with tempfile.TemporaryDirectory() as directory:
            for name in ('first', 'second'):
                output = Path(directory) / name
                result = run_importer(EXPORT, output)
                self.assertEqual((result.returncode, result.stdout, result.stderr), (
                    0, 'Imported 10 visual resources for Bone Ribs.\n', '',
                ))
                generated = snapshot(output)
                self.assertEqual(set(generated), OUTPUTS)
                for path, (data, _) in generated.items():
                    self.assertEqual(data, (RESOURCES / path).read_bytes(), path)

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local Bedrock archive or Toolkit export unavailable')
    def test_rejects_invalid_intermediate_without_overwriting_or_creating_resources(self):
        with tempfile.TemporaryDirectory() as directory:
            scratch = Path(directory)
            output = scratch / 'resources'
            # Leave one expected resource missing to detect unexpected creation as well as overwrites.
            for path in OUTPUTS - {BINDING}:
                target = output / path
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(str(path).encode())
            before = snapshot(output)
            invalid = scratch / EXPORT.name
            for field in ('origin', 'uv', 'pivot', 'uv_boolean'):
                with self.subTest(field=field):
                    data = read_json(EXPORT)
                    bone, = data['data']['bones']
                    cube = bone['cubes'][0]
                    if field == 'uv_boolean':
                        cube['faces']['down'][2] = False  # Not a numeric UV, even though False == 0.
                    else:
                        target = {'origin': cube['origin'], 'uv': cube['faces']['up'], 'pivot': bone['pivot']}[field]
                        target[0] += 1
                    invalid.write_text(json.dumps(data), encoding='utf-8')
                    result = run_importer(invalid, output)
                    self.assertEqual((result.returncode, result.stdout, result.stderr), (
                        1, '', 'Bone Ribs import failed: Toolkit export does not match original Bone Ribs geometry\n',
                    ))
                    self.assertEqual(snapshot(output), before)
