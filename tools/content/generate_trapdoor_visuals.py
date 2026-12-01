"""Import the north-facing closed-bottom trapdoor models and their source PNGs.

Usage: python -B tools/content/generate_trapdoor_visuals.py ARCHIVE OUTPUT
OUTPUT is a Java resource root; all six targets must be absent. No blockstates,
items, open/top poses or gameplay are generated. v074 rejects the original
geometry's GUI-only item_display_transforms; the block cuboid is read directly.
"""

import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
GEOMETRY = f'geometry.{NS}_trapdoor'
MATERIALS = {'dead': 'opaque', 'profane': 'alpha_test_single_sided', 'plasmatic': 'alpha_test_single_sided'}
CANONICAL = ("q.block_state('minecraft:vertical_half') == 'bottom' && "
             "q.block_state('minecraft:cardinal_direction') == 'north' && "
             f"!q.block_state('{NS}:open')")
VISUAL = {'minecraft:geometry', 'minecraft:material_instances', 'minecraft:transformation'}
PNG_HEADER = b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR' + struct.pack('>II', 16, 16)


def read_element(geometry):
    desc = geometry['description']
    bone, = geometry['bones']
    cube, = bone['cubes']
    if (set(geometry) != {'description', 'bones', 'item_display_transforms'}
            or geometry['item_display_transforms'] != {'gui': {'fit_to_frame': False, 'translation': [0, -0.35, 0]}}
            or desc['identifier'] != GEOMETRY or (desc['texture_width'], desc['texture_height']) != (16, 16)
            or set(bone) != {'name', 'pivot', 'cubes'} or (bone['name'], bone['pivot']) != ('trapdoor', [0, 0, 0])
            or set(cube) != {'origin', 'size', 'uv'} or cube['origin'] != [-8, 0, -8] or cube['size'] != [16, 3, 16]
            or cube['uv'].keys() != {'down', 'up', 'north', 'south', 'east', 'west'}):
        raise ValueError('unexpected source trapdoor geometry')
    faces = {}
    for side, data in cube['uv'].items():
        if set(data) != {'uv', 'uv_size'}:
            raise ValueError(f'unexpected source trapdoor face: {side}')
        u, v = data['uv']
        du, dv = data['uv_size']
        uv = [u, v, u + du, v + dv]
        if not all(0 <= value <= 16 for value in uv) or not du or not dv:
            raise ValueError(f'invalid source trapdoor UV: {side}')
        faces[side] = {'texture': '#trapdoor', 'uv': uv}
    x, y, z = cube['origin']
    start = [x + 8, y, z + 8]
    return {'from': start, 'to': [a + size for a, size in zip(start, cube['size'], strict=True)], 'faces': faces}


def source_binding(block, family, render_method):
    name = f'{family}_trapdoor'
    desc = block['description']
    components = block['components']
    active, = [p['components'] for p in block['permutations'] if p['condition'] == CANONICAL]
    sprite_key = f'{NS}:{name}'
    if (desc['identifier'] != sprite_key or desc['states'] != {f'{NS}:open': [False, True]}
            or desc['traits'] != {
                'minecraft:placement_direction': {'enabled_states': ['minecraft:cardinal_direction']},
                'minecraft:placement_position': {'enabled_states': ['minecraft:vertical_half']},
            }
            or VISUAL.intersection(active) != {'minecraft:transformation'}
            or active['minecraft:transformation'] != {'rotation': [0, 0, 0]}
            or 'minecraft:transformation' in components or components['minecraft:geometry'] != GEOMETRY
            or components['minecraft:material_instances'] != {'*': {'texture': sprite_key, 'render_method': render_method}}):
        raise ValueError(f'unexpected {family} closed-bottom north visual')
    return sprite_key


def import_assets(archive):
    roots = {n.split('/', 1)[0] for n in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))
    geometry, = json.loads(archive.read(f'{rp}/models/blocks/bg/trapdoor.json'))['minecraft:geometry']
    element = read_element(geometry)
    atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
    outputs = {}
    for family, render_method in MATERIALS.items():
        name = f'{family}_trapdoor'
        block = json.loads(archive.read(f'{bp}/blocks/vb/{family}/trapdoor.json'))['minecraft:block']
        sprite_key = source_binding(block, family, render_method)
        sprite_path = atlas[sprite_key]['textures']
        if not isinstance(sprite_path, str):
            raise ValueError(f'expected one terrain sprite for {sprite_key}')
        sprite = archive.read(f'{rp}/{sprite_path}.png')
        if not sprite.startswith(PNG_HEADER):
            raise ValueError(f'expected a 16-by-16 PNG for {sprite_key}')
        model = {'textures': {'trapdoor': f'{NS}:block/{name}', 'particle': '#trapdoor'}, 'elements': [element]}
        outputs[ASSETS / f'models/block/{name}_bottom.json'] = (json.dumps(model, indent=2) + '\n').encode('utf-8')
        outputs[ASSETS / f'textures/block/{name}.png'] = sprite
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='original Bedrock .mcaddon')
    parser.add_argument('output', type=Path, help='Java resource root with no existing targets')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive)
        for relative in sorted(outputs):
            path = args.output / relative
            if path.exists() or path.is_symlink():
                raise ValueError(f'output already exists: {relative.as_posix()}')
        for relative, data in sorted(outputs.items()):
            path = args.output / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open('xb') as out:
                out.write(data)
    except (BadZipFile, KeyError, TypeError, ValueError, OSError) as error:
        print(f'Trapdoor import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} static trapdoor resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
