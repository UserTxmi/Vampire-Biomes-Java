"""Import the five Ritual Fountain models, textures, and names from Bedrock."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'ritual_fountain'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
MODEL = f'{NS}:block/{NAME}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def element(cube):
    if set(cube) != {'origin', 'size', 'uv'}:
        raise ValueError('Expected an untransformed Ritual Fountain cube')
    x, y, z = cube['origin']
    dx, dy, dz = cube['size']
    faces = {}
    for name, uv in cube['uv'].items():
        u, v = uv['uv']
        du, dv = uv['uv_size']
        if du and dv:
            faces[name] = {'texture': '#fountain', 'uv': [u / 4, v / 4, (u + du) / 4, (v + dv) / 4]}
    return {'from': [x + 8, y, z + 8], 'to': [x + dx + 8, y + dy, z + dz + 8], 'faces': faces}


def import_assets(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    outputs = {}

    def emit(path, data):
        outputs[path] = (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/construction/{NAME}.json')['minecraft:block']
    desc = block['description']
    levels = desc['states'][f'{NS}:liquid_level']
    components = block['components']
    geometry_ref = components['minecraft:geometry']
    if (desc['identifier'] != ID or levels != list(range(5))
            or geometry_ref['bone_visibility'] != {
                f'liquid_{level}': f"query.block_state('{NS}:liquid_level') == {level}" for level in levels
            } or any({'minecraft:geometry', 'minecraft:transformation'} & perm['components'].keys()
                     for perm in block['permutations'])):
        raise ValueError('Unexpected Ritual Fountain geometry selection')
    geometry, = read_json(f'{rp}/models/blocks/bg/{NAME}.json')['minecraft:geometry']
    desc = geometry['description']
    bones = geometry['bones']
    if (desc['identifier'] != geometry_ref['identifier']
            or (desc['texture_width'], desc['texture_height']) != (64, 64)
            or [bone['name'] for bone in bones] != [NAME, *(f'liquid_{level}' for level in levels)]
            or any(set(bone) != {'name', 'pivot', 'cubes'} or bone['pivot'] != [0, 0, 0] for bone in bones)):
        raise ValueError('Unexpected Ritual Fountain geometry or transforms')

    material = components['minecraft:material_instances']
    particle = components['minecraft:destruction_particles']['texture']
    if material != {'*': {'texture': ID, 'render_method': 'alpha_test'}} or particle != f'{NS}:runic_block':
        raise ValueError('Unexpected Ritual Fountain materials')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    for texture in (ID, particle):
        sprite = atlas[texture]['textures']
        if not isinstance(sprite, str):
            raise ValueError(f'Expected one terrain atlas texture for {texture}')
        outputs[f'{ASSETS}/textures/block/{texture.split(":", 1)[1]}.png'] = archive.read(f'{rp}/{sprite}.png')

    shell, *liquids = bones
    for level, liquid in zip(levels, liquids, strict=True):
        emit(f'{ASSETS}/models/block/{NAME}_{level}.json', {
            'textures': {'fountain': MODEL, 'particle': f'{NS}:block/runic_block'},
            'elements': [element(cube) for cube in shell['cubes'] + liquid['cubes']],
        })
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {
        f'liquid_level={level}': {'model': f'{MODEL}_{level}'} for level in levels
    }})
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': f'{MODEL}_0'}})
    prefix = f'tile.{ID}.name='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        emit(f'assets/vampirebiomes_{NAME}/lang/{locale.lower()}.json', {f'block.{NS}.{NAME}': label})
    return outputs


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
        print(f'Ritual Fountain import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for the Ritual Fountain.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
