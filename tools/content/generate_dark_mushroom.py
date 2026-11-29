"""Import Dark Mushroom visuals and names from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
NAME = 'dark_mushroom'
POTTED = 'potted_dark_mushroom'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
POTTED_NAMES = {
    'en_US': 'Potted Dark Mushroom', 'es_ES': 'Hongo oscuro en maceta',
    'es_MX': 'Hongo oscuro en maceta', 'pt_BR': 'Cogumelo Escuro em Vaso',
}


def import_dark_mushroom(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, data):
        outputs[path] = (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/nature/{NAME}.json')['minecraft:block']
    item = read_json(f'{bp}/items/bg/nature/{NAME}.json')['minecraft:item']
    components = block['components']
    item_components = item['components']
    materials = components['minecraft:material_instances']
    icon = item_components['minecraft:icon']['textures']['default']
    if (block['description']['identifier'] != ID or item['description']['identifier'] != ID
            or components['minecraft:geometry'] != 'minecraft:geometry.cross'
            or 'minecraft:flower_pottable' not in components or 'minecraft:loot' in components
            or materials != {'*': {'texture': ID, 'render_method': 'alpha_test_single_sided',
                                    'ambient_occlusion': False}}
            or item_components['minecraft:block_placer']['block'] != ID or icon != ID):
        raise ValueError(f'Unexpected source block or item definition for {ID}')

    terrain = read_json(f'{rp}/textures/terrain_texture.json')['texture_data'][materials['*']['texture']]['textures']
    item_sprite = read_json(f'{rp}/textures/item_texture.json')['texture_data'][icon]['textures']
    if item_sprite != terrain:
        raise ValueError(f'{ID} no longer shares its block and item sprite')
    model = f'{NS}:block/{NAME}'
    item_model = f'{NS}:item/{NAME}'
    outputs[f'{ASSETS}/textures/block/{NAME}.png'] = archive.read(f'{rp}/{terrain}.png')
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {'': {'model': model}}})
    emit(f'{ASSETS}/models/block/{NAME}.json', {
        'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': model},
    })
    emit(f'{ASSETS}/models/item/{NAME}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': model}})
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': item_model}})
    emit(f'{ASSETS}/blockstates/{POTTED}.json', {'variants': {'': {'model': f'{NS}:block/{POTTED}'}}})
    emit(f'{ASSETS}/models/block/{POTTED}.json', {
        'parent': 'minecraft:block/flower_pot_cross', 'textures': {'plant': model},
    })
    for locale, potted_label in POTTED_NAMES.items():
        names = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                     .decode('utf-8-sig').splitlines() if line and not line.startswith('#') and '=' in line)
        label = names[f'tile.{ID}.name']
        if names[f'item.{ID}'] != label:
            raise ValueError(f'{locale} gives {ID} different block and item names')
        emit(f'assets/vampirebiomes_mushroom/lang/{locale.lower()}.json', {
            f'block.vampirebiomes_logs.{NAME}': label,
            f'block.vampirebiomes_pots.{POTTED}': potted_label,
        })
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_dark_mushroom(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Dark Mushroom import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for Dark Mushroom.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
