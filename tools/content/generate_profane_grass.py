"""Import the Profane Grass soil visuals and names from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
NAME = 'profane_grass'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_profane_grass(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def emit(path, data):
        outputs[path] = (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    definition = read_json(f'{bp}/blocks/vb/profane/grass.json')['minecraft:block']
    faces = read_json(f'{rp}/blocks.json')[ID]['textures']
    if (definition['description']['identifier'] != ID
            or faces != {'up': f'{ID}_top', 'side': f'{ID}_side', 'down': f'{NS}:profane_dirt'}):
        raise ValueError(f'Unexpected definition or cube faces for {ID}')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    for face in ('up', 'side'):
        texture_id = faces[face]
        sprite = atlas[texture_id]['textures']
        outputs[f'{ASSETS}/textures/block/{texture_id.split(":", 1)[1]}.png'] = archive.read(f'{rp}/{sprite}.png')

    model = f'{NS}:block/{NAME}'
    emit(f'{ASSETS}/models/block/{NAME}.json', {
        'parent': 'minecraft:block/cube_bottom_top',
        'textures': {'top': f'{model}_top', 'side': f'{model}_side', 'bottom': f'{NS}:block/profane_dirt'},
    })
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {'': {'model': model}}})
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': model}})
    for locale in LOCALES:
        names = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                     .decode('utf-8-sig').splitlines() if line and not line.startswith('#') and '=' in line)
        emit(f'assets/vampirebiomes_grass/lang/{locale.lower()}.json', {
            f'block.vampirebiomes_ground.{NAME}': names[f'tile.{ID}.name'],
        })
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_profane_grass(archive)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Profane Grass import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for Profane Grass.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
