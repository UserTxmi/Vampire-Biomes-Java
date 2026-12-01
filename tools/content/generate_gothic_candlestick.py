"""Import Toolkit 0.7.4 Gothic Candlestick geometry for Java 26.3.

Usage: generate_gothic_candlestick.py ARCHIVE FLOOR_EXPORT OUTPUT [--wall-export WALL_EXPORT]
Without --wall-export, regenerate the Batch 17 ground_0 model and sprite.
With it, generate all seven local meshes; OUTPUT must already contain the exact
terrain sprite. Lit and unlit use the same meshes, before cardinal transforms.
No blockstate, registration, item, lighting, collision, cutout setup or gameplay.
"""

import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'gothic_candlestick'
ID = f'{NS}:{NAME}'
GEOMETRY = f'geometry.{NS}_{NAME}'
MESHES = {'floor': tuple(f'ground_{n}' for n in range(4)), 'wall': tuple(f'wall_{n}' for n in range(3))}
ASSETS = f'assets/{NS}'
SWAP = {'east': 'west', 'west': 'east'}
ZERO = [0, 0, 0]
MATERIALS = {'pedestal', 'candle'}


def entity_axes(vector):
    x, y, z = vector
    return [-x, -y, z]


def subtract(a, b):
    return [x - y for x, y in zip(a, b, strict=True)]


def validate_export(export, original, kind):
    """Check the intermediate independently against the archived geometry."""
    desc = original['description']
    data = {key: desc[key] for key in ('texture_width', 'texture_height',
                                     'visible_bounds_width', 'visible_bounds_height')}
    data['visible_bounds_offset'] = entity_axes(desc['visible_bounds_offset'])
    data['bones'] = []
    identifier = f'{GEOMETRY}_{kind}'
    if (desc['identifier'] != identifier or (data['texture_width'], data['texture_height']) != (32, 32)
            or tuple(b['name'] for b in original['bones']) != MESHES[kind]):
        raise ValueError(f'Unexpected original {kind} geometry')
    for bone in original['bones']:
        if set(bone) != {'name', 'pivot', 'cubes'}:
            raise ValueError('Unexpected original floor bone transform')
        pivot = entity_axes(bone['pivot'])
        cubes = []
        for cube in bone['cubes']:
            if set(cube) not in ({'origin', 'size', 'uv'}, {'origin', 'size', 'uv', 'pivot', 'rotation'}):
                raise ValueError('Unexpected original floor cube fields')
            if 'rotation' in cube and cube['rotation'] not in ([-90, 0, 0], [0, -90, 0]):
                raise ValueError('Unexpected original candlestick cube rotation')
            x, y, z = cube['origin']
            dx, dy, _ = cube['size']
            cube_pivot = entity_axes(cube['pivot']) if 'pivot' in cube else pivot
            faces = {}
            labels = {}
            for side, face in cube['uv'].items():
                u, v = face['uv']
                du, dv = face['uv_size']
                label = face['material_instance']
                if side not in {'north', 'south', 'east', 'west', 'up', 'down'} or label not in MATERIALS:
                    raise ValueError('Unexpected original floor face or material')
                direction = SWAP.get(side, side)
                faces[direction] = [u, v, u + du, v + dv]
                labels[direction] = label
            cubes.append({'origin': subtract([-x - dx, -y - dy, z], cube_pivot), 'size': cube['size'],
                          'rotation': entity_axes(cube.get('rotation', ZERO)), 'pivot': subtract(cube_pivot, pivot),
                          'inflate': 0, 'uv_mode': 'faces', 'faces': faces, 'source_material_instances': labels})
        data['bones'].append({'name': bone['name'], 'parent': None, 'pivot': pivot,
                              'rotation': ZERO, 'cubes': cubes})
    expected = {'id': identifier, 'units': {'axes': 'Java model space', 'length': 'model pixels (16 per block)',
                                         'rotation': 'degrees (X then Y then Z)', 'visible_bounds': 'blocks'},
                'data': data}
    # JSON comparison also distinguishes booleans from numeric coordinates.
    if json.dumps(export, sort_keys=True) != json.dumps(expected, sort_keys=True):
        raise ValueError(f'Toolkit export does not match original {kind} geometry')


def block_model(bone):
    px, py, pz = bone['pivot']
    elements = []
    for cube in bone['cubes']:
        x, y, z = cube['origin']
        dx, dy, dz = cube['size']
        # Undo both local pivots and the entity-space basis. Java block space
        # centers X/Z at 8, without baking the block's cardinal permutation.
        cx, cy, cz = cube['pivot']
        start = [8 - px - cx - x - dx, -py - cy - y - dy, 8 + pz + cz + z]
        faces = {}
        for side, (u0, v0, u1, v1) in cube['faces'].items():
            if u0 != u1 and v0 != v1:
                faces[SWAP.get(side, side)] = {'texture': '#' + cube['source_material_instances'][side],
                                              'uv': [u0 / 2, v0 / 2, u1 / 2, v1 / 2]}
        element = {'from': start, 'to': [start[0] + dx, start[1] + dy, start[2] + dz], 'faces': faces}
        if any(cube['rotation']):
            (axis, angle), = [(axis, angle) for axis, angle in zip('xyz', entity_axes(cube['rotation']), strict=True)
                              if angle]
            element['rotation'] = {'origin': [8 - px - cx, -py - cy, 8 + pz + cz], 'axis': axis, 'angle': angle}
        elements.append(element)
    return {'ambientocclusion': False, 'textures': {**{k: f'{NS}:block/{NAME}' for k in MATERIALS},
                                                     'particle': '#pedestal'}, 'elements': elements}


def import_assets(archive, exports):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (r for r in roots if r.endswith(' BP'))
    rp, = (r for r in roots if r.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path))

    block = read_json(f'{bp}/blocks/vb/{NAME}.json')['minecraft:block']
    components = block['components']
    geometry = 'minecraft:geometry'
    floor = components[geometry]
    wall, = [p for p in block['permutations'] if geometry in p['components']]
    if (block['description']['identifier'] != ID or 'minecraft:transformation' in components
            or wall['condition'] != "query.block_state('minecraft:block_face') != 'up'"):
        raise ValueError('Unexpected original candlestick geometry selection')
    bindings = {'floor': floor, 'wall': wall['components'][geometry]}
    outputs = {}
    for kind, export in exports.items():
        op = '==' if kind == 'floor' else '!='
        visibility = {name: f"query.block_state('{NS}:amount') == {n} && "
                      f"query.block_state('minecraft:block_face') {op} 'up'"
                      for n, name in enumerate(MESHES[kind])}
        if bindings[kind] != {'identifier': f'{GEOMETRY}_{kind}', 'bone_visibility': visibility}:
            raise ValueError(f'Unexpected original {kind} geometry selection')
        original, = read_json(f'{rp}/models/blocks/bg/gothic_candlesticks_{kind}.json')['minecraft:geometry']
        validate_export(export, original, kind)
        bones = export['data']['bones'] if 'wall' in exports else export['data']['bones'][:1]
        for bone in bones:
            model = json.dumps(block_model(bone), indent=2, sort_keys=True) + '\n'
            outputs[f"{ASSETS}/models/block/{NAME}_{bone['name']}.json"] = model.encode('utf-8')

    materials = components['minecraft:material_instances']
    expected = {'texture': ID, 'render_method': 'alpha_test_single_sided', 'ambient_occlusion': False}
    if (materials['pedestal'] != expected or materials['candle'] != {**expected, 'face_dimming': True}):
        raise ValueError('Expected the unlit floor materials to share one terrain sprite')
    lit = [p for p in block['permutations'] if 'minecraft:material_instances' in p['components']]
    if len(lit) != 4 or any(
        p['condition'] != f"query.block_state('{NS}:is_lit') && query.block_state('{NS}:amount') == {n}"
        or set(p['components']) != {'minecraft:material_instances', 'minecraft:light_emission'}
        or any(p['components']['minecraft:material_instances'][label]['texture'] != ID for label in MATERIALS)
        for n, p in enumerate(lit)
    ):
        raise ValueError('Expected the lit permutations to keep the same geometry and terrain sprite')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    sprite_path = atlas[materials['pedestal']['texture']]['textures']
    if not isinstance(sprite_path, str):
        raise ValueError('Expected one Gothic Candlestick terrain sprite')
    sprite = archive.read(f'{rp}/{sprite_path}.png')
    if (sprite[:16] != b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR' or sprite[16:24] != struct.pack('>II', 32, 32)):
        raise ValueError('Expected a 32-by-32 Gothic Candlestick PNG')
    return outputs, sprite


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon')
    parser.add_argument('export', type=Path, help='staged Toolkit 0.7.4 floor geometry JSON from export-models')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    parser.add_argument('--wall-export', type=Path,
                        help='staged Toolkit 0.7.4 wall JSON; generate all seven models without writing the existing sprite')
    args = parser.parse_args()
    try:
        exports = {'floor': json.loads(args.export.read_bytes())}
        if args.wall_export is not None:
            exports['wall'] = json.loads(args.wall_export.read_bytes())
        with ZipFile(args.archive) as archive:
            outputs, sprite = import_assets(archive, exports)
        sprite_path = f'{ASSETS}/textures/block/{NAME}.png'
        if args.wall_export is None:
            outputs[sprite_path] = sprite
        elif not (args.output / sprite_path).is_file() or (args.output / sprite_path).read_bytes() != sprite:
            raise ValueError('Expected the original Batch 17 terrain sprite in the output resource root')
        for name, data in outputs.items():
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, TypeError, OSError) as error:
        print(f'Gothic Candlestick import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} static Gothic Candlestick resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
