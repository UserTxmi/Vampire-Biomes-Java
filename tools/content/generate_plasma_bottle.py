"""Import the Plasma Bottle sprite and names from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'plasma_bottle'
ASSETS = f'assets/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_assets(archive, name=NAME):
    item_id = f'{NS}:{name}'
    model = f'{NS}:item/{name}'
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def encode(data):
        return (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    item = read_json(f'{bp}/items/bg/{name}.json')['minecraft:item']
    components = item['components']
    if item['description']['identifier'] != item_id:
        raise ValueError(f'Expected the {item_id} source item')
    icon = components['minecraft:icon']['textures']['default']
    atlas = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    sprite = atlas[icon]['textures']
    if not isinstance(sprite, str):
        raise ValueError(f'Expected one item atlas texture for {icon}')
    outputs = {
        f'{ASSETS}/items/{name}.json': encode({'model': {'type': 'minecraft:model', 'model': model}}),
        f'{ASSETS}/models/item/{name}.json': encode({
            'parent': 'minecraft:item/generated', 'textures': {'layer0': model},
        }),
        f'{ASSETS}/textures/item/{name}.png': archive.read(f'{rp}/{sprite}.png'),
    }
    prefix = f'item.{item_id}='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        outputs[f'assets/vampirebiomes_{name}/lang/{locale.lower()}.json'] = encode({f'item.{NS}.{name}': label})
    return outputs


def main(name=NAME, label='Plasma Bottle'):
    parser = argparse.ArgumentParser(description=f'Import the {label} sprite and names from the local Bedrock archive.')
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, name)
        for relative_path, payload in sorted(outputs.items()):
            path = args.output / relative_path
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'{label} import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for the {label}.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
