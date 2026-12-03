"""Stage the Short Grass family, or import Profane Long Grass with --long."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_short_grass(archive):
    return _import_grass(archive, 'short')


def import_long_grass(archive):
    return _import_grass(archive, 'long')


def _import_grass(archive, variant):
    name = f'profane_{variant}_grass'
    block_id = f'{NS}:{name}'
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, payload):
        outputs[path] = (json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/profane/{variant}_grass.json')['minecraft:block']
    item = read_json(f'{bp}/items/bg/profane/{variant}_grass.json')['minecraft:item']
    material = block['components']['minecraft:material_instances']['*']
    icon = item['components']['minecraft:icon']['textures']['default']
    if (block['description']['identifier'] != block_id or item['description']['identifier'] != block_id
            or item['components']['minecraft:block_placer']['block'] != block_id
            or block['components']['minecraft:geometry'] != 'minecraft:geometry.cross'
            or material != {'texture': block_id, 'render_method': 'alpha_test_single_sided', 'ambient_occlusion': False}
            or icon != block_id):
        raise ValueError(f'Unexpected source block or item definition for {block_id}')

    terrain = read_json(f'{rp}/textures/terrain_texture.json')['texture_data'][material['texture']]['textures']
    icon = read_json(f'{rp}/textures/item_texture.json')['texture_data'][icon]['textures']
    block_model, item_model = (f'{NS}:{folder}/{name}' for folder in ('block', 'item'))
    outputs[f'{ASSETS}/textures/block/{name}.png'] = archive.read(f'{rp}/{terrain}.png')
    if icon != terrain:
        outputs[f'{ASSETS}/textures/item/{name}.png'] = archive.read(f'{rp}/{icon}.png')
    emit(f'{ASSETS}/blockstates/{name}.json', {'variants': {'': {'model': block_model}}})
    emit(f'{ASSETS}/models/block/{name}.json', {
        'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': block_model},
    })
    emit(f'{ASSETS}/models/item/{name}.json', {
        'parent': 'minecraft:item/generated', 'textures': {'layer0': block_model if icon == terrain else item_model},
    })
    emit(f'{ASSETS}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': item_model}})
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if line and not line.startswith('#') and '=' in line)
        label = names[f'tile.{block_id}.name']
        if names[f'item.{block_id}'] != label:
            raise ValueError(f'{locale} gives {block_id} different block and item names')
        emit(f'assets/vampirebiomes_{variant}_grass/lang/{locale.lower()}.json', {
            f'block.vampirebiomes_logs.{name}': label,
        })
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='empty staging root for Short Grass; gameplay resource root with --long')
    parser.add_argument('--long', action='store_true', help='import Profane Long Grass instead')
    args = parser.parse_args()
    if not args.long:
        from generate_short_grass_family import stage

        return stage(args.archive, args.output)
    label = 'Profane Long Grass'
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_long_grass(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'{label} import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for {label}.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
