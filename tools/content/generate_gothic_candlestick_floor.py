"""Generate Batch 19 floor and inventory assets from the archive and ground_0.

Pass ARCHIVE GROUND_0 OUTPUT. The existing local model and terrain sprite are
not rewritten. Only the north translation is baked; blockstates rotate it.
"""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NAME = 'gothic_candlestick'
ID = f'bg_vampirebiome:{NAME}'
ASSETS = 'assets/bg_vampirebiome'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def encode(value):
    return (json.dumps(value, ensure_ascii=False, sort_keys=True, indent=2) + '\n').encode('utf-8')


def import_assets(archive, model):
    roots = {n.split('/', 1)[0] for n in archive.namelist()}
    bp, = (r for r in roots if r.endswith(' BP'))
    rp, = (r for r in roots if r.endswith(' RP'))

    def read(path):
        return json.loads(archive.read(path))

    block = read(f'{bp}/blocks/vb/{NAME}.json')['minecraft:block']
    variants = {}
    for face, source_y, translation in (('north', 0, [0, 0, -0.13]), ('east', 270, [0.13, 0, 0]),
                                        ('south', 180, [0, 0, 0.13]), ('west', 90, [-0.13, 0, 0])):
        condition = f"query.block_state('minecraft:cardinal_direction') == '{face}'"
        components, = (p['components'] for p in block['permutations'] if p['condition'] == condition)
        if components['minecraft:transformation'] != {'rotation': [0, source_y, 0], 'translation': translation}:
            raise ValueError('Unexpected Gothic Candlestick cardinal transform')
        variant = {'model': f'bg_vampirebiome:block/{NAME}_floor_single'}
        if source_y:
            variant['y'] = 360 - source_y
        variants[f'facing={face}'] = variant
        if face == 'north':
            north_z = translation[2]
    if len(model['elements']) != 6 or any('rotation' in e for e in model['elements']):
        raise ValueError('Expected the six unrotated ground_0 elements')
    for element in model['elements']:
        for point in ('from', 'to'):
            element[point][2] += north_z * 16

    item = read(f'{bp}/items/bg/construction/{NAME}.json')['minecraft:item']
    parts = item['components']
    if (item['description']['identifier'] != ID or parts['minecraft:max_stack_size'] != 64
            or parts['minecraft:block_placer'] != {'block': ID, 'replace_block_item': True}):
        raise ValueError('Expected the matching 64-stack replacement block item')
    icon = parts['minecraft:icon']['textures']['default']
    sprite = read(f'{rp}/textures/item_texture.json')['texture_data'][icon]['textures']
    png = archive.read(f'{rp}/{sprite}.png')
    if (sprite != 'textures/wypnt/vb/items/candlestick' or png[:16] != b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR'
            or png[16:24] != b'\0\0\0\x10\0\0\0\x10'):
        raise ValueError('Expected the original 16-by-16 Gothic Candlestick inventory icon')
    target = f'bg_vampirebiome:item/{NAME}'
    outputs = {
        f'{ASSETS}/blockstates/{NAME}.json': encode({'variants': variants}),
        f'{ASSETS}/models/block/{NAME}_floor_single.json': encode(model),
        f'{ASSETS}/models/item/{NAME}.json': encode({'parent': 'minecraft:item/generated', 'textures': {'layer0': target}}),
        f'{ASSETS}/items/{NAME}.json': encode({'model': {'type': 'minecraft:model', 'model': target}}),
        f'{ASSETS}/textures/item/{NAME}.png': png,
    }
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        labels = {}
        for prefix, kind in ((f'tile.{ID}.name=', 'block'), (f'item.{ID}=', 'item')):
            label, = [line[len(prefix):] for line in lines if line.startswith(prefix)]
            if not label.strip():
                raise ValueError(f'Empty {kind} name in {locale}')
            labels[f'{kind}.bg_vampirebiome.{NAME}'] = label
        outputs[f'assets/vampirebiomes_{NAME}/lang/{locale.lower()}.json'] = encode(labels)
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='original local Bedrock .mcaddon')
    parser.add_argument('ground_0', type=Path, help='unchanged Batch 17 Java ground_0 model')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, json.loads(args.ground_0.read_bytes()))
        for name, data in outputs.items():
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, IndexError, KeyError, OSError, TypeError, ValueError) as error:
        print(f'Gothic Candlestick floor import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} Gothic Candlestick floor resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
