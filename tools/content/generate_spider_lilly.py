"""Generate Red Spider Lilly assets from the original Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NAME = 'red_spider_lilly'
NS = 'bg_vampirebiome'
ID = f'{NS}:{NAME}'


def assets(archive):
    roots = {p.split('/')[0] for p in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    block = read(f'{bp}/blocks/vb/nature/{NAME}.json')['minecraft:block']
    item = read(f'{bp}/items/bg/nature/{NAME}.json')['minecraft:item']
    comps = block['components']
    item_comps = item['components']
    material = {'texture': ID, 'render_method': 'alpha_test_single_sided', 'ambient_occlusion': False}
    if (block['description']['identifier'] != ID or item['description']['identifier'] != ID
            or 'states' in block['description'] or block.get('permutations')
            or comps['minecraft:geometry'] != 'minecraft:geometry.cross'
            or comps['minecraft:material_instances'] != {'*': material}
            or item_comps['minecraft:block_placer']['block'] != ID
            or item_comps['minecraft:icon']['textures']['default'] != ID):
        raise ValueError('unexpected source geometry, material or item binding')
    terrain, icon = (read(f'{rp}/textures/{kind}_texture.json')['texture_data'][ID]['textures']
                     for kind in ('terrain', 'item'))
    if not isinstance(terrain, str) or terrain != icon:
        raise ValueError('expected one shared item and terrain sprite')
    sprite = archive.read(f'{rp}/{terrain}.png')
    if not sprite.startswith(b'\x89PNG\r\n\x1a\n'):
        raise ValueError('expected a source PNG')
    model = f'{NS}:block/{NAME}'
    item_model = f'{NS}:item/{NAME}'
    base = Path('assets') / NS
    data = {
        base / f'blockstates/{NAME}.json': {'variants': {'': {'model': model}}},
        base / f'models/block/{NAME}.json': {'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                                            'textures': {'cross': model}},
        base / f'models/item/{NAME}.json': {'parent': 'minecraft:item/generated', 'textures': {'layer0': model}},
        base / f'items/{NAME}.json': {'model': {'type': 'minecraft:model', 'model': item_model}},
    }
    for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if '=' in line)
        data[Path(f'assets/vampirebiomes_spider_lilly/lang/{locale.lower()}.json')] = {
            f'block.{NS}.{NAME}': names[f'tile.{ID}.name'], f'item.{NS}.{NAME}': names[f'item.{ID}'],
        }
    outputs = {p: (json.dumps(value, ensure_ascii=False, indent=2) + '\n').encode() for p, value in data.items()}
    outputs[base / f'textures/block/{NAME}.png'] = sprite
    return outputs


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
        print(f'Spider Lilly import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} Spider Lilly resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
