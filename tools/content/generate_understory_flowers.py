"""Generate understory flower assets from the original Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
FLOWERS = {'dead_flower': 'dead_flower', 'despair_flower': 'despair_flower_active',
           'midnight_flower': 'midnight_flower'}


def assets(archive):
    roots = {p.split('/')[0] for p in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read(path):
        return json.loads(archive.read(path))

    data, sprites = {}, {}
    base = Path('assets') / NS
    terrain, icons = (read(f'{rp}/textures/{kind}_texture.json')['texture_data'] for kind in ('terrain', 'item'))
    for name, sprite_name in FLOWERS.items():
        identifier = f'{NS}:{name}'
        sprite_key = f'{NS}:{sprite_name}'
        block = read(f'{bp}/blocks/vb/nature/{name}.json')['minecraft:block']
        item = read(f'{bp}/items/bg/nature/{name}.json')['minecraft:item']
        components = block['components']
        material = {'texture': sprite_key, 'render_method': 'alpha_test_single_sided', 'ambient_occlusion': False}
        if (block['description']['identifier'] != identifier or item['description']['identifier'] != identifier
                or components['minecraft:geometry'] != 'minecraft:geometry.cross'
                or components['minecraft:material_instances'] != {'*': material}
                or item['components']['minecraft:block_placer']['block'] != identifier
                or item['components']['minecraft:icon']['textures']['default'] != sprite_key):
            raise ValueError(f'unexpected source block or item binding for {identifier}')
        if name == 'despair_flower':
            if block['description']['states'] != {f'{NS}:active': [True, False]}:
                raise ValueError('expected Despair Flower to start active')
            active, = [p['components'] for p in block['permutations']
                       if p['condition'] == f"q.block_state('{NS}:active')"]
            inactive, = [p['components'] for p in block['permutations']
                         if p['condition'] == f"!q.block_state('{NS}:active')"]
            inactive_key = f'{NS}:despair_flower_inactive'
            if (len(block['permutations']) != 2
                    or active != {'minecraft:material_instances': {'*': {**material, 'face_dimming': False}}}
                    or inactive != {'minecraft:material_instances': {'*': {
                        **material, 'texture': inactive_key, 'face_dimming': False,
                    }}}):
                raise ValueError('unexpected Despair Flower material permutations')
            path = terrain[inactive_key]['textures']
            png = archive.read(f'{rp}/{path}.png')
            if not png.startswith(b'\x89PNG\r\n\x1a\n'):
                raise ValueError('expected a source Despair Flower inactive PNG')
            sprites[base / 'textures/block/despair_flower_inactive.png'] = png
            data[base / 'models/block/despair_flower_inactive.json'] = {
                'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                'textures': {'cross': f'{NS}:block/despair_flower_inactive'},
            }
        elif 'states' in block['description'] or block.get('permutations'):
            raise ValueError(f'unexpected source states for {identifier}')
        sprite_path = terrain[sprite_key]['textures']
        if not isinstance(sprite_path, str) or sprite_path != icons[sprite_key]['textures']:
            raise ValueError(f'expected one shared item and terrain sprite for {identifier}')
        sprite = archive.read(f'{rp}/{sprite_path}.png')
        if not sprite.startswith(b'\x89PNG\r\n\x1a\n'):
            raise ValueError(f'expected a source PNG for {identifier}')
        sprites[base / f'textures/block/{name}.png'] = sprite
        model, item_model = f'{NS}:block/{name}', f'{NS}:item/{name}'
        variants = {'': {'model': model}} if name != 'despair_flower' else {
            'active=true': {'model': model}, 'active=false': {'model': model + '_inactive'},
        }
        data[base / f'blockstates/{name}.json'] = {'variants': variants}
        data[base / f'models/block/{name}.json'] = {'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                                                  'textures': {'cross': model}}
        data[base / f'models/item/{name}.json'] = {'parent': 'minecraft:item/generated', 'textures': {'layer0': model}}
        data[base / f'items/{name}.json'] = {'model': {'type': 'minecraft:model', 'model': item_model}}
    for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if '=' in line)
        data[Path(f'assets/vampirebiomes_understory_flowers/lang/{locale.lower()}.json')] = {
            f'{kind}.{NS}.{name}': names[key] for name in FLOWERS for kind, key in (
                ('block', f'tile.{NS}:{name}.name'), ('item', f'item.{NS}:{name}'))
        }
    return {p: (json.dumps(value, ensure_ascii=False, indent=2) + '\n').encode() for p, value in data.items()} | sprites


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('output', type=Path, help='Java resource root with no existing target files')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = assets(archive)
        for path in sorted(outputs):
            target = args.output / path
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {path.as_posix()}')
        for path, data in sorted(outputs.items()):
            target = args.output / path
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as out:
                out.write(data)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Understory flowers import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} understory flower resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
