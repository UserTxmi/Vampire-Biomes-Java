"""Import the Torchiere model, sprites, names, and recipe from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
ID = f'{NS}:torchiere'
ASSETS = f'assets/{NS}'
DATA = f'data/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_torchiere(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, value):
        outputs[path] = (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    block = read_json(f'{bp}/blocks/vb/torchiere.json')['minecraft:block']
    item = read_json(f'{bp}/items/bg/construction/torchiere.json')['minecraft:item']
    components = block['components']
    item_components = item['components']
    materials = components['minecraft:material_instances']
    icon = item_components['minecraft:icon']['textures']['default']
    if (block['description']['identifier'] != ID or item['description']['identifier'] != ID
            or item_components['minecraft:block_placer']['block'] != ID or 'minecraft:loot' in components
            or set(materials) != {'*', 'flame'}):
        raise ValueError('Unexpected Torchiere block or item definition')
    for key, suffix in (('*', ''), ('flame', '_flame')):
        if materials[key] != {'texture': ID + suffix, 'render_method': 'alpha_test_single_sided',
                              'ambient_occlusion': False, 'face_dimming': key == '*'}:
            raise ValueError(f'Unexpected Torchiere material: {key}')

    terrain = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    items = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    for folder, name, source in (
        ('block', 'torchiere', terrain[materials['*']['texture']]['textures']),
        ('block', 'torchiere_flame', terrain[materials['flame']['texture']]['textures']),
        ('item', 'torchiere', items[icon]['textures']),
    ):
        outputs[f'{ASSETS}/textures/{folder}/{name}.png'] = archive.read(f'{rp}/{source}.png')
    flipbook, = (entry for entry in read_json(f'{rp}/textures/flipbook_textures.json')
                 if entry['atlas_tile'] == materials['flame']['texture'])
    if flipbook != {'atlas_tile': f'{ID}_flame', 'flipbook_texture': terrain[f'{ID}_flame']['textures'],
                    'ticks_per_frame': 2}:
        raise ValueError('Unexpected Torchiere flame flipbook')
    emit(f'{ASSETS}/textures/block/torchiere_flame.png.mcmeta', {'animation': {'frametime': flipbook['ticks_per_frame']}})

    geometries = read_json(f'{rp}/models/blocks/bg/torchiere.json')['minecraft:geometry']
    geometry, = (g for g in geometries if g['description']['identifier'] == components['minecraft:geometry']['identifier'])
    model = f'{NS}:block/torchiere'
    emit(f'{ASSETS}/models/block/torchiere.json', block_model(geometry, model))
    emit(f'{ASSETS}/blockstates/torchiere.json', {'variants': {'': {'model': model}}})
    item_model = f'{NS}:item/torchiere'
    emit(f'{ASSETS}/models/item/torchiere.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': item_model}})
    emit(f'{ASSETS}/items/torchiere.json', {'model': {'type': 'minecraft:model', 'model': item_model}})
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if line and not line.startswith('#') and '=' in line)
        name = names[f'tile.{ID}.name']
        if names[f'item.{ID}'] != name:
            raise ValueError(f'{locale} gives Torchiere different block and item labels')
        emit(f'assets/vampirebiomes_torchiere/lang/{locale.lower()}.json', {'block.vampirebiomes.torchiere': name})

    recipe = read_json(f'{bp}/recipes/vp/blocks/torchiere.json')['minecraft:recipe_shaped']
    if (recipe['description']['identifier'] != ID or recipe['tags'] != ['crafting_table']
            or recipe['pattern'] != ['BB', 'AA', 'AA']
            or recipe['key'] != {'A': {'item': 'minecraft:stick'}, 'B': {'tag': 'minecraft:coals'}}
            or recipe['result'] != {'item': ID, 'count': 4} or recipe['unlock'] != [{'item': 'minecraft:coal'}]):
        raise ValueError('Unexpected Torchiere recipe or unlock')
    emit(f'{DATA}/recipe/torchiere.json', {
        'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': recipe['pattern'],
        'key': {'A': recipe['key']['A']['item'], 'B': '#' + recipe['key']['B']['tag']},
        'result': {'id': ID, 'count': recipe['result']['count']},
    })
    emit(f'{DATA}/advancement/recipes/decorations/torchiere.json', {
        'parent': 'minecraft:recipes/root',
        'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                        'conditions': {'items': [{'items': recipe['unlock'][0]['item']}]}}},
        'requirements': [['has_ingredient']], 'rewards': {'recipes': [ID]},
    })
    emit(f'{DATA}/loot_table/blocks/torchiere.json', {
        'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/torchiere',
        'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                   'entries': [{'type': 'minecraft:item', 'name': ID}]}],
    })
    return outputs


def block_model(geometry, model):
    dimensions = geometry['description']
    if (dimensions['texture_width'], dimensions['texture_height']) != (16, 16):
        raise ValueError('Expected Torchiere 16-by-16 face UV units')
    elements = []
    for bone in geometry['bones']:
        if bone['pivot'] != [0, 0, 0] or 'rotation' in bone or 'parent' in bone:
            raise ValueError('Unexpected Torchiere bone transform')
        for cube in bone['cubes']:
            x, y, z = cube['origin']
            width, height, depth = cube['size']
            faces = {}
            for direction, data in cube['uv'].items():
                u, v = data['uv']
                du, dv = data['uv_size']
                flame = data.get('material_instance') == 'flame'
                if data.get('material_instance') not in (None, 'flame'):
                    raise ValueError('Unexpected Torchiere face material')
                faces[direction] = {'uv': [u, v, u + du, v + dv], 'texture': '#flame' if flame else '#body'}
            element = {'from': [x + 8, y, z + 8], 'to': [x + 8 + width, y + height, z + 8 + depth], 'faces': faces}
            if 'rotation' in cube:
                rx, ry, rz = cube['rotation']
                px, py, pz = cube['pivot']
                if rx or rz or abs(ry) != 45 or depth != 0 or any(f['texture'] != '#flame' for f in faces.values()):
                    raise ValueError('Unexpected Torchiere flame-plane transform')
                element['rotation'] = {'origin': [px + 8, py, pz + 8], 'axis': 'y', 'angle': ry}
                element['shade'] = False
                element['light_emission'] = 15
            elements.append(element)
    return {'ambientocclusion': False, 'textures': {'particle': '#body', 'body': model, 'flame': model + '_flame'},
            'elements': elements}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_torchiere(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Torchiere import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} resources for Torchiere.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
