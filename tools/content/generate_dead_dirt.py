"""Generate Dead Dirt models, loot, and names using the existing source sprite."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


ID = 'bg_vampirebiome:dead_dirt'
MODEL = 'bg_vampirebiome:block/dead_dirt'
ASSETS = 'assets/bg_vampirebiome'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_dead_dirt(archive, output):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    bp, = sorted(root for root in roots if root.endswith(' BP'))
    rp, = sorted(root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    definition = read_json(f'{bp}/blocks/vb/dead/dirt.json')['minecraft:block']
    block = read_json(f'{rp}/blocks.json')[ID]
    if (definition['description']['identifier'] != ID or 'minecraft:loot' in definition['components']
            or block['textures'] != ID):
        raise ValueError(f'Unexpected block, loot, or texture definition for {ID}')
    atlas = read_json(f'{rp}/textures/terrain_texture.json')['texture_data']
    sprite = archive.read(f"{rp}/{atlas[ID]['textures']}.png")
    if (output / ASSETS / 'textures/block/dead_dirt.png').read_bytes() != sprite:
        raise ValueError('Existing Dead Dirt sprite does not match the archive')

    outputs = {
        f'{ASSETS}/blockstates/dead_dirt.json': {'variants': {'': {'model': MODEL}}},
        f'{ASSETS}/items/dead_dirt.json': {'model': {'type': 'minecraft:model', 'model': MODEL}},
        f'{ASSETS}/models/block/dead_dirt.json': {'parent': 'minecraft:block/cube_all', 'textures': {'all': MODEL}},
        'data/bg_vampirebiome/loot_table/blocks/dead_dirt.json': {
            'type': 'minecraft:block', 'random_sequence': 'bg_vampirebiome:blocks/dead_dirt',
            'pools': [{'rolls': 1, 'condition': {'type': 'minecraft:survives_explosion'},
                       'entries': [{'type': 'minecraft:item', 'name': ID}]}],
        },
    }
    prefix = f'tile.{ID}.name='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        path = f'assets/vampirebiomes_ground/lang/{locale.lower()}.json'
        names = json.loads((output / path).read_text(encoding='utf-8'))
        names['block.vampirebiomes_ground.dead_dirt'] = label
        outputs[path] = names
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='existing Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_dead_dirt(archive, args.output)
        for name, data in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes((json.dumps(data, ensure_ascii=False, indent=2) + '\n').encode('utf-8'))
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Dead Dirt import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} Dead Dirt resources.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
