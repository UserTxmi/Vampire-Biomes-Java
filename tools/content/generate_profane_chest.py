"""Import the closed Profane Chest model and resources from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
NAME = 'profane_chest'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
DATA = f'data/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_chest(archive):
    roots = {path.split('/', 1)[0] for path in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, value):
        outputs[path] = (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/entity/chest_profane.json')['minecraft:block']
    item = read_json(f'{bp}/items/bg/chest/profane.json')['minecraft:item']
    entity = read_json(f'{rp}/entity/bg/chest/profane.json')['minecraft:client_entity']['description']
    if (block['description']['identifier'] != ID or item['description']['identifier'] != ID
            or entity['identifier'] != ID or entity['materials']['default'] != 'entity_alphatest'
            or 'minecraft:loot' in block['components']):
        raise ValueError('Unexpected Profane Chest block, entity, or item definition')
    icon = item['components']['minecraft:icon']['textures']['default']
    atlas = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    for folder, sprite in (('block', entity['textures']['default']), ('item', atlas[icon]['textures'])):
        outputs[f'{ASSETS}/textures/{folder}/{NAME}.png'] = archive.read(f'{rp}/{sprite}.png')

    geometries = read_json(f'{rp}/models/entity/bg/chest/profane.json')['minecraft:geometry']
    geometry, = (g for g in geometries if g['description']['identifier'] == entity['geometry']['default'])
    model = f'{NS}:block/{NAME}'
    emit(f'{ASSETS}/models/block/{NAME}.json', chest_model(geometry, model))
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {
        f'facing={face}': {'model': model, **({'y': angle} if angle else {})}
        for face, angle in (('north', 0), ('east', 90), ('south', 180), ('west', 270))
    }})
    item_model = f'{NS}:item/{NAME}'
    emit(f'{ASSETS}/models/item/{NAME}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': item_model}})
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': item_model}})
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if line and not line.startswith('#') and '=' in line)
        name = names[f'tile.{ID}.name']
        if not name == names[f'item.{ID}'] == names[f'entity.{ID}.name']:
            raise ValueError(f'{locale} gives Profane Chest inconsistent labels')
        emit(f'assets/vampirebiomes_chest/lang/{locale.lower()}.json', {'block.vampirebiomes.profane_chest': name})

    recipe = read_json(f'{bp}/recipes/vp/blocks/profane_chest.json')['minecraft:recipe_shaped']
    if (recipe['description']['identifier'] != ID or recipe['tags'] != ['crafting_table']
            or recipe['pattern'] != ['AAA', 'ACA', 'AAA'] or recipe['key'] != {'A': f'{NS}:profane_planks', 'C': 'minecraft:chest'}
            or recipe['result'] != {'item': ID, 'count': 1} or recipe['unlock'] != [{'item': f'{NS}:profane_planks'}]):
        raise ValueError('Unexpected Profane Chest recipe or unlock')
    emit(f'{DATA}/recipe/profane_chest.json', {
        'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': recipe['pattern'],
        'key': recipe['key'], 'result': {'id': ID, 'count': recipe['result']['count']},
    })
    emit(f'{DATA}/advancement/recipes/decorations/profane_chest.json', {
        'parent': 'minecraft:recipes/root',
        'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                        'conditions': {'items': [{'items': recipe['unlock'][0]['item']}]}}},
        'requirements': [['has_ingredient']], 'rewards': {'recipes': [ID]},
    })
    emit(f'{DATA}/loot_table/blocks/profane_chest.json', {
        'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/profane_chest',
        'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                   'entries': [{'type': 'minecraft:item', 'name': ID}]}],
    })
    return outputs



def chest_model(geometry, texture):
    width, height = (geometry['description'][key] for key in ('texture_width', 'texture_height'))
    elements = []
    for bone in geometry['bones']:
        if 'rotation' in bone or 'binding' in bone:
            raise ValueError('Unexpected Profane Chest bone transform')
        for cube in bone.get('cubes', []):
            if set(cube) - {'origin', 'size', 'inflate', 'uv'}:
                raise ValueError('Expected an unrotated Profane Chest cuboid')
            x, y, z = cube['origin']
            dx, dy, dz = cube['size']
            inflate = cube.get('inflate', 0)
            faces = {}
            for side, face in cube['uv'].items():
                u, v = face['uv']
                du, dv = face['uv_size']
                faces[side] = {'texture': '#chest', 'uv': [16 * u / width, 16 * v / height,
                                                           16 * (u + du) / width, 16 * (v + dv) / height]}
            elements.append({
                'from': [round(value - inflate, 6) for value in (x + 8, y, z + 8)],
                'to': [round(value + inflate, 6) for value in (x + 8 + dx, y + dy, z + 8 + dz)], 'faces': faces,
            })
    return {'ambientocclusion': False, 'textures': {'chest': texture, 'particle': '#chest'}, 'elements': elements}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_chest(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Profane Chest import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} resources for Profane Chest.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
