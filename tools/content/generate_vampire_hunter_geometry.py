"""Convert the active Bedrock Vampire Hunter geometry to renderer-ready local coordinates."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


MODEL = 'assets/bg_vampirebiome/models/entity/vampire_hunter.json'
ZERO = [0, 0, 0]


def import_geometry(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    rp, = sorted(root for root in roots if root.endswith(' RP'))

    def read(path):
        return json.loads(archive.read(f'{rp}/{path}').decode('utf-8-sig'))

    client = read('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']
    controller_id, = client['render_controllers']
    controller = read('render_controllers/vb/vampire_hunter.json')['render_controllers'][controller_id]
    if (client['identifier'] != 'bg_vampirebiome:vampire_hunter'
            or controller['geometry'] != 'Array.geo[query.skin_id]'
            or controller['arrays']['geometries']['Array.geo'] != ['Geometry.default']):
        raise ValueError('Unexpected Vampire Hunter geometry controller mapping')
    geometry_id = client['geometry']['default']
    source, = (geometry for geometry in read('models/entity/bg/vampire_hunter.json')['minecraft:geometry']
               if geometry['description']['identifier'] == geometry_id)

    bones = []
    pivots = {}
    for bone in source['bones']:
        if set(bone) - {'name', 'parent', 'pivot', 'rotation', 'locators', 'cubes'}:
            raise ValueError(f"Unsupported properties on bone {bone['name']}")
        name, pivot, parent = bone['name'], bone['pivot'], bone.get('parent')
        if name in pivots or (parent is None and bones) or (parent is not None and parent not in pivots):
            raise ValueError(f'Invalid bone hierarchy at {name}')
        bones.append({
            'name': name, 'parent': parent,
            'pivot': pivot if parent is None else relative(pivot, pivots[parent]),
            'rotation': bone.get('rotation', ZERO),
            'locators': {name: relative(point, pivot) for name, point in bone.get('locators', {}).items()},
            'cubes': [convert_cube(cube, pivot) for cube in bone.get('cubes', [])],
        })
        pivots[name] = pivot
    description = source['description']
    return {'texture_size': [description['texture_width'], description['texture_height']], 'bones': bones}


def relative(point, origin):
    return [round(a - b, 6) for a, b in zip(point, origin, strict=True)]


def convert_cube(cube, bone_pivot):
    if set(cube) - {'origin', 'size', 'pivot', 'rotation', 'inflate', 'uv'}:
        raise ValueError('Unsupported Vampire Hunter cube properties')
    faces = {}
    for direction, bounds in cube['uv'].items():
        if set(bounds) != {'uv', 'uv_size'}:
            raise ValueError(f'Unsupported Vampire Hunter face properties on {direction}')
        u, v = bounds['uv']
        du, dv = bounds['uv_size']
        faces[direction] = [u, v, u + du, v + dv]
    return {
        'origin': relative(cube['origin'], bone_pivot), 'size': cube['size'],
        'pivot': relative(cube['pivot'], bone_pivot) if 'pivot' in cube else ZERO,
        'rotation': cube.get('rotation', ZERO), 'inflate': cube.get('inflate', 0), 'faces': faces,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            model = import_geometry(archive)
        payload = (json.dumps(model, indent=2, sort_keys=True) + '\n').encode('utf-8')
        path = args.output / MODEL
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Vampire Hunter geometry import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported Vampire Hunter geometry: {MODEL}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
