"""Check the tall-plant import against the actual block permutations and archive PNGs."""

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
IMPORTER = ROOT / 'tools/content/generate_tall_plant_visuals.py'
RESOURCES = ROOT / 'src/gameplay/resources'
NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
BP = 'Vampire Biomes Add-On 1.0.0 BP/blocks/vb'
RP = 'Vampire Biomes Add-On 1.0.0 RP'
BLOCKS = {
    'dead_tall_grass': 'dead/tall_grass.json',
    'profane_tall_grass': 'profane/tall_grass.json',
    'plasmatic_tall_plant': 'plasmatic/tall_plant.json',
    'tear_plant': 'plasmatic/tear_plant.json',
    'eye_tall_plant': 'nature/eye_plant.json',
    'soul_plant': 'plasmatic/soul_plant.json',
}
ANIMATIONS = {'eye_tall_plant_upper': (4, 7), 'soul_plant_lower': (3, 32), 'soul_plant_upper': (3, 32)}
MESHES = {'lower': 'tall_plant.l', 'upper': 'tall_plant_u'}
SOURCE_MESHES = {'lower': 'tall_plant.l', 'upper': 'tall_plant.u'}


def model(name):
    return ASSETS / f'models/block/batch_tall_plant_{name}.json'


def texture(name):
    return ASSETS / f'textures/block/batch_tall_plant_{name}.png'


def snapshot(output):
    return {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}


def generate(output, exports=EXPORTS, archive=ARCHIVE):
    return subprocess.run([sys.executable, '-B', str(IMPORTER), str(archive), str(exports), str(output)],
                          cwd=ROOT, capture_output=True, text=True, check=False)


def from_source(geometry, transform):
    # Direct Bedrock-space oracle; no exporter basis conversion here.
    bone, = [bone for bone in geometry['bones'] if bone['name'] != 'null']
    sign = transform['scale'][1]
    shift = 16 * transform['translation'][1]

    def point(pos):
        x, y, z = pos
        return [round(8 + x, 9), (y - 8) * sign + 8 + shift, round(8 + z, 9)]

    result = []
    for cube in bone['cubes']:
        a = point(cube['origin'])
        b = point([start + size for start, size in zip(cube['origin'], cube['size'], strict=True)])
        faces = {}
        for side, uv in cube['uv'].items():
            u, v = uv['uv']
            du, dv = uv['uv_size']
            v0, v1 = (v + dv, v) if sign < 0 else (v, v + dv)
            faces[side] = {'texture': '#plant', 'uv': [u, v0, u + du, v1]}
        result.append({'from': list(map(min, zip(a, b))), 'to': list(map(max, zip(a, b))),
                       'rotation': {'origin': point(cube['pivot']), 'axis': 'y', 'angle': cube['rotation'][1]},
                       'faces': faces})
    return result


@unittest.skipUnless(ARCHIVE.is_file() and EXPORTS.is_dir(), 'local Bedrock archive and v074 model exports required')
class TallPlantVisuals(unittest.TestCase):
    def test_reusable_models_and_all_texture_bindings_match_archive(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            first, second = (Path(directory) / name for name in ('first', 'second'))
            for output in (first, second):
                result = generate(output)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Generated 31 tall plant resources.\n', ''))
            generated = snapshot(first)
            self.assertEqual(generated, snapshot(second))
            expected = {model(half) for half in MESHES}
            atlas = json.loads(archive.read(f'{RP}/textures/terrain_texture.json'))['texture_data']
            flipbooks = json.loads(archive.read(f'{RP}/textures/flipbook_textures.json'))
            for plant, path in BLOCKS.items():
                raw = archive.read(f'{BP}/{path}').decode('utf-8-sig')
                block = json.loads('\n'.join(line for line in raw.splitlines()
                                             if not line.lstrip().startswith('//')))['minecraft:block']
                self.assertEqual(block['description']['identifier'], f'{NS}:{plant}')
                for perm in block['permutations']:
                    visual = perm['components']
                    self.assertIn('minecraft:geometry', visual)
                    condition = perm['condition']
                    half = 'lower' if condition.startswith('!') else 'upper'
                    active = condition.endswith(f" && q.block_state('{NS}:enabled')")
                    name = f'{plant}_{half}' + ('_active' if active else '')
                    with self.subTest(plant=plant, condition=condition):
                        geometry, = json.loads(archive.read(
                            f'{RP}/models/blocks/bg/{SOURCE_MESHES[half]}.json'
                        ))['minecraft:geometry']
                        self.assertEqual(visual['minecraft:geometry'], {
                            'identifier': f'geometry.{NS}_{MESHES[half]}', 'bone_visibility': {'null': False},
                        })
                        self.assertEqual(json.loads(generated[model(half)]), {
                            'ambientocclusion': False, 'textures': {'particle': '#plant'},
                            'elements': from_source(geometry, visual['minecraft:transformation']),
                        })
                        self.assertEqual(json.loads(generated[model(name)]), {
                            'parent': f'{NS}:block/batch_tall_plant_{half}',
                            'textures': {'plant': f'{NS}:block/batch_tall_plant_{name}'},
                        })
                        key = visual['minecraft:material_instances']['*']['texture']
                        sprite = atlas[key]['textures']
                        png = archive.read(f'{RP}/{sprite}.png')
                        image = texture(name)
                        self.assertEqual(generated[image], png)
                        expected.update((model(name), image))
                        if name in ANIMATIONS:
                            ticks, frames = ANIMATIONS[name]
                            self.assertEqual([f for f in flipbooks if f['atlas_tile'] == key], [{
                                'atlas_tile': key, 'flipbook_texture': sprite, 'ticks_per_frame': ticks,
                            }])
                            self.assertEqual((int.from_bytes(png[16:20]), int.from_bytes(png[20:24])),
                                             (16, 16 * frames))
                            meta = image.with_suffix('.png.mcmeta')
                            self.assertEqual(json.loads(generated[meta]), {'animation': {
                                'width': 16, 'height': 16, 'frametime': ticks, 'frames': list(range(frames)),
                            }})
                            expected.add(meta)
            self.assertEqual(set(generated), expected)
            checked = {p.relative_to(RESOURCES): p.read_bytes() for kind in ('models', 'textures')
                       for p in (RESOURCES / ASSETS / kind / 'block').glob('batch_tall_plant_*')}
            self.assertEqual(generated, checked)

    def test_mutated_visible_export_rejects_either_half_without_outputs(self):
        for half in MESHES:
            with self.subTest(half=half), tempfile.TemporaryDirectory() as directory:
                scratch = Path(directory)
                for mesh, identifier in MESHES.items():
                    name = f'geometry.{NS}_{identifier}.json'
                    export = json.loads((EXPORTS / name).read_bytes())
                    if mesh == half:
                        export['data']['bones'][0]['cubes'][0]['faces']['north'][1] += 1
                    (scratch / name).write_text(json.dumps(export), encoding='utf-8')
                output = scratch / 'output'
                result = generate(output, exports=scratch)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (1, '', f'Tall plant import failed: {half} export does not match archive geometry\n'))
                self.assertFalse(output.exists())

    def test_animated_rebinding_is_rejected_without_outputs(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as original:
            scratch = Path(directory)
            archive = scratch / 'changed.mcaddon'
            changed = f'{BP}/{BLOCKS["tear_plant"]}'
            with ZipFile(archive, 'x') as copy:
                for member in original.namelist():
                    data = original.read(member)
                    if member == changed:
                        data = data.replace(b'"bg_vampirebiome:tear_plant_upper"', b'"bg_vampirebiome:eye_plant_top"')
                    copy.writestr(member, data)
            output = scratch / 'output'
            result = generate(output, archive=archive)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (1, '', 'Tall plant import failed: expected a static 16-by-16 sprite for '
                                     'bg_vampirebiome:eye_plant_top\n'))
            self.assertFalse(output.exists())

    def test_invalid_flipbook_timing_is_rejected_without_outputs(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as original:
            scratch = Path(directory)
            archive = scratch / 'changed.mcaddon'
            changed = f'{RP}/textures/flipbook_textures.json'
            with ZipFile(archive, 'x') as copy:
                for member in original.namelist():
                    data = original.read(member)
                    if member == changed:
                        entries = json.loads(data)
                        eye, = [entry for entry in entries if entry['atlas_tile'] == f'{NS}:eye_plant_top']
                        eye['ticks_per_frame'] = 0
                        data = json.dumps(entries).encode('utf-8')
                    copy.writestr(member, data)
            output = scratch / 'output'
            result = generate(output, archive=archive)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (1, '', 'Tall plant import failed: invalid flipbook for bg_vampirebiome:eye_plant_top\n'))
            self.assertFalse(output.exists())

    def test_existing_target_rejects_entire_batch_without_overwrite(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            relative = texture('tear_plant_upper')
            target = output / relative
            target.parent.mkdir(parents=True)
            target.write_bytes(b'keep this file')
            result = generate(output)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (1, '', f'Tall plant import failed: output already exists: {relative.as_posix()}\n'))
            self.assertEqual(snapshot(output), {relative: b'keep this file'})
