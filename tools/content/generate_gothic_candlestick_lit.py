"""Generate lit floor models from the archive and Toolkit 0.7.4 floor export.

Pass ARCHIVE FLOOR_EXPORT RESOURCES OUTPUT. For full regeneration, run the
floor generator in a fresh staging root in original mode, then with --stacks.
Use that root as both RESOURCES and OUTPUT for this final step. Output contains
only the four lit models and the combined lit/unlit state mapping. This step
can also refresh those five files in an already-complete resource root.
Java 26.3's UP shade override equalizes candle directional shade (not emissive
or dimension-independent). Existing opposite faces on planes are retained.
"""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

from generate_gothic_candlestick import block_model, validate_export
from generate_gothic_candlestick_floor import ASSETS, ID, NAME, encode, translate_north

STATE = f'{ASSETS}/blockstates/{NAME}.json'
MODELS = f'{ASSETS}/models/block'
MODEL_PREFIX = 'bg_vampirebiome:block/'


def lit_assets(archive, export, resources):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))
    block = json.loads(archive.read(f'{bp}/blocks/vb/{NAME}.json'))['minecraft:block']
    original, = json.loads(archive.read(f'{rp}/models/blocks/bg/gothic_candlesticks_floor.json'))['minecraft:geometry']
    validate_export(export, original, 'floor')
    components = block['components']
    binding = components['minecraft:geometry']
    if binding['identifier'] != export['id']:
        raise ValueError('Unexpected Gothic Candlestick floor geometry binding')
    base_material = {'texture': ID, 'ambient_occlusion': False, 'render_method': 'alpha_test_single_sided'}
    if components['minecraft:material_instances'] != {
        '*': base_material, 'pedestal': base_material, 'candle': {**base_material, 'face_dimming': True},
    }:
        raise ValueError('Unexpected Gothic Candlestick unlit materials')
    lit_material = {**base_material, 'render_method': 'alpha_test'}
    permutations = {p['condition']: p['components'] for p in block['permutations']}
    north = permutations["query.block_state('minecraft:cardinal_direction') == 'north'"]['minecraft:transformation']
    if north != {'rotation': [0, 0, 0], 'translation': [0, 0, -0.13]}:
        raise ValueError('Unexpected Gothic Candlestick north transform')
    variants = json.loads((resources / STATE).read_bytes())['variants']
    outputs = {}
    states = {}
    for amount, bone in enumerate(export['data']['bones']):
        predicate = f"query.block_state('bg_vampirebiome:amount') == {amount}"
        if binding['bone_visibility'][bone['name']] != predicate + " && query.block_state('minecraft:block_face') == 'up'":
            raise ValueError('Unexpected Gothic Candlestick floor bone visibility')
        lit = permutations["query.block_state('bg_vampirebiome:is_lit') && " + predicate]['minecraft:material_instances']
        if lit != {'*': lit_material, 'pedestal': lit_material, 'candle': {**lit_material, 'face_dimming': False}}:
            raise ValueError('Unexpected Gothic Candlestick lit materials')
        suffix = 'single' if amount == 0 else f'stack_{amount}'
        unlit_name = f'{NAME}_floor_{suffix}'
        lit_name = f'{NAME}_lit_{amount}'
        expected = block_model(bone)
        translate_north(expected, north['translation'][2])
        model = json.loads((resources / f'{MODELS}/{unlit_name}.json').read_bytes())
        if model != expected:
            raise ValueError(f'{unlit_name} does not match the archived floor mesh')
        for element, cube in zip(model['elements'], bone['cubes'], strict=True):
            materials = {cube['source_material_instances'][side] for side, (u, v, u1, v1) in cube['faces'].items()
                         if u != u1 and v != v1}
            if materials == {'candle'}:
                element['shade_direction_override'] = 'up'
            elif materials != {'pedestal'}:
                raise ValueError('Expected one source material per Gothic Candlestick element')
        outputs[f'{MODELS}/{lit_name}.json'] = encode(model)
        for facing, angle in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
            key = f'amount={amount},facing={facing}'
            unlit = {'model': MODEL_PREFIX + unlit_name, **({'y': angle} if angle else {})}
            if variants.get(key + ',is_lit=false', variants.get(key)) != unlit:
                raise ValueError(f'Unexpected Gothic Candlestick unlit variant {key}')
            states[key + ',is_lit=false'] = unlit
            states[key + ',is_lit=true'] = {**unlit, 'model': MODEL_PREFIX + lit_name}
    outputs[STATE] = encode({'variants': states})
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='original local Bedrock .mcaddon')
    parser.add_argument('floor_export', type=Path, help='Toolkit 0.7.4 normalized floor geometry')
    parser.add_argument('resources', type=Path, help='Java resource root containing the validated unlit models')
    parser.add_argument('output', type=Path, help='output Java resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = lit_assets(archive, json.loads(args.floor_export.read_bytes()), args.resources)
        for name, data in outputs.items():
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, IndexError, KeyError, OSError, TypeError, ValueError) as error:
        print(f'Gothic Candlestick lit import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} Gothic Candlestick lit floor resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
