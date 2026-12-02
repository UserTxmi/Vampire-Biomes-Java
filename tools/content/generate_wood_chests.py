"""Import closed Dead and Plasmatic Chest models, icons, labels and recipes."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

from generate_profane_chest import chest_model

NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
DATA = Path('data') / NS
CENTERS = {'dead': 'minecraft:chest', 'plasmatic': 'minecraft:gold_ingot'}


def assets(archive):
    paths = archive.namelist()
    bp, = {p.split('/')[0] for p in paths if ' BP/' in p}
    rp, = {p.split('/')[0] for p in paths if ' RP/' in p}

    def read(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    data, sprites = {}, {}
    atlas = read(f'{rp}/textures/item_texture.json')['texture_data']
    for wood, center in CENTERS.items():
        name = wood + '_chest'
        identifier = f'{NS}:{name}'
        block = read(f'{bp}/blocks/vb/entity/chest_{wood}.json')['minecraft:block']
        item = read(f'{bp}/items/bg/chest/{wood}.json')['minecraft:item']
        source = read(f'{bp}/entities/bg/chest/{wood}.json')['minecraft:entity']
        client = read(f'{rp}/entity/bg/chest/{wood}.json')['minecraft:client_entity']['description']
        mesh = client['geometry']['default']
        geometry, = [g for g in read(f'{rp}/models/entity/bg/chest/{wood}.json')['minecraft:geometry']
                     if g['description']['identifier'] == mesh]
        components = item['components']
        if (any(desc['identifier'] != identifier for desc in (block['description'], item['description'],
                                                             source['description'], client))
                or source['components']['minecraft:inventory']['inventory_size'] != 27
                or components['minecraft:block_placer'] != {'block': f'{NS}:dummy'}
                or components['minecraft:max_stack_size'] != 64
                or components['minecraft:icon']['textures']['default'] != identifier
                or client['materials']['default'] != 'entity_alphatest'
                or mesh != f'geometry.{NS}_{name}'):
            raise ValueError(f'unexpected source chest bindings: {identifier}')
        for folder, path in (('block', client['textures']['default']), ('item', atlas[identifier]['textures'])):
            png = archive.read(f'{rp}/{path}.png')
            if not png.startswith(b'\x89PNG\r\n\x1a\n'):
                raise ValueError(f'expected a PNG: {path}')
            sprites[ASSETS / f'textures/{folder}/{name}.png'] = png

        model, icon = (f'{NS}:{folder}/{name}' for folder in ('block', 'item'))
        data[ASSETS / f'models/block/{name}.json'] = chest_model(geometry, model)
        data[ASSETS / f'blockstates/{name}.json'] = {'variants': {
            f'facing={face}': {'model': model, **({'y': degree} if degree else {})}
            for face, degree in (('north', 0), ('east', 90), ('south', 180), ('west', 270))
        }}
        data[ASSETS / f'models/item/{name}.json'] = {'parent': 'minecraft:item/generated', 'textures': {'layer0': icon}}
        data[ASSETS / f'items/{name}.json'] = {'model': {'type': 'minecraft:model', 'model': icon}}
        planks = f'{NS}:{wood}_planks'
        recipe = read(f'{bp}/recipes/vp/blocks/{name}.json')['minecraft:recipe_shaped']
        if recipe != {'description': {'identifier': identifier}, 'tags': ['crafting_table'],
                      'pattern': ['AAA', 'ACA', 'AAA'], 'key': {'A': planks, 'C': center},
                      'unlock': [{'item': planks}], 'result': {'item': identifier, 'count': 1}}:
            raise ValueError(f'unexpected source recipe: {identifier}')
        data[DATA / f'recipe/{name}.json'] = {'type': 'minecraft:crafting_shaped', 'category': 'misc',
                                             'pattern': recipe['pattern'], 'key': recipe['key'],
                                             'result': {'id': identifier, 'count': 1}}
        data[DATA / f'advancement/recipes/building_blocks/{name}.json'] = {
            'parent': 'minecraft:recipes/root',
            'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                            'conditions': {'items': [{'items': planks}]}}},
            'requirements': [['has_ingredient']], 'rewards': {'recipes': [identifier]},
        }

    for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
        names = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                     if '=' in line)
        labels = {}
        for wood in CENTERS:
            name = wood + '_chest'
            identifier = f'{NS}:{name}'
            label = names[f'tile.{identifier}.name']
            if not label == names[f'item.{identifier}'] == names[f'entity.{identifier}.name']:
                raise ValueError(f'inconsistent {locale} labels for {identifier}')
            labels[f'block.vampirebiomes.{name}'] = label
        data[Path(f'assets/vampirebiomes_wood_chests/lang/{locale.lower()}.json')] = labels
    return sprites | {path: (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode()
                      for path, value in data.items()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('output', type=Path, help='Java resource root; all targets must be absent')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = assets(archive)
        for path in sorted(outputs):
            target = args.output / path
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {path.as_posix()}')
        for path, value in sorted(outputs.items()):
            target = args.output / path
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as stream:
                stream.write(value)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Wood chest import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} wood chest resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
