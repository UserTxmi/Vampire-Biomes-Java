"""Stage archive-backed cube, BlockItem and language resources for one bone soil."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
BASE = Path('assets') / NS


def resources(archive, family):
    bp, = {p.split('/')[0] for p in archive.namelist() if ' BP/' in p}
    rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}

    def read(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    name = f'{family}_dirt_bones'
    identifier = f'{NS}:{name}'
    block = read(f'{bp}/blocks/vb/{family}/dirt_bones.json')['minecraft:block']
    visual = read(f'{rp}/blocks.json')[identifier]
    icon_atlas = read(f'{rp}/textures/item_texture.json')['texture_data']
    if (block['description']['identifier'] != identifier or 'states' in block['description']
            or 'traits' in block['description'] or block.get('permutations')
            or any(f'minecraft:{key}' in block['components'] for key in ('geometry', 'collision_box', 'selection_box'))
            or visual != {'sound': 'gravel', 'textures': identifier} or identifier in icon_atlas):
        raise ValueError(f'unexpected source cube or item binding for {identifier}')
    terrain = read(f'{rp}/textures/terrain_texture.json')['texture_data'][identifier]['textures']
    sprite = archive.read(f'{rp}/{terrain}.png')
    if not sprite.startswith(b'\x89PNG\r\n\x1a\n'):
        raise ValueError(f'expected source PNG for {identifier}')
    model = f'{NS}:block/{name}'
    data = {
        BASE / f'blockstates/{name}.json': {'variants': {'': {'model': model}}},
        BASE / f'models/block/{name}.json': {'parent': 'minecraft:block/cube_all', 'textures': {'all': model}},
        BASE / f'items/{name}.json': {'model': {'type': 'minecraft:model', 'model': model}},
    }
    for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
        prefix = f'tile.{identifier}.name='
        label, = [line[len(prefix):] for line in archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                  if line.startswith(prefix)]
        data[Path(f'assets/vampirebiomes_bone_soils/lang/{locale.lower()}.json')] = {f'block.vampirebiomes_ground.{name}': label}
    return {p: (json.dumps(v, ensure_ascii=False, indent=2) + '\n').encode('utf-8') for p, v in data.items()} | {
        BASE / f'textures/block/{name}.png': sprite,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('output', type=Path, help='isolated resource staging root')
    parser.add_argument('family', choices=('dead', 'profane'))
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            files = resources(archive, args.family)
        for path in sorted(files):
            target = args.output / path
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {path.as_posix()}')
        for path, data in sorted(files.items()):
            target = args.output / path
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as stream:
                stream.write(data)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Bone soil import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(files)} bone soil resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
