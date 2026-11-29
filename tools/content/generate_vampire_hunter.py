"""Import the three base Vampire Hunter skins and names from the local Bedrock archive."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile


ID = 'bg_vampirebiome:vampire_hunter'
SKINS = (('default', 'vampire_hunter'), ('green', 'vampire_hunter_green'), ('brown', 'vampire_hunter_brown'))
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def import_hunter(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    rp, = sorted(root for root in roots if root.endswith(' RP'))

    def read_json(path):
        return json.loads(archive.read(f'{rp}/{path}').decode('utf-8-sig'))

    client = read_json('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']
    controller_id, = client['render_controllers']
    controller = read_json('render_controllers/vb/vampire_hunter.json')['render_controllers'][controller_id]
    if (client['identifier'] != ID or controller['textures'] != ['Array.texture[query.skin_id]']
            or controller['arrays']['textures']['Array.texture'] != [f'Texture.{slot}' for slot, _ in SKINS]):
        raise ValueError('Unexpected Vampire Hunter skin_id mapping')

    outputs = {f'assets/bg_vampirebiome/textures/entity/{name}.png': archive.read(f"{rp}/{client['textures'][slot]}.png")
               for slot, name in SKINS}
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        prefix = f'entity.{ID}.name='
        label, = (line[len(prefix):] for line in lines if line.startswith(prefix))
        payload = {'entity.bg_vampirebiome.vampire_hunter': label}
        outputs[f'assets/vampirebiomes_hunter/lang/{locale.lower()}.json'] = (
            json.dumps(payload, ensure_ascii=False, indent=2) + '\n').encode('utf-8')
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = import_hunter(archive)
        for name, payload in sorted(outputs.items()):
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Vampire Hunter import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported {len(outputs)} skin and language resources for Vampire Hunter.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
