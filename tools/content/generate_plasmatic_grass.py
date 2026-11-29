"""Import Plasmatic Grass visuals and names from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
NAME = 'plasmatic_grass'
ID = f'{NS}:{NAME}'
ASSETS = f'assets/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_plasmatic_grass(archive, output):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    rp, = sorted(root for root in roots if root.endswith(' RP'))
    outputs = {}

    def read_json(path):
        return json.loads(archive.read(f'{rp}/{path}').decode('utf-8-sig'))

    def emit(path, data):
        outputs[path] = (json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')

    faces = read_json('blocks.json')[ID]['textures']
    if faces != {'up': f'{ID}_top', 'side': f'{ID}_side', 'down': f'{NS}:profane_dirt_bones'}:
        raise ValueError(f'Unexpected cube faces for {ID}')
    atlas = read_json('textures/terrain_texture.json')['texture_data']
    textures = {}
    for source_face, java_face in (('up', 'top'), ('side', 'side'), ('down', 'bottom')):
        texture_id = faces[source_face]
        sprite = atlas[texture_id]['textures']
        if not isinstance(sprite, str):
            raise ValueError(f'Expected one terrain texture for {texture_id}')
        name = texture_id.split(':', 1)[1]
        path = f'{ASSETS}/textures/block/{name}.png'
        payload = archive.read(f'{rp}/{sprite}.png')
        if source_face == 'down':
            if (output / path).read_bytes() != payload:
                raise ValueError(f'Existing underside texture does not match the archive: {path}')
        else:
            outputs[path] = payload
        textures[java_face] = f'{NS}:block/{name}'

    model = f'{NS}:block/{NAME}'
    emit(f'{ASSETS}/models/block/{NAME}.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': textures})
    emit(f'{ASSETS}/blockstates/{NAME}.json', {'variants': {'': {'model': model}}})
    emit(f'{ASSETS}/items/{NAME}.json', {'model': {'type': 'minecraft:model', 'model': model}})
    prefix = f'tile.{ID}.name='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        emit(f'assets/vampirebiomes_plasmatic_grass/lang/{locale.lower()}.json', {f'block.vampirebiomes_ground.{NAME}': label})
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_plasmatic_grass(archive, args.output)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Plasmatic Grass import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} visual and language resources for Plasmatic Grass.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
