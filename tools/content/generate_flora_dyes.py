"""Generate the seven original flora-dye recipes for the named Java BlockItems.

Usage: python -B tools/content/generate_flora_dyes.py ARCHIVE OUTPUT
OUTPUT must not contain any target files. The five incoming BlockItems must be
registered before installing these recipes into a running mod.
"""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome:'
DATA = Path('data/bg_vampirebiome')
RECIPES = {
    'red_dye_from_eye_tall_plant': ('eye_tall_plant', 'red_dye'),
    'black_dye_from_soul_plant': ('soul_plant', 'black_dye'),
    'gray_dye_from_dead_flower': ('dead_flower', 'gray_dye'),
    'gray_dye_from_despair_flower': ('despair_flower', 'gray_dye'),
    'blue_dye_from_midnight_flower': ('midnight_flower', 'blue_dye'),
    'black_dye_from_lost_plant': ('lost_plant', 'black_dye'),
    'black_dye_from_tear_plant': ('tear_plant', 'black_dye'),
}
LEGACY = {'red_dye': 1, 'gray_dye': 8, 'black_dye': 16}


def resources(archive):
    bp, = {member.split('/')[0] for member in archive.namelist() if ' BP/' in member}
    outputs = {}
    for filename, (plant, color) in RECIPES.items():
        source = json.loads(archive.read(f'{bp}/recipes/vp/blocks/{filename}.json'))['minecraft:recipe_shapeless']
        ingredient = NS + plant
        item = json.loads(archive.read(f'{bp}/items/bg/nature/{plant}.json'))['minecraft:item']
        result = source['result']
        dye = 'minecraft:' + color
        expected_result = {'item': 'minecraft:dye', 'data': LEGACY[color]} if color in LEGACY else {'item': dye, 'count': 1}
        # The two gray recipes really declare red_dye_from_* IDs. Keep the
        # declared identity, not the archive filename, while mapping the result.
        name = f'{"red_dye" if color == "gray_dye" else color}_from_{plant}'
        recipe_id = NS + name
        single_plant = [{'item': ingredient}]
        if (item['description']['identifier'] != ingredient
                or item['components']['minecraft:block_placer']['block'] != ingredient
                or source != {'description': {'identifier': recipe_id}, 'tags': ['crafting_table'], 'group': color,
                              'ingredients': single_plant, 'unlock': single_plant, 'result': expected_result}):
            raise ValueError(f'unexpected source recipe or BlockItem declaration: {filename}')
        outputs[DATA / f'recipe/{name}.json'] = {
            'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'group': source['group'],
            'ingredients': [ingredient], 'result': {'id': dye, 'count': result.get('count', 1)},
        }
        outputs[DATA / f'advancement/recipes/misc/{name}.json'] = {
            'parent': 'minecraft:recipes/root',
            'criteria': {
                'has_plant': {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': ingredient}]}},
                'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': recipe_id}},
            },
            'requirements': [['has_plant', 'has_the_recipe']], 'rewards': {'recipes': [recipe_id]},
        }
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='original Bedrock archive')
    parser.add_argument('output', type=Path, help='Java resource root; existing targets are rejected')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = resources(archive)
        for path in sorted(outputs):
            target = args.output / path
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {path.as_posix()}')
        for path, payload in sorted(outputs.items()):
            target = args.output / path
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('x', encoding='utf-8', newline='\n') as stream:
                stream.write(json.dumps(payload, indent=2) + '\n')
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Flora dye import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} flora dye resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
