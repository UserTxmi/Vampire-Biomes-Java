"""Generate Gothic Candlestick floor assets from the archive and local meshes.

Pass ARCHIVE GROUND_0 OUTPUT for the original single-floor and inventory output.
With --stacks, read ground_1 through ground_3 beside GROUND_0 and generate only
stack derivatives and the unlit-only floor blockstate. To regenerate the full
resource set, run the original mode, then --stacks, in a fresh staging resource
root. Finish with generate_gothic_candlestick_lit.py ARCHIVE FLOOR_EXPORT STAGING
STAGING. Neither floor mode can write over an existing lit mapping. Local
meshes and the terrain sprite are not rewritten.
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
STATE = f'{ASSETS}/blockstates/{NAME}.json'


def encode(value):
    return (json.dumps(value, ensure_ascii=False, sort_keys=True, indent=2) + '\n').encode('utf-8')


def translate_north(model, north_z):
    for element in model['elements']:
        for point in ('from', 'to'):
            element[point][2] += north_z * 16
        if 'rotation' in element:
            element['rotation']['origin'][2] += north_z * 16


def import_assets(archive, model, stacks=None):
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
    if stacks is not None:
        if block['description']['states']['bg_vampirebiome:amount'] != [0, 1, 2, 3]:
            raise ValueError('Unexpected Gothic Candlestick floor amounts')
        binding = block['components']['minecraft:geometry']['bone_visibility']
        amounts = {f'amount=0,{key}': variant for key, variant in variants.items()}
        outputs = {}
        for amount, stack in stacks.items():
            if binding[f'ground_{amount}'] != (
                    f"query.block_state('bg_vampirebiome:amount') == {amount} && "
                    "query.block_state('minecraft:block_face') == 'up'"):
                raise ValueError('Unexpected Gothic Candlestick floor bone visibility')
            translate_north(stack, north_z)
            name = f'{NAME}_floor_stack_{amount}'
            outputs[f'{ASSETS}/models/block/{name}.json'] = encode(stack)
            amounts.update({f'amount={amount},{key}': {**variant, 'model': f'bg_vampirebiome:block/{name}'}
                            for key, variant in variants.items()})
        outputs[STATE] = encode({'variants': amounts})
        return outputs

    translate_north(model, north_z)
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
        STATE: encode({'variants': variants}),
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
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='original local Bedrock .mcaddon')
    parser.add_argument('ground_0', type=Path, help='unchanged Batch 17 Java ground_0 model')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    parser.add_argument('--stacks', action='store_true', help='emit only the stack models and unlit floor blockstate')
    args = parser.parse_args()
    try:
        state = args.output / STATE
        if state.exists():
            variants = json.loads(state.read_bytes())['variants']
            if any('is_lit=true' in key.split(',') for key in variants):
                raise ValueError('output already has lit variants; stage floor assets in a separate resource root')
        stacks = ({amount: json.loads(args.ground_0.with_name(f'{NAME}_ground_{amount}.json').read_bytes())
                   for amount in range(1, 4)} if args.stacks else None)
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, json.loads(args.ground_0.read_bytes()), stacks)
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
