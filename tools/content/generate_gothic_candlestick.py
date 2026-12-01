"""Import the Toolkit 0.7.4 Gothic Candlestick floor ground_0 model for Java 26.3.

This is the unlit floor geometry before the block's cardinal permutation
transforms. No wall or other amounts, blockstate, item, registration, lighting,
collision, cutout render setup, recipe, or scripted behavior is generated.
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
GEOMETRY = f'geometry.{NS}_{NAME}_floor'
ASSETS = f'assets/{NS}'
SWAP = {'east': 'west', 'west': 'east'}
ZERO = [0, 0, 0]
MATERIALS = {'pedestal', 'candle'}


def entity_axes(vector):
    x, y, z = vector
    return [-x, -y, z]


def subtract(a, b):
    return [x - y for x, y in zip(a, b, strict=True)]


def validate_export(export, original):
    """Check the intermediate independently against the archived geometry."""
    desc = original['description']
    data = {key: desc[key] for key in ('texture_width', 'texture_height',
                                     'visible_bounds_width', 'visible_bounds_height')}
    data['visible_bounds_offset'] = entity_axes(desc['visible_bounds_offset'])
    data['bones'] = []
    if (desc['identifier'] != GEOMETRY or (data['texture_width'], data['texture_height']) != (32, 32)
            or [b['name'] for b in original['bones']] != [f'ground_{n}' for n in range(4)]):
        raise ValueError('Unexpected original floor geometry')
    for bone in original['bones']:
        if set(bone) != {'name', 'pivot', 'cubes'}:
            raise ValueError('Unexpected original floor bone transform')
        pivot = entity_axes(bone['pivot'])
        cubes = []
        for cube in bone['cubes']:
            if set(cube) not in ({'origin', 'size', 'uv'}, {'origin', 'size', 'uv', 'pivot', 'rotation'}):
                raise ValueError('Unexpected original floor cube fields')
            if bone['name'] == 'ground_0' and 'rotation' in cube:
                raise ValueError('Unexpected original ground_0 cube transform')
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
    expected = {'id': GEOMETRY, 'units': {'axes': 'Java model space', 'length': 'model pixels (16 per block)',
                                         'rotation': 'degrees (X then Y then Z)', 'visible_bounds': 'blocks'},
                'data': data}
    # JSON comparison also distinguishes booleans from numeric coordinates.
    if json.dumps(export, sort_keys=True) != json.dumps(expected, sort_keys=True):
        raise ValueError('Toolkit export does not match original floor geometry')


def block_model(data):
    bone = data['bones'][0]
    px, py, pz = bone['pivot']
    elements = []
    for cube in bone['cubes']:
        x, y, z = cube['origin']
        dx, dy, dz = cube['size']
        # Undo the entity-space bone-local offset and basis. Java block space
        # centers X/Z at 8; the untransformed source floor is already at Y=0.
        start = [8 - px - x - dx, -py - y - dy, 8 + pz + z]
        faces = {}
        for side, (u0, v0, u1, v1) in cube['faces'].items():
            if u0 != u1 and v0 != v1:
                faces[SWAP.get(side, side)] = {'texture': '#' + cube['source_material_instances'][side],
                                              'uv': [u0 / 2, v0 / 2, u1 / 2, v1 / 2]}
        elements.append({'from': start, 'to': [start[0] + dx, start[1] + dy, start[2] + dz], 'faces': faces})
    return {'ambientocclusion': False, 'textures': {**{k: f'{NS}:block/{NAME}' for k in MATERIALS},
                                                     'particle': '#pedestal'}, 'elements': elements}


def import_assets(archive, export):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (r for r in roots if r.endswith(' BP'))
    rp, = (r for r in roots if r.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path))

    block = read_json(f'{bp}/blocks/vb/{NAME}.json')['minecraft:block']
    components = block['components']
    binding = components['minecraft:geometry']
    visibility = {f'ground_{n}': f"query.block_state('{NS}:amount') == {n} && "
                  "query.block_state('minecraft:block_face') == 'up'" for n in range(4)}
    if (block['description']['identifier'] != ID or binding != {'identifier': GEOMETRY, 'bone_visibility': visibility}
            or 'minecraft:transformation' in components):
        raise ValueError('Unexpected original floor geometry selection')
    original, = read_json(f'{rp}/models/blocks/bg/gothic_candlesticks_floor.json')['minecraft:geometry']
    validate_export(export, original)

    materials = components['minecraft:material_instances']
    expected = {'texture': ID, 'render_method': 'alpha_test_single_sided', 'ambient_occlusion': False}
    if (materials['pedestal'] != expected or materials['candle'] != {**expected, 'face_dimming': True}):
        raise ValueError('Expected the unlit floor materials to share one terrain sprite')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    sprite_path = atlas[materials['pedestal']['texture']]['textures']
    if not isinstance(sprite_path, str):
        raise ValueError('Expected one Gothic Candlestick terrain sprite')
    sprite = archive.read(f'{rp}/{sprite_path}.png')
    if (sprite[:16] != b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR' or sprite[16:24] != struct.pack('>II', 32, 32)):
        raise ValueError('Expected a 32-by-32 Gothic Candlestick PNG')
    model = json.dumps(block_model(export['data']), indent=2, sort_keys=True) + '\n'
    return {f'{ASSETS}/models/block/{NAME}_ground_0.json': model.encode('utf-8'),
            f'{ASSETS}/textures/block/{NAME}.png': sprite}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon')
    parser.add_argument('export', type=Path, help='staged Toolkit 0.7.4 floor geometry JSON from export-models')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, json.loads(args.export.read_bytes()))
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
