#!/usr/bin/env python3
"""Convert supported Dead and Profane templates from the local add-on ZIP."""

import argparse
import gzip
import io
import math
from pathlib import Path
import struct
import sys
import zipfile

if __package__:
    from . import profane_ruins
else:  # Direct script execution adds tools/world to the module search path.
    import profane_ruins

DATA_VERSION = 5023  # Minecraft Java 26.3 version.json: world_version
BP_STRUCTURES = 'structures/bg_vb'
JAVA_STRUCTURES = Path('data/bg_vampirebiome/structure')
SLICES = {
    'dead': ('dead', (('bones', 'bones_{}', range(1, 7)), ('rocks', 'deadrocks_{}', range(1, 7)))),
    'dead-trees': ('dead', (('trees', 'deadtree_{}', range(1, 8)),)),
    'black-roots': ('profane', (('black_roots', 'or_{}', range(1, 5)),)),
    'profane-rocks': ('profane', (('rocks', 'rock_{}', range(1, 5)),)),
    'profane-ruins': ('profane', (('ruins', 'profruin_{}', (1,)),)),
    'profane-bushes': ('profane', (('bushes', 'lf_{}', range(1, 4)),)),
    'profane-fallen-logs': ('profane', (('fallen_logs', 'ftl_2', (2, 6)),)),
    'profane-vined-fallen-logs': ('profane', (
        ('fallen_logs', 'ftl_1', (1, 5)), ('fallen_logs', 'ftl_4', (4, 8)),
        ('fallen_logs', 'treelog_1', (9,)), ('fallen_logs', 'treelog_3', (11,)),
    )),
    'profane-leafy-fallen-logs': ('profane', (
        ('fallen_logs', 'ftl_3', (3, 7)),
        ('fallen_logs', 'treelog_2', (10,)), ('fallen_logs', 'treelog_4', (12,)),
    )),
    'profane-trees': ('profane', (('trees', 'proftree_{}', range(1, 8)),)),
    'profane-portals': ('profane', (('portals', 'profportal_1', (1,)),)),
    'profane-dry-lakes': ('profane', (('dry_lakes', 'lake_{}', range(1, 10)),)),
}
PROFANE_ROCKS_STATELESS = {'bg_vampirebiome:profane_dirt', 'bg_vampirebiome:profane_dirt_bones'}
DRY_LAKE_STATELESS = PROFANE_ROCKS_STATELESS | {'minecraft:air'} | {
    f'bg_vampirebiome:{name}' for name in ('dark_mushroom', 'messy_profane_bush', 'profane_bush',
                                          'profane_long_grass', 'profane_short_grass')
}
STATELESS = {'minecraft:air', 'bg_vampirebiome:rocks', 'bg_vampirebiome:mossy_rocks'}
BLACK_ROOTS_STATELESS = {'minecraft:air', 'minecraft:blackstone', 'minecraft:obsidian', 'minecraft:crying_obsidian'}
PROFANE_LEAF = 'bg_vampirebiome:profane_leaves'
PROFANE_LOG = 'bg_vampirebiome:profane_log'
FALLEN_LOG_AXES = {'west': 'x', 'east': 'x', 'up': 'y', 'south': 'z', 'north': 'z'}
VINE_FACES = ('west', 'east', 'south', 'north')
PORTAL_SLABS = {
    'minecraft:tuff_brick_slab': 'minecraft:tuff_brick_slab',
    'minecraft:tuff_brick_double_slab': 'minecraft:tuff_brick_slab',
    'minecraft:polished_tuff_double_slab': 'minecraft:polished_tuff_slab',
}
BRANCH_FLAGS = ('east_connected', 'north_connected', 'south_connected', 'vertical_connected', 'west_connected')
LEAVES = {PROFANE_LEAF, 'bg_vampirebiome:scary_profane_leaves'}
LEAF_PROPERTIES = ('persistent_bit', 'placed', 'updated_bit')
BYTE, SHORT, INT, LONG, FLOAT, STRING, LIST, COMPOUND = 1, 2, 3, 4, 5, 8, 9, 10
AUDIT_NUMBER_FORMATS = {SHORT: 'h', LONG: 'q', FLOAT: 'f'}


class BedrockNBT:
    """Reader for the supported little-endian structure NBT tags."""

    def __init__(self, data, *, allow_audit_tags=True):
        self.stream = io.BytesIO(data)
        self.audit_number_formats = AUDIT_NUMBER_FORMATS if allow_audit_tags else {}

    def take(self, count):
        data = self.stream.read(count)
        if len(data) != count:
            raise ValueError('truncated NBT')
        return data

    def number(self, fmt):
        return struct.unpack('<' + fmt, self.take(struct.calcsize(fmt)))[0]

    def string(self):
        return self.take(self.number('H')).decode('utf-8')

    def payload(self, tag, depth=0):
        if depth > 32:
            raise ValueError('NBT nesting limit exceeded')
        if tag == BYTE:
            return self.number('b')
        if tag in self.audit_number_formats:
            return self.number(self.audit_number_formats[tag])
        if tag == INT:
            return self.number('i')
        if tag == STRING:
            return self.string()
        if tag == LIST:
            kind, count = self.number('B'), self.number('i')
            audit_format = self.audit_number_formats.get(kind)
            item_width = struct.calcsize(audit_format) if audit_format else 1
            remaining = self.stream.getbuffer().nbytes - self.stream.tell()
            if count < 0 or count * item_width > remaining:
                raise ValueError('invalid NBT list length')
            if not audit_format and kind not in (BYTE, INT, STRING, LIST, COMPOUND) and (kind or count):
                raise ValueError(f'unsupported Bedrock NBT list tag {kind}')
            return [self.payload(kind, depth + 1) for _ in range(count)]
        if tag == COMPOUND:
            fields = {}
            while kind := self.number('B'):
                name = self.string()
                if name in fields:
                    raise ValueError(f'duplicate NBT field {name!r}')
                fields[name] = self.payload(kind, depth + 1)
            return fields
        raise ValueError(f'unsupported Bedrock NBT tag {tag}')

    def root(self):
        if self.number('B') != COMPOUND or self.string() != '':
            raise ValueError('expected an unnamed NBT compound')
        root = self.payload(COMPOUND)
        if self.stream.read(1):
            raise ValueError('trailing NBT bytes')
        return root


def fields(value, label, names):
    if not isinstance(value, dict) or value.keys() != set(names.split()):
        raise ValueError(f'unexpected {label} fields (expected {names})')
    return value


def int_list(value, count):
    return isinstance(value, list) and len(value) == count and all(type(n) is int for n in value)


def leaf_state(name, states):
    persistent, placed, updated = (f'bg_vampirebiome:{key}' for key in LEAF_PROPERTIES)
    if (states.keys() in ({persistent, placed}, {persistent, placed, updated})
            and all(type(value) is int and value in (0, 1) for value in states.values())):
        # The source palettes omit updated_bit; the registered Java default is false.
        values = (states[persistent], states[placed], states.get(updated, 0))
        return {'id': name, 'properties': {key: ('false', 'true')[value]
                                           for key, value in zip(LEAF_PROPERTIES, values)}}
    return None


def java_state(block, slice_name):
    block = fields(block, 'block palette entry', 'name states version')
    name, states = block['name'], block['states']
    if not isinstance(name, str) or not isinstance(states, dict) or type(block['version']) is not int:
        raise ValueError('invalid block palette entry')
    if slice_name == 'profane-rocks':
        if name in PROFANE_ROCKS_STATELESS and not states:
            return {'id': name}
    elif slice_name == 'black-roots':
        if name in BLACK_ROOTS_STATELESS and not states:
            return {'id': name}
        if name in LEAVES and (mapped := leaf_state(name, states)) is not None:
            return mapped
    elif slice_name == 'profane-ruins':
        mapped = leaf_state(name, states) if name == profane_ruins.LEAF else profane_ruins.map_state(name, states)
        if mapped is not None:
            return mapped
    elif slice_name == 'profane-bushes':
        if name == PROFANE_LEAF and (mapped := leaf_state(name, states)) is not None:
            return mapped
    elif slice_name in ('profane-fallen-logs', 'profane-vined-fallen-logs',
                        'profane-leafy-fallen-logs', 'profane-trees', 'profane-portals', 'dead-trees',
                        'profane-dry-lakes'):
        if slice_name == 'profane-dry-lakes':
            if name in DRY_LAKE_STATELESS and not states:
                return {'id': name}
            if name == 'bg_vampirebiome:profane_grass' and states == {'bg_vampirebiome:placed': 0}:
                return {'id': name, 'properties': {'placed': 'false'}}
        if slice_name == 'dead-trees':
            if name == 'bg_vampirebiome:dead_leaves' and (mapped := leaf_state(name, states)) is not None:
                return mapped
            if name == profane_ruins.MOSS and states.keys() == {'bg_vampirebiome:block_bit'}:
                bit = states['bg_vampirebiome:block_bit']
                if bit in ('tip', 'middle'):
                    return {'id': name, 'properties': {'block_bit': bit}}
        if slice_name == 'profane-portals':
            if name in PORTAL_SLABS and states.keys() == {'minecraft:vertical_half'}:
                half = states['minecraft:vertical_half']
                if (name.endswith('_double_slab') and half == 'bottom') or (
                        name == 'minecraft:tuff_brick_slab' and half in ('top', 'bottom')):
                    return {'id': PORTAL_SLABS[name], 'properties': {
                        'type': 'double' if name.endswith('_double_slab') else half, 'waterlogged': 'false'}}
            if name in profane_ruins.TUFF or name in profane_ruins.STAIRS or name == profane_ruins.SLAB:
                if (mapped := profane_ruins.map_state(name, states)) is not None:
                    return mapped
        if slice_name == 'profane-trees' and name == 'minecraft:air' and not states:
            return {'id': name}
        if ((slice_name in ('profane-trees', 'profane-dry-lakes') and name in LEAVES)
                or (slice_name in ('profane-leafy-fallen-logs', 'profane-portals') and name == PROFANE_LEAF)):
            if (mapped := leaf_state(name, states)) is not None:
                return mapped
        face_key = 'minecraft:block_face'
        face = states.get(face_key)
        axis_block = 'bg_vampirebiome:profane_wood' if slice_name == 'profane-portals' else PROFANE_LOG
        if slice_name == 'dead-trees':
            if name == 'bg_vampirebiome:dead_log' and states == {face_key: 'down'}:
                return {'id': name, 'properties': {'axis': 'y'}}
            if name == 'bg_vampirebiome:dead_side_flower' and states.keys() == {face_key} and face in VINE_FACES:
                return {'id': name, 'properties': {'block_face': face}}
        elif (name == axis_block and states.keys() == {face_key} and isinstance(face, str)
              and (slice_name != 'profane-dry-lakes' or face == 'up')):
            axis = 'y' if slice_name == 'profane-trees' and face == 'down' else FALLEN_LOG_AXES.get(face)
            if axis is not None:
                return {'id': name, 'properties': {'axis': axis}}
        if slice_name != 'profane-fallen-logs':
            if (slice_name not in ('profane-portals', 'dead-trees', 'profane-dry-lakes')
                    and name == 'bg_vampirebiome:profane_vine'
                    and states.keys() == {face_key} and face in VINE_FACES):
                return {'id': name, 'properties': {'block_face': face}}
            branch = 'bg_vampirebiome:dead_branch' if slice_name == 'dead-trees' else 'bg_vampirebiome:profane_branch'
            if (name == branch and (face in (*VINE_FACES, 'up')
                    or (slice_name in ('profane-trees', 'profane-portals') and face == 'down'))):
                flags = {flag: f'bg_vampirebiome:{flag}' for flag in BRANCH_FLAGS}
                if (states.keys() == {face_key, *flags.values()}
                        and all(type(states[key]) is int and states[key] in (0, 1) for key in flags.values())
                        and (slice_name != 'profane-dry-lakes'
                             or (face == 'up' and not any(states[key] for key in flags.values())))):
                    return {'id': name, 'properties': {'block_face': face, **{
                        flag: ('false', 'true')[states[key]] for flag, key in flags.items()
                    }}}
    elif name in STATELESS and not states:
        return {'id': name}
    elif (name == 'minecraft:bone_block' and states.keys() == {'deprecated', 'pillar_axis'}
            and states['deprecated'] == 0 and states['pillar_axis'] in ('x', 'y', 'z')):
        # Bedrock's deprecated=0 carries no Java state. Pillar orientation does.
        return {'id': name, 'properties': {'axis': states['pillar_axis']}}
    raise ValueError(f'unsupported block state: {name} {states}')


def convert(data, slice_name):
    # Preserve the converter's tag allowlist even when the audit can read more tags.
    root = BedrockNBT(data, allow_audit_tags=False).root()
    root = fields(root, 'structure root', 'format_version size structure structure_world_origin')
    if root['format_version'] != 1:
        raise ValueError('unsupported Bedrock structure format version')
    size = root['size']
    if not int_list(size, 3) or not all(n > 0 for n in size):
        raise ValueError('invalid structure size')
    if not int_list(root['structure_world_origin'], 3):
        raise ValueError('invalid source world origin')
    source = fields(root['structure'], 'structure', 'block_indices entities palette')
    if source['entities'] != []:
        raise ValueError('entities are not supported')
    palette = fields(source['palette'], 'palette', 'default')['default']
    palette = fields(palette, 'default palette', 'block_palette block_position_data')
    if palette['block_position_data'] != {}:
        raise ValueError('block position data is not supported')
    layers = source['block_indices']
    if (not isinstance(layers, list) or len(layers) != 2
            or not all(int_list(layer, math.prod(size)) for layer in layers)):
        raise ValueError('invalid block index layers')
    primary, secondary = layers
    if any(index != -1 for index in secondary):
        raise ValueError('secondary block layer is not empty')
    if not isinstance(palette['block_palette'], list):
        raise ValueError('invalid block palette')
    # Check even unused entries, so an unsupported state cannot be hidden in an input palette.
    source_states = [java_state(entry, slice_name) for entry in palette['block_palette']]
    cells = occupied_cells(size, primary, source_states)
    if slice_name in ('profane-ruins', 'profane-portals'):
        cells = profane_ruins.dry_stair_states(cells)
    java_palette, state_indices, blocks = [], {}, []
    for pos, state in cells:
        state_key = (state['id'], tuple(state.get('properties', {}).items()))
        if state_key not in state_indices:
            state_indices[state_key] = len(java_palette)
            java_palette.append(state)
        blocks.append({'pos': list(pos), 'state': state_indices[state_key]})
    blocks.sort(key=lambda block: tuple(block['pos'][i] for i in (1, 0, 2)))
    return {'DataVersion': DATA_VERSION, 'size': size, 'palette': java_palette, 'blocks': blocks, 'entities': []}


def occupied_cells(size, primary, source_states):
    _, height, depth = size
    for offset, index in enumerate(primary):
        if index == -1:
            continue  # Bedrock's no-block sentinel, not explicit air.
        if not 0 <= index < len(source_states):
            raise ValueError(f'primary palette index out of range at {offset}: {index}')
        # Bedrock flattens local positions with Z fastest, then Y, then X.
        # The save's world origin is not part of these relative coordinates.
        x, yz = divmod(offset, height * depth)
        y, z = divmod(yz, depth)
        yield (x, y, z), source_states[index]


def java_nbt(root):
    def tag(value):
        return {int: INT, str: STRING, list: LIST, dict: COMPOUND}[type(value)]

    def payload(value):
        kind = tag(value)
        if kind == INT:
            return struct.pack('>i', value)
        if kind == STRING:
            # The chosen IDs, property keys/values and tag names are all ASCII.
            data = value.encode('ascii')
            return struct.pack('>H', len(data)) + data
        if kind == LIST:
            return bytes([tag(value[0]) if value else 0]) + struct.pack('>i', len(value)) + b''.join(map(payload, value))
        return b''.join(bytes([tag(v)]) + payload(k) + payload(v) for k, v in value.items()) + b'\0'

    return gzip.compress(b'\x0a\0\0' + payload(root), mtime=0)


def archive_templates(archive, slice_name):
    biome, groups = SLICES[slice_name]
    prefix = f'{BP_STRUCTURES}/{biome}/'
    members = {}
    for entry in archive.infolist():
        pack, sep, path = entry.filename.partition('/')
        if sep and pack.endswith(' BP') and path.startswith(prefix) and path.endswith('.mcstructure'):
            members.setdefault(path, []).append(entry)
    for group, stem_pattern, variants in groups:
        for variant in variants:
            source_stem = stem_pattern.format(variant)
            for rotation in range(1, 5):
                member = f'{group}/{variant}/bg_vp_{source_stem}_rotation_{rotation}.mcstructure'
                entries = members.get(prefix + member, [])
                if len(entries) != 1:
                    raise ValueError(f'{member}: expected one source entry, found {len(entries)}')
                try:
                    data = java_nbt(convert(archive.read(entries[0]), slice_name))
                except ValueError as exc:
                    raise ValueError(f'{member}: {exc}') from exc
                yield JAVA_STRUCTURES / biome / group / str(variant) / f'{rotation}.nbt', data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original .mcaddon archive')
    parser.add_argument('resources', type=Path, help='target Java resource root')
    parser.add_argument('--slice', choices=SLICES, action='append',
                        help='template family to convert; specify at most once (default: dead)')
    args = parser.parse_args()
    if args.slice and len(args.slice) > 1:
        parser.error('--slice may only be specified once')
    slice_name = args.slice[0] if args.slice else 'dead'
    try:
        # Validate the full slice before creating or replacing any output file.
        with zipfile.ZipFile(args.archive) as archive:
            templates = list(archive_templates(archive, slice_name))
        for path, data in templates:
            target = args.resources / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
    except (ValueError, OSError, zipfile.BadZipFile) as exc:
        print(f'conversion failed: {exc}', file=sys.stderr)
        return 1
    print(f'Converted {len(templates)} structures.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
