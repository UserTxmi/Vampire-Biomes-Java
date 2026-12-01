"""Import the Dead, Profane, and Plasmatic door icons, flat models, and names.

Run from the repository root:
  python -B tools/content/generate_door_inventory.py ARCHIVE OUTPUT

Only inventory assets and the dedicated door language files are written.
"""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
LANG = Path('assets/vampirebiomes_door_inventory/lang')
FAMILIES = ('dead', 'profane', 'plasmatic')
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def encode(value):
    return (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')


def source_label(lines, source_key, locale):
    prefix = source_key + '='
    values = [line[len(prefix):] for line in lines if line.startswith(prefix)]
    if len(values) != 1 or not values[0].strip():
        raise ValueError(f'Expected one nonempty {source_key} label in {locale}')
    return values[0]


def import_assets(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    atlas = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    translations = {locale: archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    for locale in LOCALES}
    labels = {locale: {} for locale in LOCALES}
    outputs = {}
    for family in FAMILIES:
        name = f'{family}_door'
        identifier = f'{NS}:{name}'
        item = read_json(f'{bp}/items/bg/{family}/door.json')['minecraft:item']
        block = read_json(f'{bp}/blocks/vb/{family}/door.json')['minecraft:block']
        components = item['components']
        if (item['description']['identifier'] != identifier or block['description']['identifier'] != identifier
                or components['minecraft:block_placer'] != {'block': identifier, 'replace_block_item': True}):
            raise ValueError(f'Expected the replacement block item for {identifier}')
        icon = components['minecraft:icon']['textures']['default']
        sprite = atlas[icon]['textures']
        if not isinstance(sprite, str) or not sprite.startswith('textures/wypnt/vb/items/'):
            raise ValueError(f'Expected a dedicated inventory sprite for {identifier}')
        png = archive.read(f'{rp}/{sprite}.png')
        if not png.startswith(b'\x89PNG\r\n\x1a\n'):
            raise ValueError(f'Expected a PNG for {icon}')

        model = f'{NS}:item/{name}'
        outputs[ASSETS / f'items/{name}.json'] = encode({'model': {'type': 'minecraft:model', 'model': model}})
        outputs[ASSETS / f'models/item/{name}.json'] = encode({
            'parent': 'minecraft:item/generated', 'textures': {'layer0': model},
        })
        outputs[ASSETS / f'textures/item/{name}.png'] = png
        # Keep the two source labels independent, even when they currently agree.
        for locale, lines in translations.items():
            labels[locale][f'item.{NS}.{name}'] = source_label(lines, f'item.{identifier}', locale)
            labels[locale][f'block.{NS}.{name}'] = source_label(lines, f'tile.{identifier}.name', locale)
    for locale, names in labels.items():
        outputs[LANG / f'{locale.lower()}.json'] = encode(names)
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='local original Bedrock .mcaddon')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive)
        for relative, payload in sorted(outputs.items()):
            path = args.output / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, TypeError, ValueError, OSError) as error:
        print(f'Door inventory import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} door inventory resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
