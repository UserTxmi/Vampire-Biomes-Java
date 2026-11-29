"""Import Profane Short Grass visuals and names from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NAME = 'profane_short_grass'
NS = 'bg_vampirebiome'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_short_grass(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, payload):
        outputs[path] = (json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/profane/short_grass.json')['minecraft:block']
    item = read_json(f'{bp}/items/bg/profane/short_grass.json')['minecraft:item']
    material = block['components']['minecraft:material_instances']['*']
    icon = item['components']['minecraft:icon']['textures']['default']
    if (block['description']['identifier'] != ID or item['description']['identifier'] != ID
            or item['components']['minecraft:block_placer']['block'] != ID
            or block['components']['minecraft:geometry'] != 'minecraft:geometry.cross'
            or material != {'texture': ID, 'render_method': 'alpha_test_single_sided', 'ambient_occlusion': False}
            or icon != ID):
        raise ValueError(f'Unexpected source block or item definition for {ID}')

    terrain = read_json(f'{rp}/textures/terrain_texture.json')['texture_data'][material['texture']]['textures']
    icon = read_json(f'{rp}/textures/item_texture.json')['texture_data'][icon]['textures']
    block_model, item_model = (f'{NS}:{folder}/{NAME}' for folder in ('block', 'item'))
    outputs[f'{ASSETS}/textures/block/{NAME}.png'] = archive.read(f'{rp}/{terrain}.png')
    if icon != terrain:
        outputs[f'{ASSETS}/textures/item/{NAME}.png'] = archive.read(f'{rp}/{icon}.png')
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {'': {'model': block_model}}})
    emit(f'{ASSETS}/models/block/{NAME}.json', {
        'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': block_model},
    })
    emit(f'{ASSETS}/models/item/{NAME}.json', {
        'parent': 'minecraft:item/generated', 'textures': {'layer0': block_model if icon == terrain else item_model},
    })
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': item_model}})
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if line and not line.startswith('#') and '=' in line)
        label = names[f'tile.{ID}.name']
        if names[f'item.{ID}'] != label:
            raise ValueError(f'{locale} gives {ID} different block and item names')
        emit(f'assets/vampirebiomes_short_grass/lang/{locale.lower()}.json', {
            f'block.vampirebiomes_logs.{NAME}': label,
        })
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_short_grass(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Profane Short Grass import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for Profane Short Grass.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
