"""Import Bone Ribs visuals for Java 26.3 from Bedrock and a Toolkit 0.7.3 export.

Run Toolkit export-models with --id geometry.bg_vampirebiome_bone_ribs, then
pass the original archive, the exported JSON, and the Java resource root here.
The importer checks the export against the archive before writing any assets.
This does not register a block or item or implement placement or drops.
"""

import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'bone_ribs'
ID = f'{NS}:{NAME}'
GEOMETRY = f'geometry.{NS}_{NAME}'
ASSETS = f'assets/{NS}'
BLOCK_MODEL = f'{NS}:block/{NAME}'
ITEM_MODEL = f'{NS}:item/{NAME}'
CARDINAL = 'minecraft:cardinal_direction'
TRANSFORM = 'minecraft:transformation'
DIRECTIONS = ('north', 'south', 'east', 'west', 'up', 'down')
SWAP_SIDE = {'east': 'west', 'west': 'east'}
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def blockstate(block):
    description = block['description']
    components = block['components']
    if (description['identifier'] != ID or description['traits'] != {
            'minecraft:placement_direction': {'enabled_states': [CARDINAL]},
            } or description.get('states') or TRANSFORM in components
            or components['minecraft:placement_filter'] != {'conditions': [{'allowed_faces': ['up']}]}):
        raise ValueError('Unexpected Bone Ribs placement or states')
    permutations = {p['condition']: p['components'] for p in block['permutations']}
    if len(block['permutations']) != 4 or len(permutations) != 4:
        raise ValueError('Expected four Bone Ribs cardinal permutations')
    variants = {}
    for face in DIRECTIONS[:4]:
        transform = permutations[f"query.block_state('{CARDINAL}') == '{face}'"]
        x, y, z = transform[TRANSFORM]['rotation']
        if transform != {TRANSFORM: {'rotation': [0, y, 0]}} or x or z or y % 90:
            raise ValueError(f'Expected only a cardinal Y rotation for Bone Ribs: {face}')
        # Same coordinate convention as Skull with Candle. Java blockstate Y
        # rotates in the opposite sense to the source transformation.
        rotation = -y % 360
        variants[f'facing={face}'] = {'model': BLOCK_MODEL, **({'y': rotation} if rotation else {})}
    return {'variants': variants}


def entity_position(position):
    x, y, z = position
    return [-x, -y, z]


def contains_boolean(value):
    # Python equality otherwise accepts JSON booleans in place of 0 or 1.
    if isinstance(value, dict):
        return any(contains_boolean(item) for item in value.values())
    if isinstance(value, list):
        return any(contains_boolean(item) for item in value)
    return isinstance(value, bool)


def validate_export(export, geometry):
    """Compare the Toolkit entity-space representation to the original Bedrock geometry."""
    description = geometry['description']
    bone, = geometry['bones']
    if (set(geometry) != {'description', 'bones'} or description['identifier'] != GEOMETRY
            or (description['texture_width'], description['texture_height']) != (16, 16)
            or set(bone) != {'name', 'pivot', 'cubes'} or len(bone['cubes']) != 12):
        raise ValueError('Unexpected original Bone Ribs geometry or bone transform')
    bx, by, bz = bone['pivot']
    cubes = []
    for cube in bone['cubes']:
        if set(cube) != {'origin', 'size', 'uv'} or set(cube['uv']) != set(DIRECTIONS):
            raise ValueError('Unexpected original Bone Ribs cuboid transform or faces')
        x, y, z = cube['origin']
        dx, dy, _ = cube['size']
        faces = {}
        for direction, face in cube['uv'].items():
            if set(face) != {'uv', 'uv_size'}:
                raise ValueError('Unexpected original Bone Ribs face UV or material')
            u, v = face['uv']
            du, dv = face['uv_size']
            faces[SWAP_SIDE.get(direction, direction)] = [u, v, u + du, v + dv]
        # Unrotated cubes are relative to the bone and use its pivot by default.
        cubes.append({'origin': entity_position([x + dx - bx, y + dy - by, z - bz]),
                      'size': cube['size'], 'faces': faces, 'pivot': [0, 0, 0],
                      'rotation': [0, 0, 0], 'inflate': 0, 'uv_mode': 'faces'})
    data = {k: description[k] for k in ('texture_width', 'texture_height',
                                         'visible_bounds_width', 'visible_bounds_height')}
    data['visible_bounds_offset'] = entity_position(description['visible_bounds_offset'])
    data['bones'] = [{'name': bone['name'], 'parent': None, 'pivot': entity_position(bone['pivot']),
                      'rotation': [0, 0, 0], 'cubes': cubes}]
    if export != {
        'id': GEOMETRY,
        'units': {'axes': 'Java model space', 'length': 'model pixels (16 per block)',
                  'rotation': 'degrees (X then Y then Z)', 'visible_bounds': 'blocks'},
        'data': data,
    } or contains_boolean(export):
        raise ValueError('Toolkit export does not match original Bone Ribs geometry')


def block_model(data, material):
    bone, = data['bones']
    px, py, pz = bone['pivot']
    elements = []
    for cube in bone['cubes']:
        # Add the bone pivot back before converting entity space (-X, -Y, +Z)
        # to block space. No rotation is present; the pivot is not a Y offset.
        x, y, z = (origin + pivot for origin, pivot in zip(cube['origin'], (px, py, pz), strict=True))
        dx, dy, dz = cube['size']
        elements.append({
            'from': [8 - x - dx, -y - dy, z + 8], 'to': [8 - x, -y, z + dz + 8],
            # Both texture axes already span 16 pixels. Do not sort signed endpoints.
            'faces': {SWAP_SIDE.get(side, side): {'texture': '#ribs', 'uv': uv} for side, uv in cube['faces'].items()},
        })
    return {'ambientocclusion': material['ambient_occlusion'],
            'textures': {'ribs': BLOCK_MODEL, 'particle': '#ribs'}, 'elements': elements}


def import_assets(archive, export):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path))

    def sprite(atlas, texture):
        path = read_json(f'{rp}/textures/{atlas}_texture.json')['texture_data'][texture]['textures']
        if not isinstance(path, str):
            raise ValueError(f'Expected one Bone Ribs sprite in the {atlas} atlas')
        png = archive.read(f'{rp}/{path}.png')
        if (png[:16] != b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR'
                or png[16:24] != struct.pack('>II', 16, 16)):
            raise ValueError(f'Expected a 16-by-16 Bone Ribs PNG in the {atlas} atlas')
        return png

    block = read_json(f'{bp}/blocks/vb/nature/{NAME}.json')['minecraft:block']
    components = block['components']
    material = {'texture': ID, 'render_method': 'opaque', 'ambient_occlusion': False}
    if (components['minecraft:geometry'] != {'identifier': GEOMETRY}
            or components['minecraft:material_instances'] != {'*': material}):
        raise ValueError('Unexpected Bone Ribs geometry or terrain binding')
    geometry, = read_json(f'{rp}/models/blocks/bg/{NAME}.json')['minecraft:geometry']
    validate_export(export, geometry)

    item = read_json(f'{bp}/items/bg/{NAME}.json')['minecraft:item']
    item_components = item['components']
    if (item['description']['identifier'] != ID
            or item_components['minecraft:block_placer'] != {'block': ID, 'replace_block_item': True}):
        raise ValueError('Expected the Bone Ribs replacement block item')
    icon = item_components['minecraft:icon']['textures']['default']

    def encode(value):
        return (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    outputs = {
        f'{ASSETS}/blockstates/{NAME}.json': encode(blockstate(block)),
        f'{ASSETS}/models/block/{NAME}.json': encode(block_model(export['data'], material)),
        f'{ASSETS}/textures/block/{NAME}.png': sprite('terrain', material['texture']),
        f'{ASSETS}/items/{NAME}.json': encode({'model': {'type': 'minecraft:model', 'model': ITEM_MODEL}}),
        f'{ASSETS}/models/item/{NAME}.json': encode({
            'parent': 'minecraft:item/generated', 'textures': {'layer0': ITEM_MODEL},
        }),
        f'{ASSETS}/textures/item/{NAME}.png': sprite('item', icon),
    }
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        labels = {}
        for kind, prefix in (('block', f'tile.{ID}.name='), ('item', f'item.{ID}=')):
            matches = [line[len(prefix):] for line in lines if line.startswith(prefix)]
            if len(matches) != 1 or not matches[0].strip():
                raise ValueError(f'Expected a Bone Ribs {kind} name in {locale}')
            labels[f'{kind}.{NS}.{NAME}'] = matches[0]
        outputs[f'assets/vampirebiomes_bone_ribs/lang/{locale.lower()}.json'] = encode(labels)
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon archive')
    parser.add_argument('export', type=Path, help='staged Toolkit 0.7.3 models-only Bone Ribs export JSON')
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
        print(f'Bone Ribs import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual resources for Bone Ribs.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
