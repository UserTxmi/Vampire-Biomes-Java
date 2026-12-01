"""Import Aged and Old Bookshelf block and inventory visuals from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
NAMES = ('aged_bookshelf', 'old_bookshelf')
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')
SHARED_SPRITE = (Path(__file__).resolve().parents[2] / 'src/main/resources' / ASSETS
                 / 'textures/block/dead_planks.png')


def import_assets(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    outputs = {}

    def emit(path, data):
        outputs[path] = (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    blocks = read_json(f'{rp}/blocks.json')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    flipbooks = read_json(f'{rp}/textures/flipbook_textures.json')

    def sprite(key):
        path = atlas[key]['textures']
        if not isinstance(path, str) or any(entry.get('atlas_tile') == key or entry.get('flipbook_texture') == path
                                            for entry in flipbooks):
            raise ValueError(f'Expected one static terrain texture for {key}')
        return archive.read(f'{rp}/{path}.png')

    end = f'{NS}:dead_planks'
    if SHARED_SPRITE.read_bytes() != sprite(end):
        raise ValueError(f'Existing Dead Planks sprite does not match the archive: {SHARED_SPRITE}')

    for name in NAMES:
        block_id = f'{NS}:{name}'
        block = read_json(f'{bp}/blocks/vb/{name}.json')['minecraft:block']
        description = block['description']
        if (description['identifier'] != block_id or description.get('states') or description.get('traits')
                or block.get('permutations')
                or {'minecraft:geometry', 'minecraft:material_instances'} & block['components'].keys()):
            raise ValueError(f'Expected a plain source cube for {block_id}')
        item = read_json(f'{bp}/items/bg/dead/{name}.json')['minecraft:item']
        components = item['components']
        if (item['description']['identifier'] != block_id or 'minecraft:icon' in components
                or components['minecraft:block_placer'] != {'block': block_id, 'replace_block_item': True}):
            raise ValueError(f'Expected a block-model inventory item for {block_id}')
        faces = blocks[block_id]['textures']
        if faces != {'up': end, 'down': end, 'side': block_id}:
            raise ValueError(f'Unexpected source face mapping for {block_id}')

        model = f'{NS}:block/{name}'
        end_texture = f'{NS}:block/dead_planks'
        emit(f'{ASSETS}/blockstates/{name}.json', {'variants': {'': {'model': model}}})
        emit(f'{ASSETS}/models/block/{name}.json', {
            'parent': 'minecraft:block/cube_bottom_top',
            'textures': {'top': end_texture, 'bottom': end_texture, 'side': model},
        })
        emit(f'{ASSETS}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': model}})
        outputs[f'{ASSETS}/textures/block/{name}.png'] = sprite(faces['side'])

    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        labels = {}
        for name in NAMES:
            block_id = f'{NS}:{name}'
            tile_prefix = f'tile.{block_id}.name='
            item_prefix = f'item.{block_id}='
            tile_label, = (line[len(tile_prefix):] for line in lines if line.startswith(tile_prefix))
            item_label, = (line[len(item_prefix):] for line in lines if line.startswith(item_prefix))
            if tile_label != item_label:
                raise ValueError(f'Block and item names differ for {block_id} in {locale}')
            labels[f'block.{NS}.{name}'] = tile_label
        emit(f'assets/vampirebiomes_bookshelf/lang/{locale.lower()}.json', labels)
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, epilog='Reuses the checked-in Dead Planks sprite; does not register blocks.')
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
        print(f'Bookshelf import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for bookshelves.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
