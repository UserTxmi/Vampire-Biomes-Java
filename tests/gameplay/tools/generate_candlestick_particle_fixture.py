"""Reserve a structure for the candlestick particle grid and receiving player."""

import gzip
from pathlib import Path
from runpy import run_path
import sys

ROOT = Path(__file__).resolve().parents[3]
STRUCTURES = ROOT / 'tests/gameplay/resources/data/vampirebiomes/structure'
SIZE = [14, 8, 16]


def main():
    sys.path.insert(0, str(ROOT))
    from tools.world.convert_structures import java_nbt

    read_nbt = run_path(str(ROOT / 'tests/world/test_structures.py'))['read_nbt']
    # Reuse the repository's empty-air GameTest template and native encoder.
    source = read_nbt(gzip.decompress((STRUCTURES / 'profane_ground_fixture.nbt').read_bytes()), '>')
    if (source['palette'] != [{'id': 'minecraft:air'}] or source['entities']
            or source['blocks'] != [{'pos': [0, 0, 0], 'state': 0}]):
        raise ValueError('Expected the single-air-cell GameTest template')
    fixture = {**source, 'size': SIZE}
    encoded = java_nbt(fixture)
    if read_nbt(gzip.decompress(encoded), '>') != fixture:
        raise ValueError('Encoded candlestick fixture differs from the resized template')
    target = STRUCTURES / 'candlestick_particle_fixture.nbt'
    target.write_bytes(encoded)
    print(f'{target.relative_to(ROOT)}: {SIZE}, DataVersion={fixture["DataVersion"]}')


if __name__ == '__main__':
    main()
