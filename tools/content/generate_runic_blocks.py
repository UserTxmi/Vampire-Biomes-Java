"""Import the base and activated Runic Block models and names from Bedrock."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
NAMES = ('runic_block', 'runic_block_activated')
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_assets(archive, shared_sprite):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))
    ids = {f'{NS}:{name}' for name in NAMES}
    blocks = {}
    for member in archive.namelist():
        if not member.startswith(f'{bp}/blocks/') or not member.endswith('.json'):
            continue
        try:
            block = json.loads(archive.read(member)).get('minecraft:block', {})
        except json.JSONDecodeError:
            # Some unrelated blocks use JSONC; both required definitions must parse as JSON.
            continue
        identifier = block.get('description', {}).get('identifier')
        if identifier in ids:
            if identifier in blocks:
                raise ValueError(f'Duplicate definition for {identifier}')
            blocks[identifier] = block
    if missing := ids - blocks.keys():
        raise ValueError(f'Missing block definitions: {", ".join(sorted(missing))}')

    atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
    flipbook = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
    outputs = {}

    def emit(path, data):
        outputs[path] = (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    horizontal = {
        'north': ([90, 0, 0], {'x': 90}), 'south': ([90, 0, 0], {'x': 90}),
        'east': ([0, 90, -90], {'x': 90, 'y': 90}), 'west': ([0, 90, -90], {'x': 90, 'y': 90}),
    }
    for name in NAMES:
        identifier = f'{NS}:{name}'
        block = blocks[identifier]
        components = block['components']
        if (components['minecraft:geometry'] != 'minecraft:geometry.full_block'
                or components['minecraft:material_instances'] != {
                    face: {'texture': identifier, 'render_method': 'opaque'} for face in ('*', 'up', 'down')
                } or block['description']['traits'] != {
                    'minecraft:placement_position': {'enabled_states': ['minecraft:block_face']}
                }):
            raise ValueError(f'Unexpected geometry, materials, or placement trait for {identifier}')
        if len(block['permutations']) != len(horizontal) or {
            entry['condition']: entry['components'] for entry in block['permutations']
        } != {f"query.block_state('minecraft:block_face') == '{face}'": {
            'minecraft:transformation': {'rotation': source},
        } for face, (source, _) in horizontal.items()}:
            raise ValueError(f'Unexpected face rotations for {identifier}')

        sprite = atlas[identifier]['textures']
        if not isinstance(sprite, str) or any(entry.get('atlas_tile') == identifier
                                             or entry.get('flipbook_texture') == sprite for entry in flipbook):
            raise ValueError(f'Expected one static terrain texture for {identifier}')
        payload = archive.read(f'{rp}/{sprite}.png')
        if name == 'runic_block':
            if shared_sprite.read_bytes() != payload:
                raise ValueError(f'Fountain-owned texture does not match source: {shared_sprite}')
        else:
            outputs[f'{ASSETS}/textures/block/{name}.png'] = payload

        model = f'{NS}:block/{name}'
        for suffix in ('', '_horizontal'):
            emit(f'{ASSETS}/models/block/{name}{suffix}.json', {
                'parent': f'minecraft:block/cube_column{suffix}', 'textures': {'end': model, 'side': model},
            })
        emit(f'{ASSETS}/blockstates/{name}.json', {'variants': {
            'facing=up': {'model': model}, 'facing=down': {'model': model},
            **{f'facing={face}': {'model': model + '_horizontal', **rotation}
               for face, (_, rotation) in horizontal.items()},
        }})

    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        labels = {}
        for name in NAMES:
            prefix = f'tile.{NS}:{name}.name='
            label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
            labels[f'block.{NS}.{name}'] = label
        emit(f'assets/vampirebiomes_runic_blocks/lang/{locale.lower()}.json', labels)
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
        print(f'Runic Block import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} Runic Block resources; verified the existing fountain-owned sprite.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
