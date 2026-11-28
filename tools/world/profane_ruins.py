"""State mapping and dry stair geometry for the four Profane Ruins saves."""

SLAB = 'minecraft:polished_tuff_slab'
STAIRS = {'minecraft:polished_tuff_stairs', 'minecraft:tuff_brick_stairs'}
TUFF = {'minecraft:chiseled_tuff', 'minecraft:chiseled_tuff_bricks',
        'minecraft:polished_tuff', 'minecraft:tuff_bricks'}
LEAF = 'bg_vampirebiome:profane_leaves'
MOSS = 'bg_vampirebiome:dead_hanging_moss'
DIRECTIONS = ('east', 'west', 'south', 'north')  # Bedrock weirdo_direction encoding
STEPS = {'east': (1, 0), 'west': (-1, 0), 'south': (0, 1), 'north': (0, -1)}
LEFT = {'north': 'west', 'west': 'south', 'south': 'east', 'east': 'north'}
OPPOSITE = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}


def map_state(name, states):
    if name in TUFF and not states:
        return {'id': name}
    if name == SLAB and states.keys() == {'minecraft:vertical_half'}:
        half = states['minecraft:vertical_half']
        if half in ('top', 'bottom'):
            return {'id': name, 'properties': {'type': half, 'waterlogged': 'false'}}
    if name in STAIRS and states.keys() == {'upside_down_bit', 'weirdo_direction'}:
        upside_down, direction = states['upside_down_bit'], states['weirdo_direction']
        if type(upside_down) is int and upside_down in (0, 1) and type(direction) is int and 0 <= direction < 4:
            return {'id': name, 'properties': {'facing': DIRECTIONS[direction],
                    'half': ('bottom', 'top')[upside_down], 'waterlogged': 'false'}}
    if name == MOSS and states == {'bg_vampirebiome:block_bit': 'tip'}:
        return {'id': name, 'properties': {'block_bit': 'tip'}}
    return None


def dry_stair_states(cells):
    # Use the whole save before deriving shapes. Vanilla matches any stair material,
    # but only neighbors with the same half; omitted cells are empty for this derivation.
    grid = dict(cells)
    for pos, state in grid.items():
        if state['id'] in STAIRS:
            properties = state['properties']
            state = {'id': state['id'], 'properties': {**properties, 'shape': _shape(grid, pos, properties)}}
        yield pos, state


def _shape(grid, pos, properties):
    facing, half = properties['facing'], properties['half']

    def matching_half(direction):
        dx, dz = STEPS[direction]
        x, y, z = pos
        neighbor = grid.get((x + dx, y, z + dz))
        if neighbor is not None and neighbor['id'] in STAIRS:
            props = neighbor['properties']
            if props['half'] == half:
                return props['facing']
        return None

    front = matching_half(facing)
    back = matching_half(OPPOSITE[facing])
    # Java 26.3 StairBlock: outer corners win, subject to the side continuation guard.
    if front not in (None, facing, OPPOSITE[facing]) and matching_half(OPPOSITE[front]) != facing:
        return 'outer_left' if front == LEFT[facing] else 'outer_right'
    if back not in (None, facing, OPPOSITE[facing]) and matching_half(back) != facing:
        return 'inner_left' if back == LEFT[facing] else 'inner_right'
    return 'straight'
