#!/usr/bin/env python3
"""Convert only bg_vb:ritual/ritual_1 into a manual Java 26.3 template."""

import argparse
import math
from pathlib import Path
import sys
import zipfile

if __package__:
    from . import convert_structures as nbt
else:
    import convert_structures as nbt

MEMBER = f'{nbt.BP_STRUCTURES}/ritual/ritual_1.mcstructure'
TARGET = nbt.JAVA_STRUCTURES / 'ritual/ritual_1.nbt'
STATELESS = {'minecraft:air', 'minecraft:chiseled_tuff_bricks',
             'bg_vampirebiome:cursed_bricks', 'bg_vampirebiome:skull_block'}


def java_state(entry):
    entry = nbt.fields(entry, 'block palette entry', 'name states version')
    name, states = entry['name'], entry['states']
    if not isinstance(name, str) or not isinstance(states, dict) or type(entry['version']) is not int:
        raise ValueError('invalid block palette entry')
    if name in STATELESS and not states:
        return {'id': name}
    if name == 'minecraft:polished_tuff_slab' and states == {'minecraft:vertical_half': 'bottom'}:
        return nbt.profane_ruins.map_state(name, states)
    if name == 'bg_vampirebiome:runic_block' and states == {'minecraft:block_face': 'up'}:
        return {'id': name, 'properties': {'facing': 'up'}}
    if name == 'bg_vampirebiome:ritual_altar' and not states:
        return {'id': name, 'properties': {'scroll_used': 'none', 'accepts_offers': 'false'}}
    raise ValueError(f'unsupported block state: {name} {states}')


def convert(data):
    root = nbt.BedrockNBT(data, allow_audit_tags=False).root()
    root = nbt.fields(root, 'structure root', 'format_version size structure structure_world_origin')
    if root['format_version'] != 1:
        raise ValueError('unsupported Bedrock structure format version')
    size = root['size']
    if not nbt.int_list(size, 3) or not all(n > 0 for n in size):
        raise ValueError('invalid structure size')
    if not nbt.int_list(root['structure_world_origin'], 3):
        raise ValueError('invalid source world origin')
    source = nbt.fields(root['structure'], 'structure', 'block_indices entities palette')
    if source['entities'] != []:
        raise ValueError('entities are not supported')
    palette = nbt.fields(source['palette'], 'palette', 'default')['default']
    palette = nbt.fields(palette, 'default palette', 'block_palette block_position_data')
    if palette['block_position_data'] != {}:
        raise ValueError('block position data is not supported')
    layers = source['block_indices']
    if (not isinstance(layers, list) or len(layers) != 2
            or not all(nbt.int_list(layer, math.prod(size)) for layer in layers)):
        raise ValueError('invalid block index layers')
    primary, secondary = layers
    if any(index != -1 for index in secondary):
        raise ValueError('secondary block layer is not empty')
    if not isinstance(palette['block_palette'], list):
        raise ValueError('invalid block palette')
    source_states = [java_state(entry) for entry in palette['block_palette']]
    java_palette, indices, blocks = [], {}, []
    # This slice accepts at most one state per ID. Keep first-use palette order.
    for pos, state in nbt.occupied_cells(size, primary, source_states):
        name = state['id']
        if name not in indices:
            indices[name] = len(java_palette)
            java_palette.append(state)
        blocks.append({'pos': list(pos), 'state': indices[name]})
    blocks.sort(key=lambda block: tuple(block['pos'][i] for i in (1, 0, 2)))
    return nbt.java_nbt({'DataVersion': nbt.DATA_VERSION, 'size': size, 'palette': java_palette,
                         'blocks': blocks, 'entities': []})


def main():
    parser = argparse.ArgumentParser(
        description=__doc__,
        epilog='Place manually with /place template bg_vampirebiome:ritual/ritual_1 ~ ~ ~ '
               'using the default rotation. Explicit air clears cells. No automatic placement.')
    parser.add_argument('archive', type=Path, help='local original .mcaddon archive')
    parser.add_argument('resources', type=Path, help=f'target Java resource root (writes {TARGET.as_posix()})')
    args = parser.parse_args()
    try:
        with zipfile.ZipFile(args.archive) as archive:
            entries = [entry for entry in archive.infolist()
                       if (parts := entry.filename.split('/', 1))[0].endswith(' BP') and parts[1:] == [MEMBER]]
            if len(entries) != 1:
                raise ValueError(f'{MEMBER}: expected one source entry, found {len(entries)}')
            try:
                data = convert(archive.read(entries[0]))
            except (ValueError, zipfile.BadZipFile, RuntimeError) as exc:
                raise ValueError(f'{MEMBER}: {exc}') from exc
        target = args.resources / TARGET
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
    except (ValueError, OSError, zipfile.BadZipFile) as exc:
        print(f'conversion failed: {exc}', file=sys.stderr)
        return 1
    print('Converted 1 structure.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
