"""Adapt the two v074 tall-plant exports to Java 26.3 models and textures.

Usage from the repository root (with local inputs):
  python -B tools/content/generate_tall_plant_visuals.py ARCHIVE EXPORTS OUTPUT

Eye's upper half and both Soul halves use source flipbooks. Generate into a
fresh resource root; no blockstates, registration, items or gameplay are generated.
"""

import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
PREFIX = 'batch_tall_plant_'
BLOCKS = {
    'dead_tall_grass': 'dead/tall_grass.json',
    'profane_tall_grass': 'profane/tall_grass.json',
    'plasmatic_tall_plant': 'plasmatic/tall_plant.json',
    'tear_plant': 'plasmatic/tear_plant.json',
    'eye_tall_plant': 'nature/eye_plant.json',
    'soul_plant': 'plasmatic/soul_plant.json',
}
ANIMATED = {'eye_tall_plant_upper', 'soul_plant_lower', 'soul_plant_upper'}
HALVES = {
    'lower': ('tall_plant.l', 'tall_plant.l', 'bottom_half', 2, 0.5),
    'upper': ('tall_plant.u', 'tall_plant_u', 'upper_half', -2, -0.5),
}
HALF_STATE = f'{NS}:upper_block_bit'
ENABLED_STATE = f'{NS}:enabled'
VISUAL = {'minecraft:geometry', 'minecraft:material_instances', 'minecraft:transformation'}
SWAP_SIDE = {'east': 'west', 'west': 'east'}
ZERO = [0, 0, 0]
PNG_IHDR = b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR'
STATIC_PNG_HEADER = PNG_IHDR + struct.pack('>II', 16, 16)


def entity_axes(point):
    x, y, z = point
    return [-x, -y, z]


def subtract(a, b):
    return [x - y for x, y in zip(a, b, strict=True)]


def validated_bone(geometry, export, identifier, half, label):
    desc = geometry['description']
    source, = [bone for bone in geometry['bones'] if bone['name'] == label]
    if (set(geometry) != {'description', 'bones'} or set(source) != {'name', 'pivot', 'cubes'}
            or {bone['name'] for bone in geometry['bones']} != {label, 'null'} or len(geometry['bones']) != 2
            or desc['identifier'] != identifier or (desc['texture_width'], desc['texture_height']) != (16, 16)
            or len(source['cubes']) != 2):
        raise ValueError(f'unexpected {half} archive geometry')
    pivot = entity_axes(source['pivot'])
    cubes = []
    for cube, sides, flat_axis in zip(source['cubes'], ({'north', 'south'}, {'east', 'west'}), (2, 0), strict=True):
        if (set(cube) != {'origin', 'size', 'pivot', 'rotation', 'uv'}
                or set(cube['uv']) != sides or cube['rotation'] != [0, -45, 0]
                or cube['size'][flat_axis] != 0
                or any(size <= 0 for axis, size in enumerate(cube['size']) if axis != flat_axis)):
            raise ValueError(f'expected two crossed {half} planes in archive geometry')
        x, y, z = cube['origin']
        dx, dy, _ = cube['size']
        cube_pivot = entity_axes(cube['pivot'])
        faces = {}
        for side, uv in cube['uv'].items():
            if set(uv) != {'uv', 'uv_size', 'material_instance'} or uv['material_instance'] != label:
                raise ValueError(f'unexpected {half} source face material')
            u, v = uv['uv']
            du, dv = uv['uv_size']
            faces[SWAP_SIDE.get(side, side)] = [u, v, u + du, v + dv]
        cubes.append({'origin': subtract([-x - dx, -y - dy, z], cube_pivot), 'size': cube['size'],
                      'pivot': subtract(cube_pivot, pivot), 'rotation': entity_axes(cube['rotation']),
                      'inflate': 0, 'uv_mode': 'faces', 'faces': faces,
                      'source_material_instances': dict.fromkeys(faces, label)})
    expected = {'name': label, 'parent': None, 'pivot': pivot, 'rotation': ZERO, 'cubes': cubes}
    bone, = [bone for bone in export['data']['bones'] if bone['name'] == label]
    if (bone != expected or export['id'] != identifier
            or export['units'] != {'axes': 'Java model space', 'length': 'model pixels (16 per block)',
                                   'rotation': 'degrees (X then Y then Z)', 'visible_bounds': 'blocks'}
            or any(export['data'][key] != desc[key] for key in ('texture_width', 'texture_height'))):
        raise ValueError(f'{half} export does not match archive geometry')
    return bone


def geometry_model(bone, scale, shift):
    def point(entity_point):
        # Undo the export's entity basis, then apply the block's center-relative
        # Y scale/translation. It commutes with both planes' Y rotations.
        x, y, z = entity_axes(entity_point)
        return [round(x + 8, 9), round((y - 8) * scale + 8 + shift * 16, 9), round(z + 8, 9)]

    elements = []
    for cube in bone['cubes']:
        pivot = [a + b for a, b in zip(bone['pivot'], cube['pivot'], strict=True)]
        start = [a + b for a, b in zip(pivot, cube['origin'], strict=True)]
        end = [a + b for a, b in zip(start, cube['size'], strict=True)]
        a, b = point(start), point(end)
        faces = {}
        for side, (u0, v0, u1, v1) in cube['faces'].items():
            # The upper Y reflection reverses V order; preserve signed U.
            if scale < 0:
                v0, v1 = v1, v0
            faces[SWAP_SIDE.get(side, side)] = {'texture': '#plant', 'uv': [u0, v0, u1, v1]}
        elements.append({'from': list(map(min, zip(a, b))), 'to': list(map(max, zip(a, b))),
                         'rotation': {'origin': point(pivot), 'axis': 'y', 'angle': -cube['rotation'][1]},
                         'faces': faces})
    return {'ambientocclusion': False, 'textures': {'particle': '#plant'}, 'elements': elements}


def visual_bindings(block, name):
    desc = block['description']
    states = {HALF_STATE: [False, True]}
    upper = f"q.block_state('{HALF_STATE}')"
    conditions = {'!' + upper: ('lower', '')}
    if name == 'plasmatic_tall_plant':
        states[ENABLED_STATE] = [False, True]
        enabled = f"q.block_state('{ENABLED_STATE}')"
        conditions[upper + ' && !' + enabled] = ('upper', '')
        conditions[upper + ' && ' + enabled] = ('upper', '_active')
    else:
        conditions[upper] = ('upper', '')
    perms = [perm for perm in block['permutations'] if VISUAL.intersection(perm['components'])]
    if (desc['identifier'] != f'{NS}:{name}' or desc['states'] != states or 'traits' in desc
            or VISUAL.intersection(block['components']) or len(perms) != len(conditions)
            or {perm['condition'] for perm in perms} != conditions.keys()):
        raise ValueError(f'unexpected visual states for {name}')
    for perm in perms:
        half, suffix = conditions[perm['condition']]
        _, mesh, _, scale, shift = HALVES[half]
        components = perm['components']
        materials = components['minecraft:material_instances']
        key = materials['*']['texture']
        if (components['minecraft:geometry'] != {
                'identifier': f'geometry.{NS}_{mesh}', 'bone_visibility': {'null': False},
            } or components['minecraft:transformation'] != {'translation': [0, shift, 0], 'scale': [1, scale, 1]}
                or materials != {'*': {'texture': key, 'face_dimming': True, 'ambient_occlusion': False,
                                       'render_method': 'alpha_test_single_sided'}}):
            raise ValueError(f'unexpected visual binding for {name} {half}{suffix}')
        yield half, f'{name}_{half}{suffix}', key


def animation_metadata(key, sprite_path, sprite, entries):
    error = f'invalid flipbook for {key}'
    if len(entries) != 1 or len(sprite) < 24 or not sprite.startswith(PNG_IHDR):
        raise ValueError(error)
    entry, = entries
    ticks = entry.get('ticks_per_frame')
    width, height = struct.unpack('>II', sprite[16:24])
    if (type(ticks) is not int or not 0 < ticks <= 2**31 - 1
            or entry != {'atlas_tile': key, 'flipbook_texture': sprite_path, 'ticks_per_frame': ticks}
            or width != 16 or height <= 16 or height % 16):
        raise ValueError(error)
    # These entries have no explicit frame list or blending: use strip order.
    return {'animation': {'width': 16, 'height': 16, 'frametime': ticks, 'frames': list(range(height // 16))}}


def import_assets(archive, exports):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))
    outputs = {}

    def emit_json(path, value):
        outputs[path] = (json.dumps(value, indent=2, sort_keys=True) + '\n').encode('utf-8')

    def emit_model(name, value):
        emit_json(ASSETS / f'models/block/{PREFIX}{name}.json', value)

    for half, (source, mesh, label, scale, shift) in HALVES.items():
        identifier = f'geometry.{NS}_{mesh}'
        geometry, = json.loads(archive.read(f'{rp}/models/blocks/bg/{source}.json'))['minecraft:geometry']
        export = json.loads((exports / f'{identifier}.json').read_bytes())
        bone = validated_bone(geometry, export, identifier, half, label)
        emit_model(half, geometry_model(bone, scale, shift))

    atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
    flipbooks = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
    for name, path in BLOCKS.items():
        raw = archive.read(f'{bp}/blocks/vb/{path}').decode('utf-8-sig')
        # These source definitions use only whole-line comments.
        block = json.loads('\n'.join(line for line in raw.splitlines()
                                     if not line.lstrip().startswith('//')))['minecraft:block']
        for half, visual, key in visual_bindings(block, name):
            sprite_path = atlas[key]['textures']
            animated = visual in ANIMATED
            error = (f'invalid flipbook for {key}' if animated else f'expected a static 16-by-16 sprite for {key}')
            if not isinstance(sprite_path, str):
                raise ValueError(error)
            entries = [entry for entry in flipbooks if entry.get('atlas_tile') == key
                       or entry.get('flipbook_texture') == sprite_path]
            if entries and not animated:
                raise ValueError(error)
            sprite = archive.read(f'{rp}/{sprite_path}.png')
            image = ASSETS / f'textures/block/{PREFIX}{visual}.png'
            if animated:
                emit_json(image.with_suffix('.png.mcmeta'), animation_metadata(key, sprite_path, sprite, entries))
            elif not sprite.startswith(STATIC_PNG_HEADER):
                raise ValueError(error)
            outputs[image] = sprite
            emit_model(visual, {'parent': f'{NS}:block/{PREFIX}{half}',
                                'textures': {'plant': f'{NS}:block/{PREFIX}{visual}'}})
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon')
    parser.add_argument('exports', type=Path, help='directory containing both v074 tall plant meshes')
    parser.add_argument('output', type=Path, help='Java resource root; existing targets are rejected')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, args.exports)
        for relative in sorted(outputs):
            target = args.output / relative
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {relative.as_posix()}')
        for relative, payload in sorted(outputs.items()):
            target = args.output / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as handle:
                handle.write(payload)
    except (BadZipFile, KeyError, ValueError, TypeError, OSError) as error:
        print(f'Tall plant import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} tall plant resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
