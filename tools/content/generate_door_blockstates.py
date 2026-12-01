"""Bind the existing door half models to native Java 26.3 DoorBlock states.

Run: python -B tools/content/generate_door_blockstates.py OUTPUT
OUTPUT is the Java gameplay resource root. Only three blockstate JSONs are written.
"""

import argparse
from itertools import product
import json
from pathlib import Path

from generate_native_door_visuals import ASSETS, FACING_Y, FAMILIES, NS


def variants(family):
    # The source north closed slab is on +Z; its unflipped open slab is +X
    # and its flipped open slab is -X. Vanilla north/RIGHT opens onto +X,
    # so source hinge_bit=true (flipped) is Java LEFT, not RIGHT. The source
    # neighbor-driven hinge choice is distinct from this physical mapping.
    # POWERED affects visuals only indirectly through native DoorBlock.OPEN.
    result = {}
    for facing, (half, part), hinge, opened in product(FACING_Y, (('lower', 'bottom'), ('upper', 'top')),
                                                       ('left', 'right'), (False, True)):
        suffix = '_open' if opened else '_closed'
        if hinge == 'left':
            suffix += '_flipped'
        if suffix == '_closed':
            suffix = ''
        name = f'{family}_door_{part}{suffix}'
        key = f'facing={facing},half={half},hinge={hinge},open={str(opened).lower()}'
        binding = {'model': f'{NS}:block/{name}'}
        if FACING_Y[facing]:
            binding['y'] = FACING_Y[facing]
        result[key] = binding
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    output = parser.parse_args().output / ASSETS / 'blockstates'
    output.mkdir(parents=True, exist_ok=True)
    for family in FAMILIES:
        payload = json.dumps({'variants': variants(family)}, indent=2, sort_keys=True) + '\n'
        (output / f'{family}_door.json').write_bytes(payload.encode('utf-8'))
    print(f'Generated {len(FAMILIES)} door blockstates.')


if __name__ == '__main__':
    main()
