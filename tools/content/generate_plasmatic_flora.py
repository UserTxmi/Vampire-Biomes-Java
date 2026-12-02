"""Import Lost and Tear Plant visuals without replacing existing assets.

Usage: python -B tools/content/generate_plasmatic_flora.py ARCHIVE EXISTING OUTPUT
EXISTING contains the prior Tear half models and sprites; OUTPUT must not contain
any new target files. The archive has no flipbook for either plant.
"""
import argparse
import json
from pathlib import Path
import struct
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
NAMES = ('lost_plant', 'tear_plant')


def assets(archive, existing):
    bp, = {p.split('/')[0] for p in archive.namelist() if ' BP/' in p}
    rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}

    def read(member):
        raw = archive.read(member).decode('utf-8-sig')
        return json.loads('\n'.join(line for line in raw.splitlines() if not line.lstrip().startswith('//')))

    terrain = read(f'{rp}/textures/terrain_texture.json')['texture_data']
    icons = read(f'{rp}/textures/item_texture.json')['texture_data']
    flipbooks = read(f'{rp}/textures/flipbook_textures.json')
    data = {}
    pngs = {}

    def sprite(key):
        path = terrain[key]['textures']
        if not isinstance(path, str) or any(f.get('atlas_tile') == key or f.get('flipbook_texture') == path for f in flipbooks):
            raise ValueError(f'expected static terrain sprite for {key}')
        png = archive.read(f'{rp}/{path}.png')
        if not png.startswith(b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR' + struct.pack('>II', 16, 16)):
            raise ValueError(f'expected 16x16 PNG for {key}')
        return path, png

    for name in NAMES:
        identifier = f'{NS}:{name}'
        block = read(f'{bp}/blocks/vb/plasmatic/{name}.json')['minecraft:block']
        item = read(f'{bp}/items/bg/nature/{name}.json')['minecraft:item']
        components = block['components']
        item_components = item['components']
        if (block['description']['identifier'] != identifier or item['description']['identifier'] != identifier
                or item_components['minecraft:block_placer']['block'] != identifier):
            raise ValueError(f'unexpected block/item binding for {name}')
        if name == 'lost_plant':
            material = {'texture': identifier, 'render_method': 'alpha_test_single_sided', 'ambient_occlusion': False}
            if (block.get('permutations') or 'states' in block['description']
                    or components['minecraft:geometry'] != 'minecraft:geometry.cross'
                    or components['minecraft:material_instances'] != {'*': material}):
                raise ValueError('unexpected Lost Plant visual')
            icon_key = identifier
            icon_path, png = sprite(icon_key)
            layer = f'{NS}:block/{name}'
            pngs[ASSETS / f'textures/block/{name}.png'] = png
            data[ASSETS / f'models/block/{name}.json'] = {
                'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': layer},
            }
            variants = {'': {'model': layer}}
        else:
            half_state = f'{NS}:upper_block_bit'
            if block['description']['states'] != {half_state: [False, True]} or len(block['permutations']) != 2:
                raise ValueError('unexpected Tear Plant states')
            variants = {}
            for half, condition, suffix, mesh, sy, ty in (
                    ('lower', '!', 'bottom', 'tall_plant.l', 2, 0.5),
                    ('upper', '', 'upper', 'tall_plant_u', -2, -0.5)):
                visual, = [p['components'] for p in block['permutations']
                           if p['condition'] == f"{condition}q.block_state('{half_state}')"]
                key = f'{identifier}_{suffix}'
                material = {'texture': key, 'render_method': 'alpha_test_single_sided',
                            'face_dimming': True, 'ambient_occlusion': False}
                if (visual['minecraft:geometry'] != {'identifier': f'geometry.{NS}_{mesh}', 'bone_visibility': {'null': False}}
                        or visual['minecraft:transformation'] != {'translation': [0, ty, 0], 'scale': [1, sy, 1]}
                        or visual['minecraft:material_instances'] != {'*': material}):
                    raise ValueError(f'unexpected Tear Plant {half} visual')
                target = f'batch_tall_plant_tear_plant_{half}'
                layer = f'{NS}:block/{target}'
                model = json.loads((existing / ASSETS / f'models/block/{target}.json').read_bytes())
                icon_path, png = sprite(key)
                texture = existing / ASSETS / f'textures/block/{target}.png'
                if (model != {'parent': f'{NS}:block/batch_tall_plant_{half}', 'textures': {'plant': layer}}
                        or texture.read_bytes() != png or texture.with_suffix('.png.mcmeta').exists()):
                    raise ValueError(f'existing Tear Plant {half} asset does not match source')
                variants[f'half={half}'] = {'model': layer}
            icon_key = f'{identifier}_upper'
        if (item_components['minecraft:icon']['textures']['default'] != icon_key
                or icons[icon_key]['textures'] != icon_path):
            raise ValueError(f'item and terrain sprite do not match for {name}')
        data[ASSETS / f'blockstates/{name}.json'] = {'variants': variants}
        data[ASSETS / f'models/item/{name}.json'] = {'parent': 'minecraft:item/generated', 'textures': {'layer0': layer}}
        data[ASSETS / f'items/{name}.json'] = {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{name}'}}

    for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
        names = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                     if '=' in line)
        data[Path(f'assets/vampirebiomes_plasmatic_flora/lang/{locale.lower()}.json')] = {
            f'{prefix}.{NS}.{name}': names[key] for name in NAMES for prefix, key in
            (('block', f'tile.{NS}:{name}.name'), ('item', f'item.{NS}:{name}'))
        }
    return {**pngs, **{path: (json.dumps(value, ensure_ascii=False, indent=2) + '\n').encode()
                       for path, value in data.items()}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('existing', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = assets(archive, args.existing)
        for path in sorted(outputs):
            target = args.output / path
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {path.as_posix()}')
        for path, payload in sorted(outputs.items()):
            target = args.output / path
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as stream:
                stream.write(payload)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Plasmatic flora import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} plasmatic flora resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
