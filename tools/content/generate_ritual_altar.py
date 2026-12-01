"""Adapt the staged Toolkit 0.7.3 Ritual Altar geometry to Java 26.3 block assets.

Pass the original .mcaddon, the separate models-only export JSON, and a Java
resource root. The build uses the resulting three files, not these inputs.
Reuses four exported cuboids and all 20 directed UV rectangles. The source
block supplies the material and state selection; the terrain atlas supplies
the exact 32x32 block sprite. All 16 states use one model. No item or gameplay.
"""

import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'ritual_altar'
ID = f'{NS}:{NAME}'
GEOMETRY = f'geometry.{NS}_{NAME}'
ASSETS = f'assets/{NS}'
MODEL = f'{NS}:block/{NAME}'
ZERO = [0, 0, 0]
SWAP_SIDE = {'east': 'west', 'west': 'east'}
DIRECTIONS = {'north', 'east', 'south', 'west', 'up', 'down'}


def import_assets(archive, export):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path))

    block = read_json(f'{bp}/blocks/vb/construction/{NAME}.json')['minecraft:block']
    components = block['components']
    visual = {'minecraft:geometry', 'minecraft:material_instances', 'minecraft:transformation'}
    if (block['description']['identifier'] != ID or 'traits' in block['description']
            or components['minecraft:geometry'] != GEOMETRY or 'minecraft:transformation' in components
            or any(visual & perm['components'].keys() for perm in block['permutations'])):
        raise ValueError('Expected one fixed visual model for all Ritual Altar states')

    geometry, = read_json(f'{rp}/models/blocks/bg/{NAME}.json')['minecraft:geometry']
    bone, = geometry['bones']
    dimensions = (geometry['description']['texture_width'], geometry['description']['texture_height'])
    if (geometry['description']['identifier'] != GEOMETRY or dimensions != (32, 32)
            or set(geometry) != {'description', 'bones'}
            or set(bone) != {'name', 'pivot', 'cubes'} or bone['name'] != NAME or bone['pivot'] != ZERO):
        raise ValueError('Unexpected original Ritual Altar geometry or bone transforms')
    validate_export(export, geometry['description'], bone)

    # Neither the block's wildcard material nor terrain binding is in a models-only export.
    materials = components['minecraft:material_instances']
    if materials != {'*': {'texture': ID, 'render_method': 'alpha_test'}}:
        raise ValueError('Expected one alpha-test material for the Ritual Altar')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    sprite_path = atlas[materials['*']['texture']]['textures']
    if not isinstance(sprite_path, str):
        raise ValueError('Expected one Ritual Altar terrain sprite')
    sprite = archive.read(f'{rp}/{sprite_path}.png')
    if (sprite[:16] != b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR'
            or sprite[16:24] != struct.pack('>II', *dimensions)):
        raise ValueError('Expected a 32-by-32 Ritual Altar PNG')

    def encode(value):
        return (json.dumps(value, indent=2, sort_keys=True) + '\n').encode('utf-8')

    return {
        f'{ASSETS}/blockstates/{NAME}.json': encode({'variants': {'': {'model': MODEL}}}),
        f'{ASSETS}/models/block/{NAME}.json': encode(block_model(export['data'])),
        f'{ASSETS}/textures/block/{NAME}.png': sprite,
    }


def validate_export(export, description, bone):
    """Independently parse the original and check the staged entity-space representation."""
    cubes = []
    for cube in bone['cubes']:
        if set(cube) != {'origin', 'size', 'uv'}:
            raise ValueError('Unexpected original Ritual Altar cube transform')
        x, y, z = cube['origin']
        dx, dy, _ = cube['size']
        faces = {}
        for direction, face in cube['uv'].items():
            if direction not in DIRECTIONS or set(face) != {'uv', 'uv_size'}:
                raise ValueError('Unexpected original Ritual Altar face UV or material')
            u, v = face['uv']
            du, dv = face['uv_size']
            faces[SWAP_SIDE.get(direction, direction)] = [u, v, u + du, v + dv]
        cubes.append({'origin': [-x - dx, -y - dy, z], 'size': cube['size'], 'faces': faces,
                      'pivot': ZERO, 'rotation': ZERO, 'inflate': 0, 'uv_mode': 'faces'})
    data = {key: description[key] for key in (
        'texture_width', 'texture_height', 'visible_bounds_width', 'visible_bounds_height',
    )}
    x, y, z = description['visible_bounds_offset']
    data['visible_bounds_offset'] = [-x, -y, z]
    data['bones'] = [{'name': bone['name'], 'parent': None, 'pivot': ZERO, 'rotation': ZERO, 'cubes': cubes}]
    if export != {
        'id': GEOMETRY,
        'units': {'axes': 'Java model space', 'length': 'model pixels (16 per block)',
                  'rotation': 'degrees (X then Y then Z)', 'visible_bounds': 'blocks'},
        'data': data,
    }:
        raise ValueError('Toolkit export does not match original altar geometry')


def block_model(data):
    # The validated export uses Java ENTITY space (-X, -Y, +Z relative to
    # Bedrock). Reverse that basis, then center X/Z at 8 for Java BLOCK space.
    # Bounds in blocks are entity culling metadata, not block geometry.
    width, height = data['texture_width'], data['texture_height']
    elements = []
    for cube in data['bones'][0]['cubes']:
        x, y, z = cube['origin']
        dx, dy, dz = cube['size']
        faces = {}
        for side, (u0, v0, u1, v1) in cube['faces'].items():
            faces[SWAP_SIDE.get(side, side)] = {
                'texture': '#altar', 'uv': [16 * u0 / width, 16 * v0 / height, 16 * u1 / width, 16 * v1 / height],
            }
        elements.append({'from': [8 - x - dx, -y - dy, z + 8], 'to': [8 - x, -y, z + dz + 8], 'faces': faces})
    return {'textures': {'altar': MODEL, 'particle': '#altar'}, 'elements': elements}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon archive')
    parser.add_argument('export', type=Path, help='staged Toolkit 0.7.3 models-only altar export JSON')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, json.loads(args.export.read_bytes()))
        for name, payload in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, TypeError, OSError) as error:
        print(f'Ritual Altar import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} block resources for the Ritual Altar.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
