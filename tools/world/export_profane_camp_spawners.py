"""Export the twelve Profane Camp spawners as diagnostic Java NBT records."""

import argparse
from dataclasses import dataclass
import gzip
from itertools import product
import math
from pathlib import Path
import struct
import sys
from tempfile import NamedTemporaryFile
from zipfile import BadZipFile, ZipFile

if __package__:
    from .convert_structures import BedrockNBT, fields, int_list
else:
    from convert_structures import BedrockNBT, fields, int_list

SOURCE = 'structures/bg_vb/profane/campsite/'
HUNTER = 'bg_vampirebiome:vampire_hunter'
TIMING = ('Delay', 'MinSpawnDelay', 'MaxSpawnDelay', 'MaxNearbyEntities',
          'RequiredPlayerRange', 'SpawnCount', 'SpawnRange')
DISPLAY = {'DisplayEntityHeight': 1.7999999523162842, 'DisplayEntityScale': 1.0,
           'DisplayEntityWidth': 0.800000011920929}


@dataclass(frozen=True)
class NumberTag:
    kind: int
    value: int | float


class TypedBedrockNBT(BedrockNBT):
    def payload(self, tag, depth=0):
        value = super().payload(tag, depth)
        return NumberTag(tag, value) if tag in (1, 2, 4, 5) else value


def spawner_record(data, variant, rotation):
    root = fields(TypedBedrockNBT(data).root(), 'structure root',
                  'format_version size structure structure_world_origin')
    size, origin = root['size'], root['structure_world_origin']
    if (type(root['format_version']) is not int or root['format_version'] != 1
            or not int_list(size, 3) or min(size) <= 0 or not int_list(origin, 3)):
        raise ValueError('invalid structure version, size, or origin')
    structure = fields(root['structure'], 'structure', 'block_indices entities palette')
    palette = fields(structure['palette'], 'palette', 'default')['default']
    palette = fields(palette, 'default palette', 'block_palette block_position_data')
    layers, blocks, positions = structure['block_indices'], palette['block_palette'], palette['block_position_data']
    if (not isinstance(layers, list) or len(layers) != 2
            or not all(int_list(layer, math.prod(size)) for layer in layers)
            or not isinstance(blocks, list) or not isinstance(positions, dict)):
        raise ValueError('invalid block layers or palette')
    primary, secondary = layers
    if any(index < -1 or index >= len(blocks) for layer in layers for index in layer):
        raise ValueError('block palette index out of range')
    spawner_indices = set()
    for index, block in enumerate(blocks):
        block = fields(block, 'block palette entry', 'name states version')
        if block['name'] == 'minecraft:mob_spawner':
            if block['states'] != {}:
                raise ValueError('unsupported spawner block state')
            spawner_indices.add(index)
    offsets = [i for i, index in enumerate(primary) if index in spawner_indices]
    if len(offsets) != 1 or any(index in spawner_indices for index in secondary):
        raise ValueError('expected exactly one primary spawner and no secondary spawner')
    offset, = offsets
    if secondary[offset] != -1:
        raise ValueError('spawner has a secondary block')
    for key, value in positions.items():
        if key != str(offset) and isinstance(value, dict):
            block_entity = value.get('block_entity_data')
            if isinstance(block_entity, dict) and block_entity.get('id') == 'MobSpawner':
                raise ValueError('spawner block entity does not match its palette cell')
    wrapper = fields(positions.get(str(offset)), 'spawner position', 'block_entity_data')
    source = fields(wrapper['block_entity_data'], 'spawner block entity',
                    ' '.join((*TIMING, *DISPLAY, 'id', 'EntityIdentifier', 'isMovable', 'x', 'y', 'z')))
    if source['id'] != 'MobSpawner' or source['EntityIdentifier'] != HUNTER:
        raise ValueError('unsupported spawner or entity ID')
    if source['isMovable'] != NumberTag(1, 1) or any(source[k] != NumberTag(5, v) for k, v in DISPLAY.items()):
        raise ValueError('unsupported spawner display or mobility metadata')
    _, height, depth = size
    x, yz = divmod(offset, height * depth)
    y, z = divmod(yz, depth)
    pos = [x, y, z]
    if any(type(source[k]) is not int or source[k] != local + world
           for k, local, world in zip('xyz', pos, origin, strict=True)):
        raise ValueError('spawner world coordinates do not match the structure origin and cell')
    timing = {key: source[key] for key in TIMING}
    if any(not isinstance(value, NumberTag) or value.kind != 2 or value.value < 0 for value in timing.values()):
        raise ValueError('spawner timing, count, and range fields must be nonnegative shorts')
    if timing['MinSpawnDelay'].value > timing['MaxSpawnDelay'].value:
        raise ValueError('spawner minimum delay exceeds its maximum delay')
    return {'variant': variant, 'rotation': rotation, 'pos': pos, 'nbt': {
        'id': 'minecraft:mob_spawner', 'SpawnData': {'entity': {'id': HUNTER}}, **timing,
    }}


def export_records(archive):
    entries = {}
    for info in archive.infolist():
        pack, _, path = info.filename.partition('/')
        if pack.endswith(' BP') and path.startswith(SOURCE) and path.endswith('.mcstructure'):
            entries.setdefault(path[len(SOURCE):], []).append(info)
    records = []
    for variant, rotation in product(range(1, 4), range(1, 5)):
        member = f'{variant}/bg_vp_profanecamp{variant}_r{rotation}.mcstructure'
        matches = entries.get(member, [])
        if len(matches) != 1:
            raise ValueError(f'{member}: expected one source entry, found {len(matches)}')
        try:
            records.append(spawner_record(archive.read(matches[0]), variant, rotation))
        except (ValueError, OSError, BadZipFile) as error:
            raise ValueError(f'{member}: {error}') from error
    return records


def java_nbt(records):
    def kind(value):
        return {NumberTag: 2, int: 3, str: 8, list: 9, dict: 10}[type(value)]

    def payload(value):
        tag = kind(value)
        if tag == 2:
            return struct.pack('>h', value.value)
        if tag == 3:
            return struct.pack('>i', value)
        if tag == 8:
            data = value.encode('ascii')
            return struct.pack('>H', len(data)) + data
        if tag == 9:
            return struct.pack('>Bi', kind(value[0]), len(value)) + b''.join(map(payload, value))
        return b''.join(bytes([kind(v)]) + payload(k) + payload(v) for k, v in value.items()) + b'\0'

    return gzip.compress(b'\x0a\0\0' + payload({'spawners': records}), mtime=0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original .mcaddon archive')
    parser.add_argument('output', type=Path, help='diagnostic .nbt path outside repository resources')
    args = parser.parse_args()
    temporary = None
    try:
        if args.output.resolve() == args.archive.resolve():
            raise ValueError('output must not be the source archive')
        with ZipFile(args.archive) as archive:
            data = java_nbt(export_records(archive))
        # Validate the entire input first and replace the output only after a complete write.
        with NamedTemporaryFile(dir=args.output.parent, delete=False) as stream:
            temporary = Path(stream.name)
            stream.write(data)
        temporary.replace(args.output)
        temporary = None
    except (ValueError, OSError, BadZipFile) as error:
        print(f'spawner export failed: {error}', file=sys.stderr)
        return 1
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)
    return 0


if __name__ == '__main__':
    sys.exit(main())
