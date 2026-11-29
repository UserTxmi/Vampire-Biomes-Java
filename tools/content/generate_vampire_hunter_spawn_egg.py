"""Import the Vampire Hunter spawn egg sprite and names from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

from generate_vampire_hunter import ID, LOCALES

NAME = 'vampire_hunter_spawn_egg'
ASSETS = 'assets/bg_vampirebiome'
MODEL = f'bg_vampirebiome:item/{NAME}'


def import_spawn_egg(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    rp, = sorted(root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(f'{rp}/{path}').decode('utf-8-sig'))

    def encode(payload):
        return (json.dumps(payload, ensure_ascii=False, indent=2) + '\n').encode('utf-8')

    client = read_json('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']
    if client['identifier'] != ID:
        raise ValueError('Unexpected Vampire Hunter client entity identifier')
    atlas = read_json('textures/item_texture.json')['texture_data']
    sprite = atlas[client['spawn_egg']['texture']]['textures']
    if not isinstance(sprite, str):
        raise ValueError('Expected one Vampire Hunter spawn egg atlas texture')
    outputs = {
        f'{ASSETS}/items/{NAME}.json': encode({'model': {'type': 'minecraft:model', 'model': MODEL}}),
        f'{ASSETS}/models/item/{NAME}.json': encode({
            'parent': 'minecraft:item/generated', 'textures': {'layer0': MODEL},
        }),
        f'{ASSETS}/textures/item/{NAME}.png': archive.read(f'{rp}/{sprite}.png'),
    }
    prefix = f'item.spawn_egg.entity.{ID}.name='
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        outputs[f'assets/vampirebiomes_hunter_spawn_egg/lang/{locale.lower()}.json'] = encode({
            f'item.bg_vampirebiome.{NAME}': label,
        })
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_spawn_egg(archive)
        for name, payload in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Vampire Hunter spawn egg import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} resources for the Vampire Hunter spawn egg.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
