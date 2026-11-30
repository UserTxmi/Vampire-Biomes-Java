"""Import Decorated Runic Block visual assets from Bedrock."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'runic_block_cloth'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
MODEL = f'{NS}:block/{NAME}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')
FACE_ROLES = {'up': 'top', 'down': 'bottom', 'north': 'side', 'south': 'side', 'west': 'side', 'east': 'side'}
SPRITES = {'top': NAME + '_top', 'side': NAME + '_side', 'bottom': 'runic_block'}


def import_assets(archive, shared_sprite):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))
    raw = archive.read(f'{bp}/blocks/vb/construction/runic_cloth.json').decode('utf-8-sig')
    # This source member has whole-line comments, not general JSONC syntax.
    block = json.loads('\n'.join(line for line in raw.splitlines()
                                if not line.lstrip().startswith('//')))['minecraft:block']
    description = block['description']
    components = block['components']
    if (description['identifier'] != ID or description['traits'] != {
            'minecraft:placement_position': {'enabled_states': ['minecraft:block_face']},
        } or components['minecraft:geometry'] != 'minecraft:geometry.full_block'
            or components['minecraft:material_instances'] != {
                face: {'texture': f'{NS}:{SPRITES[role]}', 'render_method': 'opaque'}
                for face, role in (('*', 'side'), ('up', 'top'), ('down', 'bottom'))
            }):
        raise ValueError(f'Unexpected identifier, placement trait, geometry, or materials for {ID}')

    # Use the base Runic Block's Java transform convention, with distinct ends on this cube.
    horizontal = {
        'north': ([90, 0, 0], {'x': 90}), 'south': ([90, 0, 0], {'x': 90}),
        'east': ([0, 90, -90], {'x': 90, 'y': 90}), 'west': ([0, 90, -90], {'x': 90, 'y': 90}),
    }
    expected = {f"query.block_state('minecraft:block_face') == '{face}'": {
        'minecraft:transformation': {'rotation': source},
    } for face, (source, _) in horizontal.items()}
    expected.update({
        f"query.block_state('{NS}:accepts_offers')": {
            'minecraft:tick': {'interval_range': [0, 0], 'looping': True},
        },
        f"q.block_state('{NS}:undestroyable')": {
            'minecraft:destructible_by_explosion': False,
            'minecraft:movable': {'movement_type': 'immovable'},
            'minecraft:destructible_by_mining': False,
        },
    })
    permutations = block['permutations']
    if len(permutations) != len(expected) or {p['condition']: p['components'] for p in permutations} != expected:
        raise ValueError(f'Unexpected permutations for {ID}')

    atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
    flipbooks = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
    outputs = {}
    for role, name in SPRITES.items():
        key = f'{NS}:{name}'
        texture = atlas[key]['textures']
        if not isinstance(texture, str) or any(entry.get('atlas_tile') == key
                                               or entry.get('flipbook_texture') == texture for entry in flipbooks):
            raise ValueError(f'Expected one static terrain texture for {key}')
        png = archive.read(f'{rp}/{texture}.png')
        if role == 'bottom':
            if shared_sprite.read_bytes() != png or shared_sprite.with_suffix('.png.mcmeta').exists():
                raise ValueError(f'Fountain-owned texture is not the static source sprite: {shared_sprite}')
        else:
            outputs[f'{ASSETS}/textures/block/{name}.png'] = png

    def emit(path, data):
        outputs[path] = (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    textures = {role: f'{NS}:block/{name}' for role, name in SPRITES.items()}
    emit(f'{ASSETS}/models/block/{NAME}.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': textures})
    faces = {face: {'texture': '#' + role, 'cullface': face} for face, role in FACE_ROLES.items()}
    faces['up']['rotation'] = 180
    emit(f'{ASSETS}/models/block/{NAME}_horizontal.json', {
        'parent': 'minecraft:block/block', 'textures': {**textures, 'particle': '#side'},
        'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}],
    })
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {
        'facing=up': {'model': MODEL}, 'facing=down': {'model': MODEL},
        **{f'facing={face}': {'model': MODEL + '_horizontal', **rotation}
           for face, (_, rotation) in horizontal.items()},
    }})
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': MODEL}})
    prefix = f'tile.{ID}.name='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        emit(f'assets/vampirebiomes_runic_cloth/lang/{locale.lower()}.json', {f'block.{NS}.{NAME}': label})
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root (with the fountain assets already generated)')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, args.output / ASSETS / 'textures/block/runic_block.png')
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Runic Cloth import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} Runic Cloth resources; verified the existing fountain-owned underside sprite.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
