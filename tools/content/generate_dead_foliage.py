"""Import the visual resources and names for Dead Leaves, Side Flower, and Sapling."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
LEAVES = 'dead_leaves'
FLOWER = 'dead_side_flower'
SAPLING = 'dead_sapling'
POTTED = 'potted_dead_sapling'
POTTED_NAMES = ('Potted Dead Sapling', 'Retoño muerto en maceta', 'Retoño muerto en maceta', 'Muda Morta em Vaso')
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_dead_foliage(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, value):
        outputs[path] = (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    terrain = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    items = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    for name, source in ((LEAVES, 'leaves'), (FLOWER, 'side_flower'), (SAPLING, 'sapling')):
        definition = read_json(f'{bp}/blocks/vb/dead/{source}.json')['minecraft:block']
        block_id = f'{NS}:{name}'
        if definition['description']['identifier'] != block_id:
            raise ValueError(f'{source} does not define {block_id}')
        components = definition['components']
        texture = components['minecraft:material_instances']['*']['texture']
        sprite = terrain[texture]['textures']
        outputs[f'{ASSETS}/textures/block/{name}.png'] = archive.read(f'{rp}/{sprite}.png')
        model = f'{NS}:block/{name}'
        if name == LEAVES:
            emit(f'{ASSETS}/models/block/{name}.json', {
                'parent': 'minecraft:block/cube_all', 'textures': {'all': model},
            })
            variants = {'': {'model': model}}
            item_model = model
        elif name == SAPLING:
            item = read_json(f'{bp}/items/bg/dead/sapling.json')['minecraft:item']
            item_components = item['components']
            if (components['minecraft:geometry'] != 'minecraft:geometry.cross'
                    or 'minecraft:flower_pottable' not in components or 'minecraft:loot' in components
                    or item['description']['identifier'] != block_id
                    or item_components['minecraft:block_placer']['block'] != block_id):
                raise ValueError(f'Unexpected block or item definition for {block_id}')
            icon = item_components['minecraft:icon']['textures']['default']
            icon_sprite = items[icon]['textures']
            icon_model = model
            if icon_sprite != sprite:
                outputs[f'{ASSETS}/textures/item/{name}.png'] = archive.read(f'{rp}/{icon_sprite}.png')
                icon_model = f'{NS}:item/{name}'
            item_model = f'{NS}:item/{name}'
            emit(f'{ASSETS}/models/item/{name}.json', {
                'parent': 'minecraft:item/generated', 'textures': {'layer0': icon_model},
            })
            emit(f'{ASSETS}/models/block/{name}.json', {
                'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': model},
            })
            variants = {'': {'model': model}}
            emit(f'{ASSETS}/models/block/{POTTED}.json', {
                'parent': 'minecraft:block/flower_pot_cross', 'textures': {'plant': model},
            })
            emit(f'{ASSETS}/blockstates/{POTTED}.json', {'variants': {'': {'model': f'{NS}:block/{POTTED}'}}})
        else:
            item = read_json(f'{bp}/items/bg/nature/{name}.json')['minecraft:item']
            item_components = item['components']
            if (item['description']['identifier'] != block_id
                    or item_components['minecraft:block_placer']['block'] != block_id):
                raise ValueError(f'Unexpected item definition for {block_id}')
            icon = item_components['minecraft:icon']['textures']['default']
            outputs[f'{ASSETS}/textures/item/{name}.png'] = archive.read(f"{rp}/{items[icon]['textures']}.png")
            item_model = f'{NS}:item/{name}'
            emit(f'{ASSETS}/models/item/{name}.json', {
                'parent': 'minecraft:item/generated', 'textures': {'layer0': item_model},
            })
            geometry_id = components['minecraft:geometry']['identifier']
            geometries = read_json(f'{rp}/models/blocks/bg/log_flower.json')['minecraft:geometry']
            geometry, = (entry for entry in geometries if entry['description']['identifier'] == geometry_id)
            emit(f'{ASSETS}/models/block/{name}.json', flower_model(geometry, model))
            variants = {f'block_face={face}': {'model': model, **({'y': angle} if angle else {})}
                        for face, angle in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}
        emit(f'{ASSETS}/blockstates/{name}.json', {'variants': variants})
        emit(f'{ASSETS}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': item_model}})

    for locale, potted_label in zip(LOCALES, POTTED_NAMES):
        names = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                     .decode('utf-8-sig').splitlines() if line and not line.startswith('#') and '=' in line)
        flower_label = names[f'tile.{NS}:{FLOWER}.name']
        if flower_label != names[f'item.{NS}:{FLOWER}']:
            raise ValueError(f'{locale} has different names for the flower block and item')
        emit(f'assets/vampirebiomes_dead_foliage/lang/{locale.lower()}.json', {
            f'block.vampirebiomes_foliage.{LEAVES}': names[f'tile.{NS}:{LEAVES}.name'],
            f'block.vampirebiomes_logs.{FLOWER}': flower_label,
            f'block.vampirebiomes_logs.{SAPLING}': names[f'tile.{NS}:{SAPLING}.name'],
            f'block.vampirebiomes_pots.{POTTED}': potted_label,
        })
    return outputs


def flower_model(geometry, texture):
    description = geometry['description']
    width, height = description['texture_width'], description['texture_height']
    bone, = geometry['bones']
    if bone['pivot'] != [0, 0, 0] or 'rotation' in bone:
        raise ValueError('Expected a single untransformed flower bone')
    elements = []
    for cube in bone['cubes']:
        x, y, z = cube['origin']
        sx, sy, sz = cube['size']
        px, py, pz = cube['pivot']
        rx, ry, rz = cube['rotation']
        if rx or rz or sy == 0 or (sx == 0) == (sz == 0):
            raise ValueError('Expected a vertical flower plane with a Y-axis rotation')
        faces = {}
        for face in ('east', 'west') if sx == 0 else ('north', 'south'):
            uv = cube['uv'][face]
            u, v = uv['uv']
            du, dv = uv['uv_size']
            faces[face] = {'texture': '#flower', 'uv': [16 * u / width, 16 * v / height,
                                                       16 * (u + du) / width, 16 * (v + dv) / height]}
        elements.append({
            'from': [x + 8, y, z + 8], 'to': [x + 8 + sx, y + sy, z + 8 + sz],
            'rotation': {'origin': [px + 8, py, pz + 8], 'axis': 'y', 'angle': ry},
            'shade': False, 'faces': faces,
        })
    return {'ambientocclusion': False, 'textures': {'flower': texture, 'particle': '#flower'}, 'elements': elements}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_dead_foliage(archive)
        for name, payload in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Dead foliage import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for Dead Leaves, Side Flower, and Sapling.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
