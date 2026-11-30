"""Convert supported block-entity fragments from Bedrock Profane Camp saves."""

from math import prod

from .convert_structures import fields, int_list
from .export_profane_camp_spawners import NumberTag, TypedBedrockNBT

BARREL = 'minecraft:barrel'
BARREL_FACING = {2: 'north', 3: 'south', 4: 'west', 5: 'east'}


def convert_barrels(data: bytes) -> list[dict]:
    """Return local Java state and NBT for saved empty barrels, in source cell order."""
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
    _, height, depth = size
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
        x, yz = divmod(offset, height * depth)
        y, z = divmod(yz, depth)
        pos = [x, y, z]
        if any(type(entity[axis]) is not int or entity[axis] != local + world
               for axis, local, world in zip('xyz', pos, origin, strict=True)):
            raise ValueError('barrel world coordinates do not match the structure origin and cell')
        results.append({'pos': pos, 'state': {'id': BARREL, 'properties': {'facing': facing, 'open': 'false'}},
                        'nbt': {'id': BARREL, 'Items': []}})
    return results
