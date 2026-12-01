"""Generate closed, unflipped, north-facing door halves for Java 26.3.

Usage from the repository root (with local inputs):
  python -B tools/content/generate_native_door_visuals.py ARCHIVE EXPORTS OUTPUT

EXPORTS is the v074 export-models directory containing both door meshes.
OUTPUT is a Java resource root with none of the 12 target paths present.
This static slice does not generate other facings, open/flipped hinges,
blockstates, registration, items, mechanics, or trapdoors.
"""

import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
ASSETS = Path(f'assets/{NS}')
FAMILIES = ('dead', 'profane', 'plasmatic')
HALVES = {'lower': ('bottom', 'bottom_half', 2, 0.5), 'upper': ('top', 'upper_half', -2, -0.5)}
ZERO = [0, 0, 0]
SWAP_SIDE = {'east': 'west', 'west': 'east'}
DIRECTIONS = {'north', 'south', 'east', 'west', 'up', 'down'}
VISUAL = {'minecraft:geometry', 'minecraft:material_instances', 'minecraft:transformation'}
UNITS = {'axes': 'Java model space', 'length': 'model pixels (16 per block)',
         'rotation': 'degrees (X then Y then Z)', 'visible_bounds': 'blocks'}
PNG_HEADER = b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR' + struct.pack('>II', 16, 16)


def state(name):
    return f"q.block_state('{NS}:{name}_bit')"


def active_visual(block, family, half):
    """Recognize the source's visual conditions rather than infer from file names."""
    desc = block['description']
    if (desc['identifier'] != f'{NS}:{family}_door'
            or desc['states'] != {f'{NS}:{key}_bit': [False, True] for key in ('open', 'upper_block', 'door_hinge')}
            or desc['traits'] != {'minecraft:placement_direction': {'enabled_states': ['minecraft:cardinal_direction']}}):
        raise ValueError(f'Unexpected {family} door state declaration')
    suffix, material, sy, ty = HALVES[half]
    visibility = {'null': False}
    for opened, action in ((False, 'closed'), (True, 'open')):
        for flipped, hinge in ((False, ''), (True, '_flipped')):
            visibility[f'door_{action}{hinge}'] = (('' if opened else '!') + state('open') + ' && '
                                                 + ('' if flipped else '!') + state('door_hinge'))
    conditions = {
        f"{prefix}{state('upper_block')} && query.block_state('minecraft:cardinal_direction') == '{facing}'"
        for prefix in ('', '!') for facing in ('north', 'south', 'east', 'west')
    }
    visual_permutations = {}
    for perm in block['permutations']:
        components = perm['components']
        if not VISUAL.intersection(components):
            continue
        condition = perm['condition']
        if condition not in conditions or condition in visual_permutations:
            raise ValueError(f'Unexpected or duplicate {family} door visual permutation')
        visual_permutations[condition] = components
    prefix = '' if half == 'upper' else '!'
    active = visual_permutations[f"{prefix}{state('upper_block')} && query.block_state('minecraft:cardinal_direction') == 'north'"]
    geometry_id = f'geometry.{NS}_door_{half}'
    transform = active['minecraft:transformation']
    if (active['minecraft:geometry'] != {'identifier': geometry_id, 'bone_visibility': visibility}
            or transform != {'scale': [1, sy, 1], 'translation': [0, ty, 0]}):
        raise ValueError(f'Unexpected {family} {half} door visual transform or visibility')
    binding = active['minecraft:material_instances'][material]
    if binding != {'texture': f'{NS}:{family}_door_{suffix}', 'render_method': 'opaque'}:
        raise ValueError(f'Unexpected {family} {half} door material')
    return transform, binding['texture']


def entity_axes(point):
    x, y, z = point
    return [-x, -y, z]


def validated_bone(geometry, export, half):
    """Validate the reused v074 closed bone, in pivot-relative entity space."""
    desc = geometry['description']
    material = HALVES[half][1]
    source, = [b for b in geometry['bones'] if b['name'] == 'door_closed']
    bone, = [b for b in export['data']['bones'] if b['name'] == 'door_closed']
    if (sorted(b['name'] for b in geometry['bones']) != [
                'door_closed', 'door_closed_flipped', 'door_open', 'door_open_flipped', 'null']
            or desc['identifier'] != f'geometry.{NS}_door_{half}' or export['id'] != desc['identifier']
            or export['units'] != UNITS or (desc['texture_width'], desc['texture_height']) != (16, 16)
            or set(geometry) != {'description', 'bones'} or set(source) != {'name', 'pivot', 'cubes'}
            or any(export['data'][key] != desc[key] for key in ('texture_width', 'texture_height'))):
        raise ValueError(f'Unexpected {half} door mesh metadata')
    origin = entity_axes(source['pivot'])
    cubes = []
    for cube in source['cubes']:
        if not cube.keys() <= {'origin', 'size', 'uv', 'pivot', 'rotation'}:
            raise ValueError(f'Unsupported {half} door cube fields')
        x, y, z = cube['origin']
        dx, dy, _ = cube['size']
        pivot = entity_axes(cube.get('pivot', source['pivot']))
        faces = {}
        for side, face in cube['uv'].items():
            if (side not in DIRECTIONS or set(face) != {'uv', 'uv_size', 'material_instance'}
                    or face['material_instance'] != material):
                raise ValueError(f'Unexpected {half} door source face or material label')
            u, v = face['uv']
            du, dv = face['uv_size']
            faces[SWAP_SIDE.get(side, side)] = [u, v, u + du, v + dv]
        cubes.append({
            'origin': [a - b for a, b in zip([-x - dx, -y - dy, z], pivot, strict=True)],
            'size': cube['size'], 'pivot': [a - b for a, b in zip(pivot, origin, strict=True)],
            'rotation': entity_axes(cube.get('rotation', ZERO)), 'inflate': 0, 'uv_mode': 'faces',
            'faces': faces, 'source_material_instances': dict.fromkeys(faces, material),
        })
    if bone != {'name': 'door_closed', 'parent': None, 'pivot': origin, 'rotation': ZERO, 'cubes': cubes}:
        raise ValueError(f'{half} export does not match archive closed bone')
    return bone


def bake_elements(bone, transform):
    # Exact quarter-turns keep the planes axis-aligned in Java block space.
    # These are rotations in the export's (-X, -Y, +Z) ENTITY basis.
    turns = {
        (0, 0, 0): (lambda x, y, z: (x, y, z), {}),
        (-90, 0, 0): (lambda x, y, z: (x, z, -y), {'south': 'down'}),
        (0, 90, 0): (lambda x, y, z: (z, y, -x), {'north': 'east'}),
        (0, -90, 0): (lambda x, y, z: (-z, y, x), {'north': 'west'}),
    }
    sy, ty = transform['scale'][1], transform['translation'][1]
    elements = []
    for cube in bone['cubes']:
        rotate, posed_sides = turns[tuple(cube['rotation'])]
        pivot = [a + b for a, b in zip(bone['pivot'], cube['pivot'], strict=True)]

        def block_point(point):
            x, y, z = (a + b for a, b in zip(rotate(*point), pivot, strict=True))
            # Undo the entity basis and scale about the center of the block.
            # Round away float cancellation noise, not the source's .001 offsets.
            return [round(value, 9) for value in (8 - x, 8 + (-y - 8) * sy + 16 * ty, 8 + z)]

        a = block_point(cube['origin'])
        b = block_point([p + d for p, d in zip(cube['origin'], cube['size'], strict=True)])
        faces = {}
        for side, (u0, v0, u1, v1) in cube['faces'].items():
            side = SWAP_SIDE.get(side, side)
            side = posed_sides.get(side, side)
            if sy < 0:
                # Reflection swaps cap normals and reverses V corner order on
                # both the side planes and the quarter-turned cap. Keep U directed.
                side = {'up': 'down', 'down': 'up'}.get(side, side)
                v0, v1 = v1, v0
            faces[side] = {'texture': '#door', 'uv': [u0, v0, u1, v1]}
        elements.append({'from': list(map(min, zip(a, b))), 'to': list(map(max, zip(a, b))), 'faces': faces})
    return elements


def import_assets(archive, exports):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path))

    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    blocks = {family: read_json(f'{bp}/blocks/vb/{family}/door.json')['minecraft:block'] for family in FAMILIES}
    outputs = {}
    for half, (suffix, _, _, _) in HALVES.items():
        geometry, = read_json(f'{rp}/models/blocks/bg/door_{half}.json')['minecraft:geometry']
        export = json.loads((exports / f'geometry.{NS}_door_{half}.json').read_bytes())
        bone = validated_bone(geometry, export, half)
        for family, block in blocks.items():
            transform, sprite_key = active_visual(block, family, half)
            sprite_path = atlas[sprite_key]['textures']
            if not isinstance(sprite_path, str):
                raise ValueError(f'Expected one terrain sprite for {sprite_key}')
            sprite = archive.read(f'{rp}/{sprite_path}.png')
            if not sprite.startswith(PNG_HEADER):
                raise ValueError(f'Expected a 16-by-16 PNG for {sprite_key}')
            name = f'{family}_door_{suffix}'
            model = {'textures': {'door': f'{NS}:block/{name}', 'particle': '#door'},
                     'elements': bake_elements(bone, transform)}
            outputs[ASSETS / f'models/block/{name}.json'] = (json.dumps(model, indent=2) + '\n').encode('utf-8')
            outputs[ASSETS / f'textures/block/{name}.png'] = sprite
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon')
    parser.add_argument('exports', type=Path, help='directory containing both v074 door mesh JSON exports')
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
        print(f'Door visual import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} static door resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
