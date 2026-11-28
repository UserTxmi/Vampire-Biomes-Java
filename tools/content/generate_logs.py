"""Import only the Dead and Profane log and wood resources from the local original .mcaddon."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NAMESPACE = 'bg_vampirebiome'
ASSETS = f'assets/{NAMESPACE}'
DATA = f'data/{NAMESPACE}'
LOG_NAMES = ('dead_log', 'stripped_dead_log', 'profane_log', 'stripped_profane_log')
WOOD_NAMES = ('dead_wood', 'stripped_dead_wood', 'profane_wood', 'stripped_profane_wood')
NAMES = LOG_NAMES + WOOD_NAMES
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_logs(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, value):
        outputs[path] = (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    for name in NAMES:
        family, kind = name.removeprefix('stripped_').split('_')
        prefix = 'stripped_' if name.startswith('stripped_') else ''
        source_definition = f'{bp}/blocks/vb/{family}/{prefix}{kind}.json'
        definition = read_json(source_definition)['minecraft:block']
        block_id = f'{NAMESPACE}:{name}'
        if definition['description']['identifier'] != block_id:
            raise ValueError(f'{source_definition} does not define {block_id}')

        model = f'{NAMESPACE}:block/{name}'
        if kind == 'wood':
            side = f'{prefix}{family}_log_side'
            materials = definition['components']['minecraft:material_instances']
            if set(materials) != {'*'} or materials['*']['texture'] != f'{NAMESPACE}:{side}':
                raise ValueError(f'{source_definition} does not use {NAMESPACE}:{side} on all faces')
            textures = {'side': f'{NAMESPACE}:block/{side}', 'end': f'{NAMESPACE}:block/{side}'}
        else:
            textures = {'side': f'{model}_side', 'end': f'{model}_top'}
            for face in ('side', 'top'):
                sprite = f'{name}_{face}.png'
                outputs[f'{ASSETS}/textures/block/{sprite}'] = archive.read(f'{rp}/textures/wypnt/vb/blocks/{sprite}')
        for suffix in ('', '_horizontal'):
            emit(f'{ASSETS}/models/block/{name}{suffix}.json', {
                'parent': f'minecraft:block/cube_column{suffix}', 'textures': textures,
            })
        emit(f'{ASSETS}/blockstates/{name}.json', {'variants': {
            'axis=x': {'model': f'{model}_horizontal', 'x': 90, 'y': 90},
            'axis=y': {'model': model},
            'axis=z': {'model': f'{model}_horizontal', 'x': 90},
        }})
        emit(f'{ASSETS}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': model}})
        emit(f'{DATA}/loot_table/blocks/{name}.json', {
            'type': 'minecraft:block',
            'pools': [{
                'conditions': [{'condition': 'minecraft:survives_explosion'}],
                'entries': [{'type': 'minecraft:item', 'name': block_id}],
                'rolls': 1,
            }],
            'random_sequence': f'{NAMESPACE}:blocks/{name}',
        })

    # Only unstripped wood has active crafting-table recipes in the source pack.
    for name in ('dead_wood', 'profane_wood'):
        recipe = read_json(f'{bp}/recipes/vp/blocks/{name}.json')['minecraft:recipe_shaped']
        item = f'{NAMESPACE}:{name}'
        result = recipe['result']
        if recipe['description']['identifier'] != item or result['item'] != item or recipe['tags'] != ['crafting_table']:
            raise ValueError(f'{item} is not an active crafting-table recipe for itself')
        key = {symbol: ingredient['item'] for symbol, ingredient in recipe['key'].items()}
        ingredient = f'{NAMESPACE}:{name.removesuffix("_wood")}_log'
        unlock, = recipe['unlock']
        if set(key.values()) != {ingredient} or unlock != {'item': ingredient}:
            raise ValueError(f'{item} must use and unlock with {ingredient}')
        emit(f'{DATA}/recipe/{name}.json', {
            'type': 'minecraft:crafting_shaped', 'category': 'building',
            'pattern': recipe['pattern'], 'key': key,
            'result': {'id': result['item'], 'count': result['count']},
        })
        emit(f'{DATA}/advancement/recipes/building_blocks/{name}.json', {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': unlock['item']}]}}},
            'requirements': [['has_ingredient']],
            'rewards': {'recipes': [item]},
        })

    for locale in LOCALES:
        names = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                     .decode('utf-8-sig').splitlines() if line and not line.startswith('#') and '=' in line)
        emit(f'assets/vampirebiomes_logs/lang/{locale.lower()}.json', {
            f'block.vampirebiomes_logs.{name}': names[f'tile.{NAMESPACE}:{name}.name'] for name in NAMES
        })
    emit('data/minecraft/tags/block/mineable/axe.json', {
        'replace': False, 'values': [f'{NAMESPACE}:{name}' for name in NAMES],
    })
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java resource root; writes only log and wood resources')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_logs(archive)
        for name, payload in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Log import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} resources for {len(LOG_NAMES)} logs and {len(WOOD_NAMES)} wood blocks.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
