"""Resize the existing empty Profane Ground GameTest fixture for Dead Tree placement."""

import gzip
from pathlib import Path
from runpy import run_path
import sys


ROOT = Path(__file__).resolve().parents[3]
STRUCTURES = ROOT / 'tests/gameplay/resources/data/vampirebiomes/structure'
SOURCE_SIZE = [20, 8, 20]
SIZE = [15, 22, 15]


def main():
    sys.path.insert(0, str(ROOT))
    from tools.world.convert_structures import java_nbt

    read_nbt = run_path(str(ROOT / 'tests/world/test_structures.py'))['read_nbt']
    source = STRUCTURES / 'profane_ground_fixture.nbt'
    original = read_nbt(gzip.decompress(source.read_bytes()), '>')
    if (not isinstance(original, dict)
            or original.keys() != {'DataVersion', 'size', 'palette', 'blocks', 'entities'}
            or original['DataVersion'] != 5023 or original['size'] != SOURCE_SIZE
            or original['palette'] != [{'id': 'minecraft:air'}] or original['entities'] != []
            or not isinstance(original['blocks'], list) or len(original['blocks']) != 1):
        raise ValueError(f'{source.name} is not the expected single-air-cell GameTest structure')
    cell, = original['blocks']
    if not isinstance(cell, dict) or cell.keys() != {'pos', 'state'} or cell['state'] != 0:
        raise ValueError(f'{source.name} does not contain exactly one plain palette-0 cell')
    pos = cell['pos']
    if (not isinstance(pos, list) or len(pos) != 3
            or not all(type(coord) is int and 0 <= coord < min(source_bound, target_bound)
                       for coord, source_bound, target_bound in zip(pos, SOURCE_SIZE, SIZE))):
        raise ValueError(f'{source.name} air cell is outside the source or resized fixture bounds')
    fixture = {**original, 'size': SIZE}
    encoded = java_nbt(fixture)
    if read_nbt(gzip.decompress(encoded), '>') != fixture:
        raise ValueError('encoded fixture differs from the resized source')

    target = STRUCTURES / 'dead_tree_fixture.nbt'
    target.write_bytes(encoded)
    print(f'{target.relative_to(ROOT)}: {SIZE}, DataVersion={fixture["DataVersion"]}, '
          f'palette unchanged: {fixture["palette"]!r}')


if __name__ == '__main__':
    main()
