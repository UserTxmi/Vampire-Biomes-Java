#!/usr/bin/env python3
"""Convert the supported Dead Biome templates directly from the local add-on ZIP."""

import argparse
import gzip
import io
import math
from pathlib import Path
import struct
import sys
import zipfile

DATA_VERSION = 5023  # Minecraft Java 26.3 version.json: world_version
BP_STRUCTURES = 'structures/bg_vb/dead'
JAVA_STRUCTURES = Path('data/bg_vampirebiome/structure/dead')
STATELESS = {'minecraft:air', 'bg_vampirebiome:rocks', 'bg_vampirebiome:mossy_rocks'}
BYTE, INT, STRING, LIST, COMPOUND = 1, 3, 8, 9, 10


class BedrockNBT:
    """Reader for the little-endian NBT tags used by this structure slice."""

    def __init__(self, data):
        self.stream = io.BytesIO(data)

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
        if tag == INT:
            return self.number('i')
        if tag == STRING:
            return self.string()
        if tag == LIST:
            kind, count = self.number('B'), self.number('i')
            if count < 0 or count > self.stream.getbuffer().nbytes - self.stream.tell():
                raise ValueError('invalid NBT list length')
            if kind not in (BYTE, INT, STRING, LIST, COMPOUND) and (kind or count):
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


def java_state(block):
    block = fields(block, 'block palette entry', 'name states version')
    name, states = block['name'], block['states']
    if not isinstance(name, str) or not isinstance(states, dict) or type(block['version']) is not int:
        raise ValueError('invalid block palette entry')
    # Java 26.3 reads structure palette states as id and optional properties.
    if name in STATELESS and not states:
        return {'id': name}
    if (name == 'minecraft:bone_block' and states.keys() == {'deprecated', 'pillar_axis'}
            and states['deprecated'] == 0 and states['pillar_axis'] in ('x', 'y', 'z')):
        # Bedrock's deprecated=0 carries no Java state. Pillar orientation does.
        return {'id': name, 'properties': {'axis': states['pillar_axis']}}
    raise ValueError(f'unsupported block state: {name} {states}')


def convert(data):
    root = fields(BedrockNBT(data).root(), 'structure root', 'format_version size structure structure_world_origin')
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
    source_states = [java_state(entry) for entry in palette['block_palette']]
    java_palette, state_indices, blocks = [], {}, []
    _, height, depth = size
    for offset, index in enumerate(primary):
        if index == -1:
            continue  # Bedrock's no-block sentinel, not explicit air.
        if not 0 <= index < len(source_states):
            raise ValueError(f'primary palette index out of range at {offset}: {index}')
        state = source_states[index]
        state_key = (state['id'], tuple(state.get('properties', {}).items()))
        if state_key not in state_indices:
            state_indices[state_key] = len(java_palette)
            java_palette.append(state)
        # Bedrock flattens local positions with Z fastest, then Y, then X.
        # The save's world origin is not part of these relative coordinates.
        x, yz = divmod(offset, height * depth)
        y, z = divmod(yz, depth)
        blocks.append({'pos': [x, y, z], 'state': state_indices[state_key]})
    blocks.sort(key=lambda block: tuple(block['pos'][i] for i in (1, 0, 2)))
    return {'DataVersion': DATA_VERSION, 'size': size, 'palette': java_palette, 'blocks': blocks, 'entities': []}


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


def archive_templates(archive):
    members = {}
    for entry in archive.infolist():
        pack, sep, path = entry.filename.partition('/')
        if sep and pack.endswith(' BP') and path.startswith(BP_STRUCTURES + '/') and path.endswith('.mcstructure'):
            members.setdefault(path, []).append(entry)
    for group, stem in [('bones', 'bones'), ('rocks', 'deadrocks')]:
        for variant in range(1, 7):
            for rotation in range(1, 5):
                member = f'{group}/{variant}/bg_vp_{stem}_{variant}_rotation_{rotation}.mcstructure'
                entries = members.get(f'{BP_STRUCTURES}/{member}', [])
                if len(entries) != 1:
                    raise ValueError(f'{member}: expected one source entry, found {len(entries)}')
                try:
                    data = java_nbt(convert(archive.read(entries[0])))
                except ValueError as exc:
                    raise ValueError(f'{member}: {exc}') from exc
                yield JAVA_STRUCTURES / group / str(variant) / f'{rotation}.nbt', data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original .mcaddon archive')
    parser.add_argument('resources', type=Path, help='target Java resource root')
    args = parser.parse_args()
    try:
        # Validate the full slice before creating or replacing any output file.
        with zipfile.ZipFile(args.archive) as archive:
            templates = list(archive_templates(archive))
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
