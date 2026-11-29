"""Import the two Profane Bush variants from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
NAMES = ('profane_bush', 'messy_profane_bush')
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_bushes(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, value):
        outputs[path] = (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    terrain = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    items = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    tag = f'{NS}:profane_flowers'
    for name in NAMES:
        block_id = f'{NS}:{name}'
        block = read_json(f'{bp}/blocks/vb/nature/{name}.json')['minecraft:block']
        item = read_json(f'{bp}/items/bg/nature/{name}.json')['minecraft:item']
        components = block['components']
        item_components = item['components']
        material = components['minecraft:material_instances']['*']
        icon = item_components['minecraft:icon']['textures']['default']
        if (block['description']['identifier'] != block_id or item['description']['identifier'] != block_id
                or components['minecraft:geometry'] != 'minecraft:geometry.cross'
                or material != {'texture': block_id, 'render_method': 'alpha_test_single_sided',
                                'ambient_occlusion': False}
                or item_components['minecraft:block_placer']['block'] != block_id
                or tag not in item_components['minecraft:tags']['tags']
                or items[icon]['textures'] != terrain[material['texture']]['textures']):
            raise ValueError(f'Unexpected source definition for {block_id}')
        sprite = terrain[material['texture']]['textures']
        outputs[f'{ASSETS}/textures/block/{name}.png'] = archive.read(f'{rp}/{sprite}.png')
        block_model = f'{NS}:block/{name}'
        item_model = f'{NS}:item/{name}'
        emit(f'{ASSETS}/blockstates/{name}.json', {'variants': {'': {'model': block_model}}})
        emit(f'{ASSETS}/models/block/{name}.json', {
            'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': block_model},
        })
        emit(f'{ASSETS}/models/item/{name}.json', {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': block_model},
        })
        emit(f'{ASSETS}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': item_model}})

    emit(f'data/{NS}/tags/item/profane_flowers.json', {
        'replace': False, 'values': [f'{NS}:{name}' for name in NAMES],
    })
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if line and not line.startswith('#') and '=' in line)
        labels = {}
        for name in NAMES:
            block_id = f'{NS}:{name}'
            label = names[f'tile.{block_id}.name']
            if names[f'item.{block_id}'] != label:
                raise ValueError(f'{locale} gives {block_id} different block and item names')
            labels[f'block.vampirebiomes_logs.{name}'] = label
        emit(f'assets/vampirebiomes_bushes/lang/{locale.lower()}.json', labels)
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_bushes(archive)
        for name, payload in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Profane Bush import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} resources for the two Profane Bush variants.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
