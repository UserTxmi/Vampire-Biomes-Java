"""Import the decorative Pot from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
ID = f'{NS}:pot'
ASSETS = f'assets/{NS}'
DATA = f'data/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_pot(archive):
    roots = {path.split('/', 1)[0] for path in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, value):
        outputs[path] = (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/pot.json')['minecraft:block']
    item = read_json(f'{bp}/items/bg/construction/pot.json')['minecraft:item']
    components = block['components']
    item_components = item['components']
    icon = item_components['minecraft:icon']['textures']['default']
    expected_materials = {'*': {'texture': ID, 'render_method': 'opaque', 'ambient_occlusion': False}}
    if (block['description']['identifier'] != ID or item['description']['identifier'] != ID
            or components['minecraft:material_instances'] != expected_materials or 'minecraft:loot' in components
            or item_components['minecraft:block_placer']['block'] != ID or icon != ID):
        raise ValueError('Unexpected Pot block or item definition')
    terrain = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    items = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    for folder, sprite in (('block', terrain[ID]['textures']), ('item', items[icon]['textures'])):
        outputs[f'{ASSETS}/textures/{folder}/pot.png'] = archive.read(f'{rp}/{sprite}.png')

    geometries = read_json(f'{rp}/models/blocks/bg/pot.json')['minecraft:geometry']
    geometry, = (g for g in geometries if g['description']['identifier'] == components['minecraft:geometry'])
    model = f'{NS}:block/pot'
    emit(f'{ASSETS}/models/block/pot.json', pot_model(geometry, model))
    emit(f'{ASSETS}/blockstates/pot.json', {'variants': {'': {'model': model}}})
    item_model = f'{NS}:item/pot'
    emit(f'{ASSETS}/models/item/pot.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': item_model}})
    emit(f'{ASSETS}/items/pot.json', {'model': {'type': 'minecraft:model', 'model': item_model}})
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if line and not line.startswith('#') and '=' in line)
        name = names[f'tile.{ID}.name']
        if names[f'item.{ID}'] != name:
            raise ValueError(f'{locale} gives Pot different block and item labels')
        emit(f'assets/vampirebiomes_decorative_pot/lang/{locale.lower()}.json', {'block.vampirebiomes.pot': name})

    recipe = read_json(f'{bp}/recipes/vp/blocks/pot.json')['minecraft:recipe_shaped']
    if (recipe['description']['identifier'] != ID or recipe['tags'] != ['crafting_table']
            or recipe['pattern'] != ['AAA', 'A A', 'AAA'] or recipe['key'] != {'A': 'minecraft:brick'}
            or recipe['result'] != {'item': ID, 'count': 1} or recipe['unlock'] != [{'item': 'minecraft:brick'}]):
        raise ValueError('Unexpected Pot recipe or unlock')
    emit(f'{DATA}/recipe/pot.json', {
        'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': recipe['pattern'],
        'key': recipe['key'], 'result': {'id': ID, 'count': recipe['result']['count']},
    })
    emit(f'{DATA}/advancement/recipes/decorations/pot.json', {
        'parent': 'minecraft:recipes/root',
        'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                        'conditions': {'items': [{'items': recipe['unlock'][0]['item']}]}}},
        'requirements': [['has_ingredient']], 'rewards': {'recipes': [ID]},
    })
    emit(f'{DATA}/loot_table/blocks/pot.json', {
        'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/pot',
        'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                   'entries': [{'type': 'minecraft:item', 'name': ID}]}],
    })
    return outputs


def pot_model(geometry, texture):
    description = geometry['description']
    width, height = description['texture_width'], description['texture_height']
    bone, = geometry['bones']
    if bone['pivot'] != [0, 0, 0] or 'rotation' in bone or 'parent' in bone:
        raise ValueError('Unexpected Pot bone transform')
    elements = []
    for cube in bone['cubes']:
        if set(cube) != {'origin', 'size', 'uv'}:
            raise ValueError('Expected an untransformed Pot cuboid')
        x, y, z = cube['origin']
        dx, dy, dz = cube['size']
        faces = {}
        for side, face in cube['uv'].items():
            u, v = face['uv']
            du, dv = face['uv_size']
            faces[side] = {'texture': '#pot', 'uv': [16 * u / width, 16 * v / height,
                                                    16 * (u + du) / width, 16 * (v + dv) / height]}
        elements.append({'from': [x + 8, y, z + 8], 'to': [x + dx + 8, y + dy, z + dz + 8], 'faces': faces})
    return {'ambientocclusion': False, 'textures': {'pot': texture, 'particle': '#pot'}, 'elements': elements}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_pot(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Decorative Pot import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} resources for the decorative Pot.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
