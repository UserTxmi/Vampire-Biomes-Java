"""Bind the original trapdoor GUI transform and translations to the existing block models.

Usage: python -B tools/content/generate_trapdoor_inventory.py ARCHIVE OUTPUT
The source has no dedicated icons. Models reference the existing closed-bottom
meshes and their terrain sprites; this does not copy PNGs or write block art.
OUTPUT must not already contain any of the inventory targets.
"""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

from generate_door_inventory import LOCALES, encode, source_label
from generate_trapdoor_visuals import ASSETS, MATERIALS, NS, poses, read_element, source_binding

LANG = Path('assets/vampirebiomes_trapdoor_inventory/lang')


def import_assets(archive):
    roots = {name.split('/', 1)[0] for name in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    geometry, = read_json(f'{rp}/models/blocks/bg/trapdoor.json')['minecraft:geometry']
    element = read_element(geometry)
    # Java's explicit display has no automatic fit-to-frame step. Retain
    # the authored GUI translation only; do not invent a rotation or scale.
    display = {'gui': {'translation': geometry['item_display_transforms']['gui']['translation']}}
    atlas = read_json(f'{rp}/textures/item_texture.json')['texture_data']
    translations = {locale: archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    for locale in LOCALES}
    labels = {locale: {} for locale in LOCALES}
    outputs = {}
    for family, render_method in MATERIALS.items():
        name = f'{family}_trapdoor'
        identifier = f'{NS}:{name}'
        item = read_json(f'{bp}/items/bg/{family}/trapdoor.json')['minecraft:item']
        block = read_json(f'{bp}/blocks/vb/{family}/trapdoor.json')['minecraft:block']
        components = item['components']
        if (item['description']['identifier'] != identifier
                or components['minecraft:block_placer'] != {'block': identifier, 'replace_block_item': True}):
            raise ValueError(f'expected the replacement block item for {identifier}')
        if 'minecraft:icon' in components or identifier in atlas or name in atlas:
            raise ValueError(f'unexpected dedicated inventory icon for {identifier}')
        source_binding(block, family, render_method)
        poses(block, element, family)
        outputs[ASSETS / f'items/{name}.json'] = encode({
            'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{name}'},
        })
        outputs[ASSETS / f'models/item/{name}.json'] = encode({
            'parent': f'{NS}:block/{name}_bottom', 'display': display,
        })
        for locale, lines in translations.items():
            labels[locale][f'item.{NS}.{name}'] = source_label(lines, f'item.{identifier}', locale)
            labels[locale][f'block.{NS}.{name}'] = source_label(lines, f'tile.{identifier}.name', locale)
    for locale, names in labels.items():
        outputs[LANG / f'{locale.lower()}.json'] = encode(names)
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('archive', type=Path, help='original Bedrock .mcaddon')
    parser.add_argument('output', type=Path, help='Java resource root without existing inventory targets')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive)
        for relative in sorted(outputs):
            target = args.output / relative
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {relative.as_posix()}')
        for relative, payload in sorted(outputs.items()):
            target = args.output / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as stream:
                stream.write(payload)
    except (BadZipFile, KeyError, TypeError, ValueError, OSError) as error:
        print(f'Trapdoor inventory import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} trapdoor inventory resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
