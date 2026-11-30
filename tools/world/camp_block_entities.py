"""Convert supported block-entity fragments from Bedrock Profane Camp saves."""

from array import array
from math import prod

from .convert_structures import fields, int_list
from .export_profane_camp_spawners import NumberTag, TypedBedrockNBT

BARREL = 'minecraft:barrel'
BARREL_FACING = {2: 'north', 3: 'south', 4: 'west', 5: 'east'}
CAMPFIRE = 'minecraft:campfire'
FLOWER_POT = 'minecraft:flower_pot'
HEARTH_ENTITY_IDS = {CAMPFIRE: 'Campfire', FLOWER_POT: 'FlowerPot'}
FIRE_TIMERS = ('ItemTime1', 'ItemTime2', 'ItemTime3', 'ItemTime4')


def camp_cells(data):
    root = fields(TypedBedrockNBT(data).root(), 'structure root',
                  'format_version size structure structure_world_origin')
    size, origin = root['size'], root['structure_world_origin']
    if (type(root['format_version']) is not int or root['format_version'] != 1
            or not int_list(size, 3) or min(size) <= 0 or not int_list(origin, 3)):
        raise ValueError('invalid structure version, size, or origin')
    structure = fields(root['structure'], 'structure', 'block_indices entities palette')
    palette = fields(structure['palette'], 'palette', 'default')['default']
    palette = fields(palette, 'default palette', 'block_palette block_position_data')
    layers, blocks, metadata = structure['block_indices'], palette['block_palette'], palette['block_position_data']
    if (not isinstance(layers, list) or len(layers) != 2
            or not all(int_list(layer, prod(size)) for layer in layers)
            or not isinstance(blocks, list) or not isinstance(metadata, dict)):
        raise ValueError('invalid block layers or palette')
    if any(index < -1 or index >= len(blocks) for layer in layers for index in layer):
        raise ValueError('block palette index out of range')

    return size, origin, layers, blocks, metadata


def local_position(offset, size):
    _, height, depth = size
    x, yz = divmod(offset, height * depth)
    y, z = divmod(yz, depth)
    return [x, y, z]


def check_coordinates(entity, pos, origin, label):
    if any(type(entity[axis]) is not int or entity[axis] != local + world
           for axis, local, world in zip('xyz', pos, origin, strict=True)):
        raise ValueError(f'{label} world coordinates do not match the structure origin and cell')


def convert_barrels(data: bytes) -> list[dict]:
    """Return local Java state and NBT for saved empty barrels, in source cell order."""
    size, origin, layers, blocks, metadata = camp_cells(data)
    facings = {}
    for index, block in enumerate(blocks):
        block = fields(block, 'block palette entry', 'name states version')
        if block['name'] != BARREL:
            continue
        state = fields(block['states'], 'barrel state', 'facing_direction open_bit')
        facing = state['facing_direction']
        if type(facing) is not int or facing not in BARREL_FACING or state['open_bit'] != NumberTag(1, 0):
            raise ValueError('unsupported barrel facing or open state')
        facings[index] = BARREL_FACING[facing]

    primary, secondary = layers
    if any(index in facings for index in secondary):
        raise ValueError('secondary barrels are not supported')
    cells = {str(i): facing for i, index in enumerate(primary) if (facing := facings.get(index)) is not None}
    saved = {key for key, wrapper in metadata.items() if isinstance(wrapper, dict)
             and isinstance(entity := wrapper.get('block_entity_data'), dict) and entity.get('id') == 'Barrel'}
    if cells.keys() != saved:
        raise ValueError('barrel cells and block entity positions do not match')

    results = []
    for key, facing in cells.items():
        offset = int(key)
        if secondary[offset] != -1:
            raise ValueError('barrel has a secondary block')
        wrapper = fields(metadata[key], 'barrel position', 'block_entity_data')
        entity = fields(wrapper['block_entity_data'], 'barrel block entity', 'id Findable Items isMovable x y z')
        # Validate the observed Bedrock flags but do not fabricate Java equivalents.
        if entity['Findable'] != NumberTag(1, 0) or entity['isMovable'] != NumberTag(1, 1):
            raise ValueError('unsupported barrel findability or mobility')
        if entity['Items'] != []:
            raise ValueError('only explicit empty barrel inventories are supported')
        pos = local_position(offset, size)
        check_coordinates(entity, pos, origin, 'barrel')
        results.append({'pos': pos, 'state': {'id': BARREL, 'properties': {'facing': facing, 'open': 'false'}},
                        'nbt': {'id': BARREL, 'Items': []}})
    return results


def convert_hearths(data: bytes) -> list[dict]:
    """Return local Java fragments for observed lit campfires and empty pots, in source cell order."""
    size, origin, (primary, secondary), blocks, metadata = camp_cells(data)
    hearths = {}
    for index, block in enumerate(blocks):
        block = fields(block, 'block palette entry', 'name states version')
        name = block['name']
        if name == CAMPFIRE:
            state = fields(block['states'], 'campfire state', 'extinguished minecraft:cardinal_direction')
            facing = state['minecraft:cardinal_direction']
            if facing not in BARREL_FACING.values() or state['extinguished'] != NumberTag(1, 0):
                raise ValueError('unsupported campfire facing or burning state')
            hearths[index] = {'id': name, 'properties': {
                'facing': facing, 'lit': 'true', 'signal_fire': 'false', 'waterlogged': 'false'}}
        elif name == FLOWER_POT:
            state = fields(block['states'], 'flower pot state', 'update_bit')
            if state['update_bit'] != NumberTag(1, 0):
                raise ValueError('unsupported flower pot update state')
            hearths[index] = {'id': name}

    if any(index in hearths for index in secondary):
        raise ValueError('secondary campfires or flower pots are not supported')
    cells = {str(i): hearths[index] for i, index in enumerate(primary) if index in hearths}
    saved = {key for key, wrapper in metadata.items() if isinstance(wrapper, dict)
             and isinstance(entity := wrapper.get('block_entity_data'), dict)
             and entity.get('id') in HEARTH_ENTITY_IDS.values()}
    if cells.keys() != saved:
        raise ValueError('hearth cells and block entity positions do not match')

    results = []
    for key, state in cells.items():
        offset = int(key)
        if secondary[offset] != -1:
            raise ValueError('hearth has a secondary block')
        pos = local_position(offset, size)
        name = state['id']
        wrapper = fields(metadata[key], 'hearth position', 'block_entity_data')
        timers = FIRE_TIMERS if name == CAMPFIRE else ()
        entity = fields(wrapper['block_entity_data'], 'hearth block entity', ' '.join(('id', 'isMovable', 'x', 'y', 'z', *timers)))
        if entity['id'] != HEARTH_ENTITY_IDS[name] or entity['isMovable'] != NumberTag(1, 1):
            raise ValueError('unsupported hearth block entity ID or mobility')
        check_coordinates(entity, pos, origin, 'hearth')
        result = {'pos': pos, 'state': state}
        if name == CAMPFIRE:
            # Only the observed dry, non-signal fire on Profane Dirt is supported in this slice.
            below = primary[offset - size[2]] if pos[1] > 0 else -1
            if below == -1 or blocks[below]['name'] != 'bg_vampirebiome:profane_dirt':
                raise ValueError('unsupported campfire support for signal state')
            if any(type(entity[key]) is not int or entity[key] != 0 for key in timers):
                raise ValueError('campfire timers must be zero ints')
            result['nbt'] = {'id': CAMPFIRE, 'Items': [], 'CookingTimes': array('i', [0] * 4),
                             'CookingTotalTimes': array('i', [0] * 4)}
        results.append(result)
    return results
