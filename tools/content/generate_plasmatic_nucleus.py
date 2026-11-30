"""Import Plasmatic Nucleus assets from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
NAME = 'plasmatic_nucleus'
ID = f'{NS}:{NAME}'
END = f'{NS}:plasmatic_log_top'
ASSETS = f'assets/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_assets(archive, existing_end):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = (root for root in roots if root.endswith(' BP'))
    rp, = (root for root in roots if root.endswith(' RP'))
    block = json.loads(archive.read(f'{bp}/blocks/vb/plasmatic/nucleus.json'))['minecraft:block']
    faces = block['components']['minecraft:material_instances']
    if {face: info['texture'] for face, info in faces.items()} != {'*': ID, 'up': END, 'down': END}:
        raise ValueError(f'Unexpected face textures for {ID}')
    rotations = {perm['condition']: perm['components']['minecraft:transformation']['rotation']
                 for perm in block['permutations']}
    if len(block['permutations']) != 4 or rotations != {
            f"query.block_state('minecraft:block_face') == '{face}'": rotation
            for face, rotation in (('north', [90, 0, 0]), ('south', [90, 0, 0]),
                                   ('east', [0, 90, -90]), ('west', [0, 90, -90]))}:
        raise ValueError(f'Unexpected face rotations for {ID}')
    atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']

    def sprite(key):
        path = atlas[key]['textures']
        if not isinstance(path, str):
            raise ValueError(f'Expected one terrain texture for {key}')
        return archive.read(f'{rp}/{path}.png')

    if existing_end.read_bytes() != sprite(END):
        raise ValueError(f'Existing texture does not match source: {existing_end}')
    outputs = {f'{ASSETS}/textures/block/{NAME}.png': sprite(ID)}

    def emit(path, value):
        outputs[path] = (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    model = f'{NS}:block/{NAME}'
    for suffix in ('', '_horizontal'):
        emit(f'{ASSETS}/models/block/{NAME}{suffix}.json', {
            'parent': 'minecraft:block/cube_column' + suffix,
            'textures': {'end': f'{NS}:block/plasmatic_log_top', 'side': model},
        })
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {
        'axis=x': {'model': model + '_horizontal', 'x': 90, 'y': 90},
        'axis=y': {'model': model},
        'axis=z': {'model': model + '_horizontal', 'x': 90},
    }})
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': model}})
    prefix = f'tile.{ID}.name='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        emit(f'assets/vampirebiomes_{NAME}/lang/{locale.lower()}.json', {f'block.{NS}.{NAME}': label})
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    existing_end = (Path(__file__).resolve().parents[2] / 'src/main/resources' / ASSETS
                    / 'textures/block/plasmatic_log_top.png')
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_assets(archive, existing_end)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Plasmatic Nucleus import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for Plasmatic Nucleus.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
