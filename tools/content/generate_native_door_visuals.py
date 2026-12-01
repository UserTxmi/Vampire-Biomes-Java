"""Generate source-backed door half models for Java 26.3.

Usage from the repository root (with local inputs):
  python -B tools/content/generate_native_door_visuals.py ARCHIVE EXPORTS OUTPUT

EXPORTS is the v074 export-models directory containing both door meshes.
OUTPUT is a Java resource root with none of the target paths present.
Each half has a north-basis model for closed, closed_flipped, open and
open_flipped; the original unsuffixed half is closed and unflipped.
For source cardinal direction north/east/south/west, use Java model Y
0/90/180/270 with no UV lock, independent of half and hinge pose.
No blockstates, registration, items, mechanics, or trapdoors are generated.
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
POSES = ('closed', 'closed_flipped', 'open', 'open_flipped')
FACING_Y = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
Y_SIDES = ('north', 'west', 'south', 'east')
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
    def condition(prefix, facing):
        return f"{prefix}{state('upper_block')} && query.block_state('minecraft:cardinal_direction') == '{facing}'"

    conditions = {condition(prefix, facing) for prefix in ('', '!') for facing in FACING_Y}
    visual_permutations = {}
    for perm in block['permutations']:
        components = perm['components']
        if not VISUAL.intersection(components):
            continue
        predicate = perm['condition']
        if predicate not in conditions or predicate in visual_permutations:
            raise ValueError(f'Unexpected or duplicate {family} door visual permutation')
        visual_permutations[predicate] = components
    prefix = '' if half == 'upper' else '!'
    geometry = {'identifier': f'geometry.{NS}_door_{half}', 'bone_visibility': visibility}
    north = visual_permutations[condition(prefix, 'north')]
    transform = {'scale': [1, sy, 1], 'translation': [0, ty, 0]}
    binding = {'texture': f'{NS}:{family}_door_{suffix}', 'render_method': 'opaque'}
    for facing, java_y in FACING_Y.items():
        active = visual_permutations[condition(prefix, facing)]
        expected = dict(transform, rotation=[0, -java_y % 360, 0]) if java_y else transform
        if active['minecraft:geometry'] != geometry or active['minecraft:transformation'] != expected:
            raise ValueError(f'Unexpected {family} {half} {facing} door visual transform or visibility')
        if active['minecraft:material_instances'][material] != binding:
            raise ValueError(f'Unexpected {family} {half} {facing} door material')
    return north['minecraft:transformation'], north['minecraft:material_instances'][material]['texture']


def entity_axes(point):
    x, y, z = point
    return [-x, -y, z]


def validated_bone(geometry, export, half, pose):
    """Validate a reused v074 pose, in pivot-relative entity space."""
    desc = geometry['description']
    material = HALVES[half][1]
    name = f'door_{pose}'
    source, = [b for b in geometry['bones'] if b['name'] == name]
    bone, = [b for b in export['data']['bones'] if b['name'] == name]
    if (sorted(b['name'] for b in geometry['bones']) != [
                'door_closed', 'door_closed_flipped', 'door_open', 'door_open_flipped', 'null']
            or desc['identifier'] != f'geometry.{NS}_door_{half}' or export['id'] != desc['identifier']
            or export['units'] != UNITS or (desc['texture_width'], desc['texture_height']) != (16, 16)
            or set(geometry) != {'description', 'bones'} or not source.keys() <= {'name', 'pivot', 'cubes', 'rotation'}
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
    rotation = entity_axes(source.get('rotation', ZERO))
    if bone != {'name': name, 'parent': None, 'pivot': origin, 'rotation': rotation, 'cubes': cubes}:
        raise ValueError(f'{half} export does not match archive {pose} bone')
    return bone


def bake_elements(bone, transform):
    # Exact quarter-turns keep the planes axis-aligned in Java block space.
    # These are rotations in the export's (-X, -Y, +Z) ENTITY basis.
    turns = {
        (0, 0, 0): (lambda x, y, z: (x, y, z), {}),
        (-90, 0, 0): (lambda x, y, z: (x, z, -y), {'north': 'up', 'south': 'down'}),
        (0, 90, 0): (lambda x, y, z: (z, y, -x), {'north': 'east'}),
        (0, -90, 0): (lambda x, y, z: (-z, y, x), {'north': 'west'}),
    }
    sy, ty = transform['scale'][1], transform['translation'][1]
    _, entity_y, _ = bone['rotation']
    angle = -entity_y
    if bone['rotation'] not in (ZERO, [0, 90, 0], [0, -90, 0]):
        raise ValueError('Unsupported door bone rotation')
    rotate_bone, _ = turns[tuple(bone['rotation'])]
    elements = []
    for cube in bone['cubes']:
        rotate, posed_sides = turns[tuple(cube['rotation'])]
        pivot = [a + b for a, b in zip(bone['pivot'], cube['pivot'], strict=True)]

        def block_point(point):
            if angle:
                local = [a + b for a, b in zip(rotate(*point), cube['pivot'], strict=True)]
                x, y, z = (a + b for a, b in zip(rotate_bone(*local), bone['pivot'], strict=True))
            else:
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
                # The cap's source north face becomes DOWN: Java's DOWN
                # begins at minX/maxZ, which is source U1/V0 after Rx(+90).
                # Other evidenced upper faces reverse V, not U.
                side = {'up': 'down', 'down': 'up'}.get(side, side)
                if side == 'down':
                    u0, u1 = u1, u0
                else:
                    v0, v1 = v1, v0
            face = {'texture': '#door', 'uv': [u0, v0, u1, v1]}
            if angle:
                if side in Y_SIDES:
                    side = Y_SIDES[(Y_SIDES.index(side) + angle // 90) % 4]
                else:
                    # The cap's UV corners rotate with the bone, not with the block facing.
                    face['rotation'] = (angle if side == 'down' else -angle) % 360
            faces[side] = face
        elements.append({'from': list(map(min, zip(a, b))), 'to': list(map(max, zip(a, b))), 'faces': faces})
    return elements


def import_assets(archive, exports, state_models_only=False):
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
        bones = {pose: validated_bone(geometry, export, half, pose) for pose in POSES}
        for family, block in blocks.items():
            transform, sprite_key = active_visual(block, family, half)
            sprite_path = atlas[sprite_key]['textures']
            if not isinstance(sprite_path, str):
                raise ValueError(f'Expected one terrain sprite for {sprite_key}')
            sprite = archive.read(f'{rp}/{sprite_path}.png')
            if not sprite.startswith(PNG_HEADER):
                raise ValueError(f'Expected a 16-by-16 PNG for {sprite_key}')
            name = f'{family}_door_{suffix}'
            for pose, bone in bones.items():
                if state_models_only and pose == 'closed':
                    continue
                model_name = name if pose == 'closed' else f'{name}_{pose}'
                model = {'textures': {'door': f'{NS}:block/{name}', 'particle': '#door'},
                         'elements': bake_elements(bone, transform)}
                outputs[ASSETS / f'models/block/{model_name}.json'] = (json.dumps(model, indent=2) + '\n').encode('utf-8')
            if not state_models_only:
                outputs[ASSETS / f'textures/block/{name}.png'] = sprite
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon')
    parser.add_argument('exports', type=Path, help='directory containing both v074 door mesh JSON exports')
    parser.add_argument('output', type=Path, help='Java resource root; existing targets are rejected')
    parser.add_argument('--state-models-only', action='store_true',
                        help='add only open/flipped models, leaving default models and textures untouched')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, args.exports, args.state_models_only)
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
