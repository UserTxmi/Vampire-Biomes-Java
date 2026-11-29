"""Import only Dead and Profane logs, wood, and planks from the local original .mcaddon."""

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
PLANK_SOURCES = {
    'dead_planks': 'dead/planks',
    'profane_planks': 'profane/planks',
    'chiseled_dead_planks': 'dead/chiseled_planks',
}
NAMES = (*LOG_NAMES, *WOOD_NAMES, *PLANK_SOURCES)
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

    block_textures = read_json(f'{rp}/blocks.json')
    terrain_textures = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    for name in NAMES:
        if name in PLANK_SOURCES:
            source = PLANK_SOURCES[name]
        else:
            family, kind = name.removeprefix('stripped_').split('_')
            prefix = 'stripped_' if name.startswith('stripped_') else ''
            source = f'{family}/{prefix}{kind}'
        source_definition = f'{bp}/blocks/vb/{source}.json'
        definition = read_json(source_definition)['minecraft:block']
        block_id = f'{NAMESPACE}:{name}'
        if definition['description']['identifier'] != block_id:
            raise ValueError(f'{source_definition} does not define {block_id}')

        model = f'{NAMESPACE}:block/{name}'
        if name in PLANK_SOURCES:
            sprite = f'textures/wypnt/vb/blocks/{name}'
            if (block_textures[block_id]['textures'] != block_id
                    or terrain_textures[block_id]['textures'] != sprite):
                raise ValueError(f'{block_id} does not use {sprite} on all faces')
            outputs[f'{ASSETS}/textures/block/{name}.png'] = archive.read(f'{rp}/{sprite}.png')
            emit(f'{ASSETS}/models/block/{name}.json', {
                'parent': 'minecraft:block/cube_all', 'textures': {'all': model},
            })
            variants = {'': {'model': model}}
        else:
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
            variants = {
                'axis=x': {'model': f'{model}_horizontal', 'x': 90, 'y': 90},
                'axis=y': {'model': model},
                'axis=z': {'model': f'{model}_horizontal', 'x': 90},
            }
        emit(f'{ASSETS}/blockstates/{name}.json', {'variants': variants})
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

    for family in ('dead', 'profane'):
        tag = f'{NAMESPACE}:{family}_wood'
        values = []
        for variant in ('log', 'stripped_log', 'wood', 'stripped_wood'):
            prefix = 'stripped_' if variant.startswith('stripped_') else ''
            member = f'{NAMESPACE}:{prefix}{family}_{variant.removeprefix("stripped_")}'
            source = f'{bp}/items/bg/{family}/{variant}.json'
            definition = read_json(source)['minecraft:item']
            tags = definition['components']['minecraft:tags']['tags']
            if definition['description']['identifier'] != member or tag not in tags:
                raise ValueError(f'{source} does not define {member} in {tag}')
            values.append(member)
        emit(f'{DATA}/tags/item/{family}_wood.json', {'replace': False, 'values': values})

    # Allowlist active recipes; stripped wood and branch-to-plank recipes stay out of this slice.
    recipes = {
        'dead_wood': ('dead_log', 'A', {'item': f'{NAMESPACE}:dead_log'}),
        'profane_wood': ('profane_log', 'A', {'item': f'{NAMESPACE}:profane_log'}),
        'dead_planks': ('dead_wood', '#', {'tag': f'{NAMESPACE}:dead_wood'}),
        'profane_planks': ('profane_wood', '#', {'tag': f'{NAMESPACE}:profane_wood'}),
        'chiseled_dead_planks': ('dead_planks', 'X', f'{NAMESPACE}:dead_planks'),
    }
    for name, (unlock_name, symbol, source_key) in recipes.items():
        recipe = read_json(f'{bp}/recipes/vp/blocks/{name}.json')['minecraft:recipe_shaped']
        item = f'{NAMESPACE}:{name}'
        result = recipe['result']
        result_item, count = (result, 1) if isinstance(result, str) else (result['item'], result['count'])
        if recipe['description']['identifier'] != item or result_item != item or recipe['tags'] != ['crafting_table']:
            raise ValueError(f'{item} is not an active crafting-table recipe for itself')
        unlock_item = f'{NAMESPACE}:{unlock_name}'
        if recipe['key'] != {symbol: source_key} or recipe['unlock'] != [{'item': unlock_item}]:
            raise ValueError(f'{item} must use {source_key} and unlock with {unlock_item}')
        key = f'#{source_key["tag"]}' if isinstance(source_key, dict) and 'tag' in source_key else unlock_item
        java_recipe = {
            'type': 'minecraft:crafting_shaped', 'category': 'building',
            'pattern': recipe['pattern'], 'key': {symbol: key},
            'result': {'id': result_item, 'count': count},
        }
        if 'group' in recipe:
            java_recipe['group'] = recipe['group']
        emit(f'{DATA}/recipe/{name}.json', java_recipe)
        emit(f'{DATA}/advancement/recipes/building_blocks/{name}.json', {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': unlock_item}]}}},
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
    parser.add_argument('output', type=Path, help='Java resource root; writes only log, wood, and plank resources')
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
    print(f'Imported {len(outputs)} resources for {len(LOG_NAMES)} logs, {len(WOOD_NAMES)} wood blocks, '
          f'and {len(PLANK_SOURCES)} plank blocks.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
