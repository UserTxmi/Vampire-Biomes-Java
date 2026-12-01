"""Import the Skull with Candle block model, blockstate, and sprite from Bedrock."""

import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
NAME = 'skull_with_candle'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
MODEL = f'{NS}:block/{NAME}'
CARDINAL = 'minecraft:cardinal_direction'
TRANSFORM = 'minecraft:transformation'


def import_assets(archive):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    block = read_json(f'{bp}/blocks/vb/construction/{NAME}.json')['minecraft:block']
    description = block['description']
    components = block['components']
    if (description['identifier'] != ID or description['traits'] != {
            'minecraft:placement_direction': {'enabled_states': [CARDINAL]},
            } or description['states'] != {f'{NS}:is_lit': [False, True]} or TRANSFORM in components):
        raise ValueError(f'Unexpected placement or states for {ID}')

    variants = {}
    permutations = {p['condition']: p['components'] for p in block['permutations']}
    if (len(block['permutations']) != 5 or len(permutations) != 5
            or permutations.pop(f"query.block_state('{NS}:is_lit')", None) != {'minecraft:light_emission': 15}):
        raise ValueError(f'Expected only lighting to depend on is_lit for {ID}')
    for direction in ('north', 'east', 'south', 'west'):
        transform = permutations[f"query.block_state('{CARDINAL}') == '{direction}'"]
        x, y, z = transform[TRANSFORM]['rotation']
        if transform != {TRANSFORM: {'rotation': [0, y, 0]}} or x or z or y % 90:
            raise ValueError(f'Expected only a cardinal Y rotation for {ID}: {direction}')
        # Java blockstate Y rotates in the opposite sense (as for the Profane Vine).
        rotation = -y % 360
        variants[f'facing={direction}'] = {'model': MODEL, **({'y': rotation} if rotation else {})}

    materials = components['minecraft:material_instances']
    body = {'texture': ID, 'render_method': 'alpha_test', 'ambient_occlusion': False}
    if materials != {'*': body, 'skull': body, 'candle': {**body, 'face_dimming': False}}:
        raise ValueError(f'Unexpected materials for {ID}')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    sprite = atlas[materials['*']['texture']]['textures']
    if not isinstance(sprite, str):
        raise ValueError(f'Expected one terrain sprite for {ID}')
    png = archive.read(f'{rp}/{sprite}.png')
    if (png[:16] != b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR'
            or png[16:24] != struct.pack('>II', 32, 32)):
        raise ValueError(f'Expected a 32-by-32 PNG for {ID}')

    geometries = read_json(f'{rp}/models/blocks/bg/{NAME}.json')['minecraft:geometry']
    geometry, = (g for g in geometries if components['minecraft:geometry'] == {
        'identifier': g['description']['identifier'],
    })
    model = block_model(geometry, materials)

    def encode(value):
        return (json.dumps(value, indent=2, sort_keys=True) + '\n').encode('utf-8')

    return {
        f'{ASSETS}/blockstates/{NAME}.json': encode({'variants': variants}),
        f'{ASSETS}/models/block/{NAME}.json': encode(model),
        f'{ASSETS}/textures/block/{NAME}.png': png,
    }


def block_position(position):
    x, y, z = position
    return [x + 8, y, z + 8]


def block_model(geometry, materials):
    description = geometry['description']
    width, height = description['texture_width'], description['texture_height']
    bone, = geometry['bones']
    if ((width, height) != (32, 32) or set(bone) != {'name', 'pivot', 'cubes'} or bone['name'] != 'root'
            or [len(cube['uv']) for cube in bone['cubes']] != [6, 3, 5, 1, 1]):
        raise ValueError(f'Unexpected geometry or bone transform for {ID}')

    # The source has no per-face overrides: the two tilted skull pieces precede the candle and wick.
    elements = []
    for index, cube in enumerate(bone['cubes']):
        tilted = index < 2
        expected_fields = {'origin', 'size', 'uv'} | ({'rotation', 'pivot'} if tilted else set())
        if set(cube) != expected_fields:
            raise ValueError(f'Unexpected cube transform for {ID}: element {index}')
        faces = {}
        for direction, face in cube['uv'].items():
            if set(face) != {'uv', 'uv_size'}:
                raise ValueError(f'Unexpected face UV or material for {ID}: element {index}, {direction}')
            u, v = face['uv']
            du, dv = face['uv_size']
            faces[direction] = {'texture': '#body', 'uv': [16 * u / width, 16 * v / height,
                                                           16 * (u + du) / width, 16 * (v + dv) / height]}
        element = {
            'from': block_position(cube['origin']),
            'to': block_position([a + b for a, b in zip(cube['origin'], cube['size'], strict=True)]),
            'faces': faces,
        }
        if tilted:
            x, y, z = cube['rotation']
            if y or z:
                raise ValueError(f'Expected an X-axis tilt for {ID}: element {index}')
            element['rotation'] = {'origin': block_position(cube['pivot']), 'axis': 'x', 'angle': x}
        material = materials['skull' if tilted else 'candle']
        if not material.get('face_dimming', True):
            element['shade'] = False
        elements.append(element)
    return {'ambientocclusion': materials['*']['ambient_occlusion'],
            'textures': {'body': MODEL, 'particle': '#body'}, 'elements': elements}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Skull with Candle import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual resources for Skull with Candle.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
