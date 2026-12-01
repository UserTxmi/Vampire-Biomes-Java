"""Import static trapdoor models, blockstate bindings and original PNGs.

Usage: python -B tools/content/generate_trapdoor_visuals.py ARCHIVE OUTPUT
OUTPUT is a fresh Java resource root; existing targets are never overwritten.
No item models, registration or gameplay are generated. v074 rejects the
GUI-only item_display_transforms (Toolkit #19); read the block cuboid directly.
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
# Source cardinal names are opposite Java's: native north-open occupies +Z.
FACINGS = {'north': ('south', 0), 'east': ('west', 90), 'south': ('north', 180), 'west': ('east', 270)}
POSES = {('bottom', False): 'bottom', ('top', False): 'top',
         ('bottom', True): 'open_bottom', ('top', True): 'open_top'}
CORNERS = {
    'down': ('001', '000', '100', '101'), 'up': ('010', '011', '111', '110'),
    'north': ('110', '100', '000', '010'), 'south': ('011', '001', '101', '111'),
    'west': ('010', '000', '001', '011'), 'east': ('111', '101', '100', '110'),
}
NORMALS = {'down': (0, -1, 0), 'up': (0, 1, 0), 'north': (0, 0, -1),
           'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0)}
OPEN_SLABS = {'north': (2, 13, 16), 'south': (2, 0, 3), 'east': (0, 0, 3), 'west': (0, 13, 16)}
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
    sprite_key = f'{NS}:{name}'
    if (desc['identifier'] != sprite_key or desc['states'] != {f'{NS}:open': [False, True]}
            or desc['traits'] != {
                'minecraft:placement_direction': {'enabled_states': ['minecraft:cardinal_direction']},
                'minecraft:placement_position': {'enabled_states': ['minecraft:vertical_half']},
            }
            or 'minecraft:transformation' in components or components['minecraft:geometry'] != GEOMETRY
            or components['minecraft:material_instances'] != {'*': {'texture': sprite_key, 'render_method': render_method}}):
        raise ValueError(f'unexpected {family} source block binding')
    return sprite_key


def rotate(point, rotation):
    # Right-handed source turns about X, then Y, then Z. Keep block-edge coordinates exact.
    x, y, z = point
    for axis, angle in enumerate(rotation):
        for _ in range(angle // 90 % 4):
            x, y, z = ((x, -z, y), (z, y, -x), (-y, x, z))[axis]
    return x, y, z


def corner_points(element, side):
    return [tuple(element['to' if bit == '1' else 'from'][i] for i, bit in enumerate(corner))
            for corner in CORNERS[side]]


def posed_element(element, rotation):
    if rotation == [0, 0, 0]:
        return element

    def turn(point):
        return tuple(x + 8 for x in rotate(tuple(x - 8 for x in point), rotation))

    a, b = turn(element['from']), turn(element['to'])
    result = {'from': list(map(min, zip(a, b))), 'to': list(map(max, zip(a, b))), 'faces': {}}
    for side, face in element['faces'].items():
        normal = rotate(NORMALS[side], rotation)
        target = next(name for name, direction in NORMALS.items() if direction == normal)
        corners = [turn(point) for point in corner_points(element, side)]
        # Rotation preserves winding; find the source UV index of each destination
        # corner via a cyclic shift. Keep signed U/V endpoints unchanged.
        shift = corners.index(corner_points(result, target)[0])
        result['faces'][target] = {**face, **({'rotation': shift * 90} if shift else {})}
    return result


def poses(block, element, family):
    permutations = block['permutations']
    by_condition = {p['condition']: p['components'] for p in permutations}
    if len(permutations) != 16 or len(by_condition) != 16:
        raise ValueError(f'expected 16 distinct {family} trapdoor permutations')
    models, bindings = {}, {}
    for (half, opened), suffix in POSES.items():
        rotations = {}
        for facing, (java_facing, _) in FACINGS.items():
            condition = (f"q.block_state('minecraft:vertical_half') == '{half}' && "
                         f"q.block_state('minecraft:cardinal_direction') == '{facing}' && "
                         f"{'' if opened else '!'}q.block_state('{NS}:open')")
            components = by_condition.get(condition, {})
            transform = components.get('minecraft:transformation', {})
            rotation = transform.get('rotation')
            label = ('closed-bottom north' if (half, facing, opened) == ('bottom', 'north', False)
                     else f"{half} {facing} {'open' if opened else 'closed'}")
            if (VISUAL.intersection(components) != {'minecraft:transformation'} or set(transform) != {'rotation'}
                    or not isinstance(rotation, list) or len(rotation) != 3
                    or any(type(a) is not int or a % 90 for a in rotation)
                    or (label == 'closed-bottom north' and rotation != [0, 0, 0])):
                raise ValueError(f'unexpected {family} {label} visual')
            rotated = posed_element(element, rotation)
            axis, low, high = OPEN_SLABS[java_facing] if opened else (1, 13, 16) if half == 'top' else (1, 0, 3)
            if (rotated['from'][axis], rotated['to'][axis]) != (low, high):
                raise ValueError(f'unexpected {family} {label} visual')
            rotations[facing] = rotation
        base = rotations['north']
        models[suffix] = posed_element(element, base)
        # Reuse only when all three oriented local axes match, which also fixes
        # the UV frame; equality of slab bounds alone would allow flipped art.
        for facing, (java_facing, y) in FACINGS.items():
            axes = ((1, 0, 0), (0, 1, 0), (0, 0, 1))
            if any(rotate(rotate(a, base), [0, -y, 0]) != rotate(a, rotations[facing]) for a in axes):
                raise ValueError(f'{family} {suffix} {facing} is not a matching Y-rotated pose')
            key = f'facing={java_facing},half={half},open={str(opened).lower()}'
            bindings[key] = {'model': f'{NS}:block/{family}_trapdoor_{suffix}', **({'y': y} if y else {})}
    return models, bindings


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
        models, bindings = poses(block, element, family)
        for suffix, pose in models.items():
            model = {'textures': {'trapdoor': f'{NS}:block/{name}', 'particle': '#trapdoor'}, 'elements': [pose]}
            outputs[ASSETS / f'models/block/{name}_{suffix}.json'] = (json.dumps(model, indent=2) + '\n').encode('utf-8')
        outputs[ASSETS / f'blockstates/{name}.json'] = (json.dumps({'variants': bindings}, indent=2) + '\n').encode('utf-8')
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
