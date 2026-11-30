"""Import Cursed Bricks visual assets from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'cursed_bricks'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
MODEL = f'{NS}:block/{NAME}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_assets(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def encode(data):
        return (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/{NAME}.json')['minecraft:block']
    description = block['description']
    block_id = description['identifier']
    if (block_id != ID or description.get('states') or description.get('traits') or block.get('permutations')
            or {'minecraft:geometry', 'minecraft:material_instances'} & block['components'].keys()):
        raise ValueError(f'Expected a plain source cube for {ID}')
    terrain_key = read_json(f'{rp}/blocks.json')[block_id]['textures']
    if not isinstance(terrain_key, str):
        raise ValueError(f'Expected one terrain atlas key for {ID}')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    sprite = atlas[terrain_key]['textures']
    flipbooks = read_json(f'{rp}/textures/flipbook_textures.json')
    if not isinstance(sprite, str) or any(entry.get('atlas_tile') == terrain_key
                                          or entry.get('flipbook_texture') == sprite for entry in flipbooks):
        raise ValueError(f'Expected one static terrain texture for {ID}')
    outputs = {
        f'{ASSETS}/blockstates/{NAME}.json': encode({'variants': {'': {'model': MODEL}}}),
        f'{ASSETS}/models/block/{NAME}.json': encode({
            'parent': 'minecraft:block/cube_all', 'textures': {'all': MODEL},
        }),
        f'{ASSETS}/items/{NAME}.json': encode({'model': {'type': 'minecraft:model', 'model': MODEL}}),
        f'{ASSETS}/textures/block/{NAME}.png': archive.read(f'{rp}/{sprite}.png'),
    }
    prefix = f'tile.{block_id}.name='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        outputs[f'assets/vampirebiomes_cursed_bricks/lang/{locale.lower()}.json'] = encode({
            f'block.{NS}.{NAME}': label,
        })
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive)
        for relative_path, payload in sorted(outputs.items()):
            path = args.output / relative_path
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Cursed Bricks import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for Cursed Bricks.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
