"""Import the original Dead, Profane, and Plasmatic trapdoor recipes and unlocks.

Usage: python -B tools/content/generate_trapdoor_recipes.py ARCHIVE OUTPUT
OUTPUT is a Java gameplay resource root without the six target files.
"""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
DATA = Path('data') / NS
SOURCES = {'dead': 'trapdoor', 'profane': 'profane_trapdoor', 'plasmatic': 'plasmatic_trapdoor'}


def import_recipes(archive):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    outputs = {}
    for family, source_name in SOURCES.items():
        name = f'{family}_trapdoor'
        identifier = f'{NS}:{name}'
        plank = f'{NS}:{family}_planks'
        source = json.loads(archive.read(f'{bp}/recipes/vp/blocks/{source_name}.json'))['minecraft:recipe_shaped']
        if source != {
            'description': {'identifier': identifier}, 'tags': ['crafting_table'],
            'pattern': ['XXX', 'XXX'], 'key': {'X': plank}, 'unlock': [{'item': plank}], 'result': identifier,
        }:
            raise ValueError(f'unexpected source recipe for {identifier}')
        result = source['result']  # Source is a bare item identifier, i.e. one result.
        unlock, = source['unlock']
        outputs[DATA / f'recipe/{name}.json'] = {
            'type': 'minecraft:crafting_shaped', 'category': 'building',
            'pattern': source['pattern'], 'key': source['key'], 'result': {'id': result, 'count': 1},
        }
        outputs[DATA / f'advancement/recipes/building_blocks/{name}.json'] = {
            'parent': 'minecraft:recipes/root',
            'criteria': {
                'has_planks': {'trigger': 'minecraft:inventory_changed',
                               'conditions': {'items': [{'items': unlock['item']}]}},
                'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': identifier}},
            },
            'requirements': [['has_planks', 'has_the_recipe']],
            'rewards': {'recipes': [identifier]},
        }
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='original Bedrock .mcaddon')
    parser.add_argument('output', type=Path, help='Java gameplay resource root without existing recipe targets')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_recipes(archive)
        for relative in sorted(outputs):
            path = args.output / relative
            if path.exists() or path.is_symlink():
                raise ValueError(f'output already exists: {relative.as_posix()}')
        for relative, document in sorted(outputs.items()):
            path = args.output / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open('xb') as stream:
                stream.write((json.dumps(document, indent=2) + '\n').encode('utf-8'))
    except (BadZipFile, KeyError, TypeError, ValueError, OSError) as error:
        print(f'Trapdoor recipe import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} trapdoor recipe resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
