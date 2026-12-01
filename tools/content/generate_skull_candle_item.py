"""Import only the Skull with Candle inventory icon, model, and item names."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NAME = 'skull_with_candle'
ID = f'bg_vampirebiome:{NAME}'
ASSETS = 'assets/bg_vampirebiome'
MODEL = f'bg_vampirebiome:item/{NAME}'
NAME_KEY = f'item.bg_vampirebiome.{NAME}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_assets(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def encode(data):
        return (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    item = read_json(f'{bp}/items/bg/construction/{NAME}.json')['minecraft:item']
    components = item['components']
    if (item['description']['identifier'] != ID
            or components['minecraft:block_placer'] != {'block': ID, 'replace_block_item': True}):
        raise ValueError(f'Expected the replacement block item for {ID}')
    icon = components['minecraft:icon']['textures']['default']
    atlas = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    sprite = atlas[icon]['textures']
    if icon != 'bg_vampirebiome:skull_candles' or sprite != 'textures/wypnt/vb/items/skull_candles':
        raise ValueError(f'Expected the dedicated skull_candles icon for {ID}')
    png = archive.read(f'{rp}/{sprite}.png')
    if not png.startswith(b'\x89PNG\r\n\x1a\n'):
        raise ValueError(f'Expected a PNG for {icon}')

    outputs = {
        f'{ASSETS}/items/{NAME}.json': encode({'model': {'type': 'minecraft:model', 'model': MODEL}}),
        f'{ASSETS}/models/item/{NAME}.json': encode({
            'parent': 'minecraft:item/generated', 'textures': {'layer0': MODEL},
        }),
        f'{ASSETS}/textures/item/{NAME}.png': png,
    }
    prefix = f'item.{ID}='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        labels = [line[len(prefix):] for line in lines if line.startswith(prefix)]
        if len(labels) != 1 or not labels[0].strip():
            raise ValueError(f'Expected one item name for {ID} in {locale}')
        outputs[f'assets/vampirebiomes_skull_candle_item/lang/{locale.lower()}.json'] = encode({NAME_KEY: labels[0]})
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
        print(f'Skull with Candle item import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} inventory resources for Skull with Candle.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
