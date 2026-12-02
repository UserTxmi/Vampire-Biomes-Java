"""Translate the first native content slice from a local .mcaddon (stdlib only)."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
ITEMS = ('elder_vampire_heart', 'hunter_heart', 'plasmatic_bone', 'vampiric_heart', 'villager_heart')
BLOCKS = {'mossy_rocks': 'pickaxe', 'rocks': 'pickaxe', 'plasmatic_bricks': 'pickaxe', 'skull_block': 'shovel'}
# Gameplay resources own these blocks; only their vanilla mining tags are generated here.
GAMEPLAY_TOOL_TAGS = {
    'pickaxe': ('mossy_rocks_slab', 'rocks_slab', 'rocks_stair', 'mossy_rocks_stair', 'rocks_wall', 'mossy_rocks_wall',
                'plasmatic_bricks_slab', 'plasmatic_bricks_stair', 'plasmatic_bricks_wall'),
    'shovel': ('profane_dirt', 'profane_dirt_bones', 'vampire_path', 'profane_grass', 'dead_dirt', 'dead_grass',
               'plasmatic_grass', 'dead_dirt_bones'),
}
VANILLA_INGREDIENTS = {'minecraft:bone', 'minecraft:cobblestone', 'minecraft:moss_block'}
# Bedrock netherbrick is the individual brick; nether_brick there is the block.
BEDROCK_INGREDIENT_IDS = {'minecraft:netherbrick': 'minecraft:nether_brick'}
# PortGameplay registers this dependency and owns its resources; do not emit them here.
GAMEPLAY_INGREDIENTS = {
    f'{NS}:plasmatic_bone': {f'{NS}:plasma_drop'},
    f'{NS}:plasmatic_bricks': {f'{NS}:plasma_drop'},
}
ASSETS = f'assets/{NS}'
DATA = f'data/{NS}'


def qualified(name):
    return f'{NS}:{name}'


def import_slice(archive):
    members = archive.namelist()
    bp, = sorted({p.split('/')[0] for p in members if p.split('/')[0].endswith(' BP')})
    rp, = sorted({p.split('/')[0] for p in members if p.split('/')[0].endswith(' RP')})

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def definitions(kind):
        return {entry['description']['identifier']: entry for p in sorted(members)
                if p.startswith(f'{bp}/{kind}s/') and p.endswith('.json')
                for entry in [read_json(p)[f'minecraft:{kind}']]}

    item_defs = definitions('item')
    block_ids = {qualified(name) for name in BLOCKS}
    slice_ids = block_ids | {qualified(name) for name in ITEMS}
    block_textures = read_json(f'{rp}/blocks.json')
    item_atlas = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    block_atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']

    def read_names(locale):
        return dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                    .decode('utf-8-sig').splitlines() if line and not line.startswith('#') and '=' in line)

    source_names = read_names('en_US')
    outputs = {}

    def emit(path, payload):
        outputs[path] = (json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    names = {}
    for name in (*ITEMS, *BLOCKS):
        item_id = qualified(name)
        block = name in BLOCKS
        kind = 'block' if block else 'item'
        if block:
            icon = block_textures[item_id]['textures']
            if isinstance(icon, dict):
                icon, = set(icon.values())
            texture = block_atlas[icon]['textures']
            source_name = f'tile.{item_id}.name'
        else:
            components = item_defs[item_id]['components']
            if set(components) != {'minecraft:icon', 'minecraft:max_stack_size'} or components['minecraft:max_stack_size'] != 64:
                raise ValueError(f'{item_id} is no longer a simple 64-stack item')
            texture = item_atlas[components['minecraft:icon']['textures']['default']]['textures']
            source_name = f'item.{item_id}'
        names[f'{kind}.{NS}.{name}'] = source_names[source_name]
        model = f'{NS}:{kind}/{name}'
        emit(f'{ASSETS}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': model}})
        emit(f'{ASSETS}/models/{kind}/{name}.json', {
            'parent': 'minecraft:block/cube_all' if block else 'minecraft:item/generated',
            'textures': {'all' if block else 'layer0': model},
        })
        outputs[f'{ASSETS}/textures/{kind}/{name}.png'] = archive.read(f'{rp}/{texture}.png')
        if block:
            emit(f'{ASSETS}/blockstates/{name}.json', {'variants': {'': {'model': model}}})
            tool = BLOCKS[name]
            condition = ({'type': 'minecraft:match_tool', 'predicate': {'items': '#minecraft:pickaxes'}}
                         if tool == 'pickaxe' else {'type': 'minecraft:survives_explosion'})
            emit(f'{DATA}/loot_table/blocks/{name}.json', {
                'type': 'minecraft:block',
                'pools': [{'rolls': 1, 'condition': condition, 'entries': [{'type': 'minecraft:item', 'name': item_id}]}],
                'random_sequence': f'{NS}:blocks/{name}',
            })
    emit(f'{ASSETS}/lang/en_us.json', names)
    for locale in ('es_ES', 'es_MX', 'pt_BR'):
        emit(f'{ASSETS}/lang/{locale.lower()}.json', {
            f'block.{NS}.plasmatic_bricks': read_names(locale)[f'tile.{NS}:plasmatic_bricks.name'],
        })
    for tool in sorted(set(BLOCKS.values())):
        names = [name for name, use in BLOCKS.items() if use == tool]
        names.extend(GAMEPLAY_TOOL_TAGS.get(tool, ()))
        emit(f'data/minecraft/tags/block/mineable/{tool}.json', {
            'replace': False, 'values': [qualified(name) for name in names],
        })

    recipe_count = 0
    missing_dependencies = []
    outside_slice = []
    for path in sorted(members):
        if not path.startswith(f'{bp}/recipes/') or not path.endswith('.json'):
            continue
        source = read_json(path)
        recipe_type, = (key for key in source if key.startswith('minecraft:recipe_'))
        recipe = source[recipe_type]
        result = recipe.get('result')
        if not isinstance(result, dict) or result.get('item') not in slice_ids:
            # Also report recipes using slice items whose output is not implemented.
            if any(f'"{item}"' in json.dumps(recipe) for item in slice_ids):
                outside_slice.append(recipe['description']['identifier'])
            continue
        rid = recipe['description']['identifier']
        if recipe_type != 'minecraft:recipe_shaped' or recipe['tags'] != ['crafting_table']:
            raise ValueError(f'{rid} uses an unsupported recipe type or station')
        key = {symbol: ingredient if isinstance(ingredient, str) else ingredient['item']
               for symbol, ingredient in recipe['key'].items()}
        available = slice_ids | VANILLA_INGREDIENTS | BEDROCK_INGREDIENT_IDS.keys() | GAMEPLAY_INGREDIENTS.get(rid, set())
        missing = sorted(set(key.values()) - available)
        if missing:
            missing_dependencies.append(f'Skipped {rid}: needs {", ".join(missing)}')
            continue
        if rid != result['item']:
            raise ValueError(f'{rid} no longer uses its result item ID as its recipe ID')
        name = rid.split(':', 1)[1]
        category, folder = ('building', 'building_blocks') if name in BLOCKS else ('misc', 'misc')
        emit(f'{DATA}/recipe/{name}.json', {
            'type': 'minecraft:crafting_shaped', 'category': category,
            'pattern': recipe['pattern'],
            'key': {symbol: BEDROCK_INGREDIENT_IDS.get(item, item) for symbol, item in key.items()},
            'result': {'id': result['item'], 'count': result.get('count', 1)},
        })
        unlocks = recipe['unlock']
        # Unlock triggers can reference items outside the crafting ingredient allowlist.
        if not unlocks or any(set(unlock) != {'item'} for unlock in unlocks):
            raise ValueError(f'{rid} uses an unsupported unlock')
        criteria = {
            ('has_ingredient' if len(unlocks) == 1 else f'has_ingredient_{index}'): {
                'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': unlock['item']}]},
            }
            for index, unlock in enumerate(unlocks, start=1)
        }
        criteria['has_the_recipe'] = {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': rid}}
        emit(f'{DATA}/advancement/recipes/{folder}/{name}.json', {
            'parent': 'minecraft:recipes/root',
            'criteria': criteria,
            'requirements': [list(criteria)],
            'rewards': {'recipes': [rid]},
        })
        recipe_count += 1

    return outputs, [
        f'Imported {len(ITEMS)} standalone items, {len(BLOCKS)} blocks with block items, '
        f'{recipe_count} recipes, {len(BLOCKS)} loot tables, {len(slice_ids)} textures.',
        *missing_dependencies,
        *(f'Skipped {rid}: output not in slice' for rid in sorted(outside_slice)),
    ]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java resource root; writes only slice files')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs, report = import_slice(archive)
        for name, payload in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Import failed: {error}', file=sys.stderr)
        return 1
    print(*report, sep='\n')
    return 0


if __name__ == '__main__':
    sys.exit(main())
