"""Import scoped Dead, Profane, and Plasmatic wood-family resources from the local .mcaddon."""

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
    'plasmatic_planks': 'plasmatic/planks',
}
PLANK_FAMILIES = ('dead', 'profane', 'plasmatic')
SHAPE_SOURCES = {
    f'{family}_planks_{kind}': (family, kind)
    for family in PLANK_FAMILIES for kind in ('slab', 'stair')
}
FENCE_SOURCES = {
    f'{family}_planks_{kind}': (family, kind)
    for family in PLANK_FAMILIES for kind in ('fence', 'fence_gate')
}
PLASMATIC_NAMES = ('plasmatic_log', 'stripped_plasmatic_log', 'plasmatic_wood', 'stripped_plasmatic_wood')
BRANCH_NAMES = tuple(f'{family}_branch' for family in PLANK_FAMILIES)
AXE_NAMES = (*LOG_NAMES, *WOOD_NAMES, *PLANK_SOURCES, *SHAPE_SOURCES, *FENCE_SOURCES, *PLASMATIC_NAMES, *BRANCH_NAMES)
VINE_NAME = 'profane_vine'
SAPLING_NAME = 'profane_sapling'
NAMES = (*AXE_NAMES, VINE_NAME, SAPLING_NAME)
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

    def emit_unlock(name, folder, ingredient):
        recipe_id = f'{NAMESPACE}:{name}'
        emit(f'{DATA}/advancement/recipes/{folder}/{name}.json', {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': ingredient}]}}},
            'requirements': [['has_ingredient']],
            'rewards': {'recipes': [recipe_id]},
        })

    block_textures = read_json(f'{rp}/blocks.json')
    terrain_textures = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    for name in NAMES:
        if name in (VINE_NAME, SAPLING_NAME):
            source = f'profane/{name.removeprefix("profane_")}'
        elif name in PLANK_SOURCES:
            source = PLANK_SOURCES[name]
        elif name in SHAPE_SOURCES:
            family, kind = SHAPE_SOURCES[name]
            source = f'{family}/{"stairs" if kind == "stair" else kind}'
        elif name in FENCE_SOURCES:
            family, kind = FENCE_SOURCES[name]
            source = f'{family}/{"gate" if kind == "fence_gate" else kind}'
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
        item_model = model
        if name == VINE_NAME:
            variants, item_model = import_vine(archive, bp, rp, read_json, emit, outputs,
                                               terrain_textures, definition, block_id, model)
        elif name == SAPLING_NAME:
            components = definition['components']
            if (components['minecraft:geometry'] != 'minecraft:geometry.cross'
                    or components['minecraft:material_instances'] != {
                        '*': {'texture': block_id, 'render_method': 'alpha_test_single_sided',
                              'ambient_occlusion': False},
                    } or 'minecraft:loot' in components):
                raise ValueError(f'{block_id} does not use the expected cutout cross and implicit loot')
            item_model = import_plant_sprite(archive, bp, rp, read_json, emit, outputs,
                                             terrain_textures, name, block_id, model)
            emit(f'{ASSETS}/models/block/{name}.json', {
                'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': model},
            })
            variants = {'': {'model': model}}
        elif name in PLANK_SOURCES:
            sprite = f'textures/wypnt/vb/blocks/{name}'
            if (block_textures[block_id]['textures'] != block_id
                    or terrain_textures[block_id]['textures'] != sprite):
                raise ValueError(f'{block_id} does not use {sprite} on all faces')
            outputs[f'{ASSETS}/textures/block/{name}.png'] = archive.read(f'{rp}/{sprite}.png')
            emit(f'{ASSETS}/models/block/{name}.json', {
                'parent': 'minecraft:block/cube_all', 'textures': {'all': model},
            })
            variants = {'': {'model': model}}
        elif name in SHAPE_SOURCES:
            base = f'{family}_planks'
            base_id = f'{NAMESPACE}:{base}'
            base_model = f'{NAMESPACE}:block/{base}'
            materials = definition['components']['minecraft:material_instances']
            description = definition['description']
            traits = {'minecraft:placement_position': {'enabled_states': ['minecraft:vertical_half']}}
            states = {f'{NAMESPACE}:double': [False, True]}
            if kind == 'stair':
                traits['minecraft:placement_direction'] = {'enabled_states': ['minecraft:cardinal_direction']}
                states = {f'{NAMESPACE}:weirdo_direction': list(range(9)),
                          f'{NAMESPACE}:stair_checked': [False, True]}
            if (set(materials) != {'*'} or materials['*']['texture'] != base_id
                    or description['traits'] != traits or description['states'] != states):
                raise ValueError(f'{source_definition} does not use the expected {base_id} texture and {kind} states')
            if kind == 'slab':
                parents = {'': 'slab', '_top': 'slab_top'}
                variants = {'type=bottom': {'model': model}, 'type=top': {'model': f'{model}_top'},
                            'type=double': {'model': base_model}}
            else:
                parents = {'': 'stairs', '_inner': 'inner_stairs', '_outer': 'outer_stairs'}
                variants = {}
                # Use the same facing, half, and corner rotations as the native rock stairs.
                for facing, rotation in (('east', 0), ('south', 90), ('west', 180), ('north', 270)):
                    for half in ('bottom', 'top'):
                        for shape in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                            suffix = '' if shape == 'straight' else '_' + shape.split('_')[0]
                            variant = {'model': model + suffix}
                            y = rotation - (90 if shape.endswith('_left') else 0)
                            if half == 'top':
                                variant['x'] = 180
                                if shape != 'straight':
                                    y += 90
                            if y % 360:
                                variant['y'] = y % 360
                            if 'x' in variant or 'y' in variant:
                                variant['uvlock'] = True
                            variants[f'facing={facing},half={half},shape={shape}'] = variant
            for suffix, parent in parents.items():
                emit(f'{ASSETS}/models/block/{name}{suffix}.json', {
                    'parent': f'minecraft:block/{parent}',
                    'textures': dict.fromkeys(('bottom', 'side', 'top'), base_model),
                })
        elif name in FENCE_SOURCES:
            base_id = f'{NAMESPACE}:{family}_planks'
            materials = definition['components']['minecraft:material_instances']
            description = definition['description']
            directions = ('north', 'east', 'south', 'west')
            if kind == 'fence':
                states = {f'{NAMESPACE}:{direction}_picket': [0, 1] for direction in directions}
                states.update({f'{NAMESPACE}:is_fence_checked': [False, True],
                               f'{NAMESPACE}:is_item_icon': [True, False]})
                traits = {}
                parents = {'_post': 'fence_post', '_side': 'fence_side', '_inventory': 'fence_inventory'}
                item_model = f'{model}_inventory'
                parts = [{'apply': {'model': f'{model}_post'}}]
                for direction, rotation in zip(directions, (0, 90, 180, 270)):
                    side = {'model': f'{model}_side', 'uvlock': True}
                    if rotation:
                        side['y'] = rotation
                    parts.append({'when': {direction: 'true'}, 'apply': side})
                state = {'multipart': parts}
            else:
                states = {f'{NAMESPACE}:open': [False, True], f'{NAMESPACE}:in_wall_bit': [False, True]}
                traits = {'minecraft:placement_direction': {'enabled_states': ['minecraft:cardinal_direction']}}
                suffixes = ('', '_open', '_wall', '_wall_open')
                parents = {suffix: f'template_fence_gate{suffix}' for suffix in suffixes}
                variants = {}
                for direction, rotation in zip(directions, (180, 270, 0, 90)):
                    for in_wall in ('false', 'true'):
                        for opened in ('false', 'true'):
                            suffix = ('_wall' if in_wall == 'true' else '') + ('_open' if opened == 'true' else '')
                            variant = {'model': model + suffix, 'uvlock': True}
                            if rotation:
                                variant['y'] = rotation
                            variants[f'facing={direction},in_wall={in_wall},open={opened}'] = variant
                state = {'variants': variants}
            if (set(materials) != {'*'} or materials['*']['texture'] != base_id
                    or description.get('traits', {}) != traits or description['states'] != states):
                raise ValueError(f'{source_definition} does not use the expected {base_id} texture and {kind} states')
            for suffix, parent in parents.items():
                emit(f'{ASSETS}/models/block/{name}{suffix}.json', {
                    'parent': f'minecraft:block/{parent}', 'textures': {'texture': f'{NAMESPACE}:block/{family}_planks'},
                })
        elif name in BRANCH_NAMES:
            end = f'{family}_log_top' if family == 'plasmatic' else f'stripped_{family}_log_top'
            side = f'{family}_log_side'
            materials = definition['components']['minecraft:material_instances']
            if {face: value['texture'] for face, value in materials.items()} != {
                '*': f'{NAMESPACE}:{side}', 'up': f'{NAMESPACE}:{end}', 'down': f'{NAMESPACE}:{end}',
            }:
                raise ValueError(f'{source_definition} does not use the expected branch textures')
            description = definition['description']
            states = {f'{NAMESPACE}:{part}_connected': [False, True]
                      for part in ('vertical', 'east', 'west', 'north', 'south')}
            traits = {'minecraft:placement_position': {'enabled_states': ['minecraft:block_face']}}
            if description['states'] != states or description['traits'] != traits:
                raise ValueError(f'{source_definition} does not use the expected branch states')
            state = branch_models(emit, name, model, side, end)
        else:
            if kind == 'wood':
                side = f'{prefix}{family}_log_side'
                source_side = 'plasmatic_stripped_log_side' if name == 'stripped_plasmatic_wood' else side
                materials = definition['components']['minecraft:material_instances']
                if set(materials) != {'*'} or materials['*']['texture'] != f'{NAMESPACE}:{source_side}':
                    raise ValueError(f'{source_definition} does not use {NAMESPACE}:{source_side} on all faces')
                textures = {'side': f'{NAMESPACE}:block/{side}', 'end': f'{NAMESPACE}:block/{side}'}
            else:
                textures = {'side': f'{model}_side', 'end': f'{model}_top'}
                if family == 'plasmatic':
                    source_name = 'plasmatic_stripped_log' if prefix else name
                    materials = definition['components']['minecraft:material_instances']
                    expected = {'*': f'{NAMESPACE}:{source_name}_side',
                                'up': f'{NAMESPACE}:{source_name}_top', 'down': f'{NAMESPACE}:{source_name}_top'}
                    if {face: material['texture'] for face, material in materials.items()} != expected:
                        raise ValueError(f'{source_definition} does not use the expected log side and end textures')
                for face in ('side', 'top'):
                    sprite = f'{name}_{face}'
                    source_sprite = (terrain_textures[f'{NAMESPACE}:{source_name}_{face}']['textures']
                                     if family == 'plasmatic' else f'textures/wypnt/vb/blocks/{sprite}')
                    outputs[f'{ASSETS}/textures/block/{sprite}.png'] = archive.read(f'{rp}/{source_sprite}.png')
            for suffix in ('', '_horizontal'):
                emit(f'{ASSETS}/models/block/{name}{suffix}.json', {
                    'parent': f'minecraft:block/cube_column{suffix}', 'textures': textures,
                })
            variants = {
                'axis=x': {'model': f'{model}_horizontal', 'x': 90, 'y': 90},
                'axis=y': {'model': model},
                'axis=z': {'model': f'{model}_horizontal', 'x': 90},
            }
        if name not in FENCE_SOURCES and name not in BRANCH_NAMES:
            state = {'variants': variants}
        emit(f'{ASSETS}/blockstates/{name}.json', state)
        emit(f'{ASSETS}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': item_model}})
        entry = {'type': 'minecraft:item', 'name': block_id}
        pool = {'conditions': [{'condition': 'minecraft:survives_explosion'}], 'entries': [entry], 'rolls': 1}
        if name == VINE_NAME:
            pool = {'rolls': 1, 'entries': [entry], 'condition': {
                'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'},
            }}
        elif name in SHAPE_SOURCES and kind == 'slab':
            # Native single/double drops; parity with Bedrock's empty loot table and script is unconfirmed.
            entry['modifier'] = [
                {'type': 'minecraft:set_count', 'count': 2,
                 'condition': {'type': 'minecraft:match_block', 'blocks': block_id, 'state': {'type': 'double'}}},
                {'type': 'minecraft:explosion_decay'},
            ]
            del pool['conditions']
        emit(f'{DATA}/loot_table/blocks/{name}.json', {
            'type': 'minecraft:block', 'pools': [pool], 'random_sequence': f'{NAMESPACE}:blocks/{name}',
        })

    for family in PLANK_FAMILIES:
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

    for family, branch in zip(PLANK_FAMILIES, BRANCH_NAMES):
        branch_id = f'{NAMESPACE}:{branch}'
        tag = f'{family}_wood_small'
        source = read_json(f'{bp}/items/bg/{family}/branch.json')['minecraft:item']
        if (source['description']['identifier'] != branch_id
                or f'{NAMESPACE}:{tag}' not in source['components']['minecraft:tags']['tags']):
            raise ValueError(f'{branch_id} is not in the expected item tag {tag}')
        emit(f'{DATA}/tags/item/{tag}.json', {'replace': False, 'values': [branch_id]})
        for name, source_type, group, input_field, source_input, java_input, result, category, folder in (
            (f'{family}_planks_small', 'shaped', 'planks', 'key', {'#': {'tag': f'{NAMESPACE}:{tag}'}},
             {'#': f'#{NAMESPACE}:{tag}'}, f'{NAMESPACE}:{family}_planks', 'building', 'building_blocks'),
            (f'stick_from_{branch}', 'shapeless', 'black_dye', 'ingredients', [{'item': branch_id}],
             [branch_id], 'minecraft:stick', 'misc', 'misc'),
        ):
            recipe = read_json(f'{bp}/recipes/vp/blocks/{name}.json')[f'minecraft:recipe_{source_type}']
            if (recipe['description']['identifier'] != f'{NAMESPACE}:{name}' or recipe['tags'] != ['crafting_table']
                    or recipe['group'] != group or recipe[input_field] != source_input
                    or recipe['unlock'] != [{'item': branch_id}] or recipe['result'] != {'item': result, 'count': 2}
                    or (source_type == 'shaped' and recipe['pattern'] != ['#'])):
                raise ValueError(f'{name} does not match the expected branch recipe')
            payload = {'type': f'minecraft:crafting_{source_type}', 'category': category, 'group': group,
                       input_field: java_input, 'result': {'id': result, 'count': 2}}
            if source_type == 'shaped':
                payload['pattern'] = recipe['pattern']
            emit(f'{DATA}/recipe/{name}.json', payload)
            emit_unlock(name, folder, branch_id)

    # Allowlist active recipes; deprecated stripped wood stays out of this slice.
    recipes = {
        'dead_wood': ('dead_log', 'A', {'item': f'{NAMESPACE}:dead_log'}),
        'profane_wood': ('profane_log', 'A', {'item': f'{NAMESPACE}:profane_log'}),
        'plasmatic_wood': ('plasmatic_log', 'A', {'item': f'{NAMESPACE}:plasmatic_log'}),
        'dead_planks': ('dead_wood', '#', {'tag': f'{NAMESPACE}:dead_wood'}),
        'profane_planks': ('profane_wood', '#', {'tag': f'{NAMESPACE}:profane_wood'}),
        'chiseled_dead_planks': ('dead_planks', 'X', f'{NAMESPACE}:dead_planks'),
        'plasmatic_planks': ('plasmatic_wood', '#', {'tag': f'{NAMESPACE}:plasmatic_wood'}),
    }
    for name, (family, kind) in SHAPE_SOURCES.items():
        base = f'{family}_planks'
        base_id = f'{NAMESPACE}:{base}'
        recipes[name] = (base, 'A', {'item': base_id} if kind == 'slab' else base_id)
    for name, (family, _) in FENCE_SOURCES.items():
        base = f'{family}_planks'
        recipes[name] = (base, 'A', {'item': f'{NAMESPACE}:{base}'})
    for name, (unlock_name, symbol, source_key) in recipes.items():
        source_name = f'{name}s' if name.endswith('_stair') else name
        recipe = read_json(f'{bp}/recipes/vp/blocks/{source_name}.json')['minecraft:recipe_shaped']
        item = f'{NAMESPACE}:{name}'
        result = recipe['result']
        result_item, count = (result, 1) if isinstance(result, str) else (result['item'], result['count'])
        if recipe['description']['identifier'] != item or result_item != item or recipe['tags'] != ['crafting_table']:
            raise ValueError(f'{item} is not an active crafting-table recipe for itself')
        unlock_item = f'{NAMESPACE}:{unlock_name}'
        source_keys = {symbol: source_key}
        if name in FENCE_SOURCES:
            source_keys['B'] = {'item': 'minecraft:stick'}
        if recipe['key'] != source_keys or recipe['unlock'] != [{'item': unlock_item}]:
            raise ValueError(f'{item} must use {source_keys} and unlock with {unlock_item}')
        if name == 'plasmatic_planks' and (recipe['pattern'], count, recipe.get('group')) != (['#'], 4, 'planks'):
            raise ValueError(f'{source_name} does not use the expected pattern, yield, and group')
        if name == 'plasmatic_wood' and (recipe['pattern'], count) != (['AA', 'AA'], 3):
            raise ValueError(f'{source_name} does not use the expected pattern and yield')
        if name in SHAPE_SOURCES:
            expected = (['AAA'], 6) if name.endswith('_slab') else (['A  ', 'AA ', 'AAA'], 4)
            if (recipe['pattern'], count) != expected:
                raise ValueError(f'{source_name} does not use the expected pattern and yield')
        if name in FENCE_SOURCES:
            expected = (['ABA', 'ABA'], 3) if name.endswith('_fence') else (['BAB', 'BAB'], 1)
            if (recipe['pattern'], count) != expected:
                raise ValueError(f'{source_name} does not use the expected pattern and yield')
        key = {
            letter: ingredient if isinstance(ingredient, str) else
            f'#{ingredient["tag"]}' if 'tag' in ingredient else ingredient['item']
            for letter, ingredient in source_keys.items()
        }
        java_recipe = {
            'type': 'minecraft:crafting_shaped', 'category': 'building',
            'pattern': recipe['pattern'], 'key': key,
            'result': {'id': result_item, 'count': count},
        }
        if 'group' in recipe:
            java_recipe['group'] = recipe['group']
        emit(f'{DATA}/recipe/{name}.json', java_recipe)
        emit_unlock(name, 'building_blocks', unlock_item)

    for locale in LOCALES:
        names = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                     .decode('utf-8-sig').splitlines() if line and not line.startswith('#') and '=' in line)
        emit(f'assets/vampirebiomes_logs/lang/{locale.lower()}.json', {
            f'block.vampirebiomes_logs.{name}': names[f'tile.{NAMESPACE}:{name}.name'] for name in NAMES
        })
    emit('data/minecraft/tags/block/mineable/axe.json', {
        'replace': False,
        'values': [f'{NAMESPACE}:{name}' for name in (*AXE_NAMES, 'plasmatic_nucleus', 'aged_bookshelf', 'old_bookshelf')],
    })
    # The vanilla fences tag already includes wooden_fences, which also controls wooden-fence connections.
    for tag, kind in (('wooden_fences', 'fence'), ('fence_gates', 'fence_gate')):
        emit(f'data/minecraft/tags/block/{tag}.json', {
            'replace': False,
            'values': [f'{NAMESPACE}:{name}' for name, (_, source_kind) in FENCE_SOURCES.items() if source_kind == kind],
        })
    return outputs


def import_vine(archive, bp, rp, read_json, emit, outputs, terrain, definition, block_id, model):
    components = definition['components']
    rotations = {'south': 0, 'west': 90, 'north': 180, 'east': 270}
    # Bedrock and Java rotate the north-edge plane in opposite directions around Y.
    source_rotations = {'south': 0, 'west': -90, 'north': 180, 'east': 90}
    expected = {f"query.block_state('minecraft:block_face') == '{face}'": [0, rotation, 0]
                for face, rotation in source_rotations.items()}
    if ({permutation['condition']: permutation['components']['minecraft:transformation']['rotation']
         for permutation in definition['permutations']} != expected
            or components['minecraft:selection_box'] != {'origin': [-8, 0, -8], 'size': [16, 16, 1]}
            or components['minecraft:material_instances'] != {
                '*': {'texture': block_id, 'render_method': 'blend', 'ambient_occlusion': False},
            } or components['minecraft:loot'] != 'loot_tables/empty.json'):
        raise ValueError(f'{block_id} does not use the expected wall plane, material, and loot override')
    item_model = import_plant_sprite(archive, bp, rp, read_json, emit, outputs, terrain, VINE_NAME, block_id, model)
    emit(f'{ASSETS}/models/block/{VINE_NAME}.json', {
        'ambientocclusion': False,
        'textures': {'vine': model, 'particle': '#vine'},
        'elements': [{'from': [0, 0, 1], 'to': [16, 16, 1], 'faces': {
            face: {'texture': '#vine', 'uv': [0, 0, 16, 16]} for face in ('north', 'south')
        }}],
    })
    return ({f'block_face={face}': {'model': model, **({'y': rotation} if rotation else {})}
             for face, rotation in rotations.items()}, item_model)


def import_plant_sprite(archive, bp, rp, read_json, emit, outputs, terrain, name, block_id, model):
    source_name = name.removeprefix('profane_')
    item = read_json(f'{bp}/items/bg/profane/{source_name}.json')['minecraft:item']
    icon = item['components']['minecraft:icon']['textures']['default']
    item_atlas = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    sprite = terrain[block_id]['textures']
    if item['description']['identifier'] != block_id or icon != block_id or item_atlas[icon]['textures'] != sprite:
        raise ValueError(f'{block_id} does not share its block sprite with its item icon')
    outputs[f'{ASSETS}/textures/block/{name}.png'] = archive.read(f'{rp}/{sprite}.png')
    emit(f'{ASSETS}/models/item/{name}.json', {
        'parent': 'minecraft:item/generated', 'textures': {'layer0': model},
    })
    return f'{NAMESPACE}:item/{name}'


def branch_models(emit, name, model, side, end):
    # Bake the source branch bones into axis-aligned Java elements. Horizontal arms are
    # named by the source connection flags; the source associates each with the opposite edge.
    parts = (
        ('', {'block_face': 'up|down'}, [4, 0, 4], [12, 16, 12], ('up', 'down')),
        ('_x', {'block_face': 'east|west'}, [0, 8, 4], [16, 16, 12], ('east', 'west')),
        ('_z', {'block_face': 'north|south'}, [4, 8, 0], [12, 16, 16], ('north', 'south')),
        ('_vertical', {'vertical_connected': 'true'}, [4, 16, 4], [12, 24, 12], ('up', 'down')),
        ('_east', {'east_connected': 'true'}, [0, 8, 4], [4, 16, 12], ('west',)),
        ('_west', {'west_connected': 'true'}, [12, 8, 4], [16, 16, 12], ('east',)),
        ('_north', {'north_connected': 'true'}, [4, 8, 12], [12, 16, 16], ('south',)),
        ('_south', {'south_connected': 'true'}, [4, 8, 0], [12, 16, 4], ('north',)),
    )
    multipart = []
    for suffix, condition, lower, upper, ends in parts:
        axis = 1 if ends[0] == 'up' else 0 if ends[0] in ('east', 'west') else 2
        faces = {}
        for face, normal in (('up', 1), ('down', 1), ('east', 0), ('west', 0), ('north', 2), ('south', 2)):
            if normal == axis and face not in ends:
                continue  # The connection cubes have no face at the join.
            if face in ends:
                faces[face] = {'texture': '#end', 'uv': [4, 4, 12, 12]}
                continue
            length = upper[axis] - lower[axis]
            u = 8 if length == 16 and face in ('south', 'west') else 0
            side_uv = [u, 0, u + 8, length]
            faces[face] = {'texture': '#side', 'uv': side_uv}
            if axis != 1 and normal == 1:
                faces[face]['rotation'] = 90 if axis == 0 else 0
            elif axis != 1:
                faces[face]['rotation'] = 90
        emit(f'{ASSETS}/models/block/{name}{suffix}.json', {
            **({'parent': 'minecraft:block/block'} if not suffix else {}),
            'ambientocclusion': False,
            'textures': {'side': f'{NAMESPACE}:block/{side}', 'end': f'{NAMESPACE}:block/{end}', 'particle': '#side'},
            'elements': [{'from': lower, 'to': upper, 'faces': faces}],
        })
        multipart.append({'when': condition, 'apply': {'model': model + suffix}})
    return {'multipart': multipart}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java resource root; writes only log, wood, plank, and branch resources')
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
          f'{len(PLANK_SOURCES)} plank blocks, {len(SHAPE_SOURCES)} plank shapes, '
          f'{len(FENCE_SOURCES)} plank fences and gates, {len(PLASMATIC_NAMES)} Plasmatic logs and wood blocks, '
          f'{len(BRANCH_NAMES)} branches, 1 vine, and 1 sapling.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
