"""Import the Eye and Soul replacement block items' inventory art and labels.

Run from the repository root:
  python -B tools/content/generate_animated_plant_inventory.py ARCHIVE src/gameplay/resources

The Eye item uses the existing animated block texture. Its PNG and animation
metadata must match the original; this command does not write either file.
"""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

from generate_door_inventory import encode, source_label
from generate_tall_plant_visuals import STATIC_PNG_HEADER, animation_metadata

NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
LANG = Path('assets/vampirebiomes_animated_plant_inventory/lang')
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')
PLANTS = {
    'eye_tall_plant': ('eye_plant_top', 'blocks/eye_plant_top', 'block/batch_tall_plant_eye_tall_plant_upper'),
    'soul_plant': ('soul_plant', 'items/soul_plant', 'item/soul_plant'),
}


def validate_shared_eye(output, png_path, png, metadata):
    meta_path = png_path.with_suffix('.png.mcmeta')
    for relative, expected in ((png_path, png), (meta_path, metadata)):
        try:
            data = (output / relative).read_bytes()
            actual = json.loads(data) if relative == meta_path else data
        except (OSError, ValueError):
            actual = None
        if actual != expected:
            raise ValueError(f'shared Eye texture disagrees with source: {relative.as_posix()}')


def import_assets(archive, output):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))
    atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
    flipbooks = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
    translations = {locale: archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    for locale in LOCALES}
    labels = {locale: {} for locale in LOCALES}
    outputs = {}
    for name, (icon_name, sprite_path, texture) in PLANTS.items():
        identifier = f'{NS}:{name}'
        item = json.loads(archive.read(f'{bp}/items/bg/nature/{name}.json'))['minecraft:item']
        components = item['components']
        placer = components['minecraft:block_placer']
        if (item['description']['identifier'] != identifier or placer['block'] != identifier
                or placer['replace_block_item'] is not True):
            raise ValueError(f'expected replacement block item for {identifier}')
        icon = components['minecraft:icon']['textures']['default']
        sprite = atlas[icon]['textures']
        if icon != f'{NS}:{icon_name}' or sprite != f'textures/wypnt/vb/{sprite_path}':
            raise ValueError(f'unexpected item atlas binding for {identifier}')
        png = archive.read(f'{rp}/{sprite}.png')
        png_path = ASSETS / f'textures/{texture}.png'
        entries = [entry for entry in flipbooks if entry.get('atlas_tile') == icon
                   or entry.get('flipbook_texture') == sprite]
        if texture.startswith('block/'):
            validate_shared_eye(output, png_path, png, animation_metadata(icon, sprite, png, entries))
        else:
            if entries or not png.startswith(STATIC_PNG_HEADER):
                raise ValueError(f'expected a static 16-by-16 sprite for {identifier}')
            outputs[png_path] = png

        model = f'{NS}:item/{name}'
        outputs[ASSETS / f'items/{name}.json'] = encode({'model': {'type': 'minecraft:model', 'model': model}})
        outputs[ASSETS / f'models/item/{name}.json'] = encode({
            'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:{texture}'},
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
    parser.add_argument('output', type=Path, help='Java gameplay resources, including the shared Eye block texture')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, args.output)
        for relative, payload in sorted(outputs.items()):
            path = args.output / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, TypeError, ValueError, OSError) as error:
        print(f'Animated plant inventory import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} animated plant inventory resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
