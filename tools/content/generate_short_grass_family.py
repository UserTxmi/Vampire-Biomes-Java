"""Stage Dead and Profane Short Grass visuals, labels and Survival break loot."""
import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

from generate_profane_short_grass import ASSETS, LOCALES, NS, import_short_grass


def encode(value):
    return (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n').encode('utf-8')


def resources(archive):
    roots = {p.split('/', 1)[0] for p in archive.namelist()}
    bp, = (p for p in roots if p.endswith(' BP'))
    rp, = (p for p in roots if p.endswith(' RP'))

    def read(path):
        return json.loads(archive.read(path).decode('utf-8-sig'))

    def source(wood, kind, folder):
        return read(f'{bp}/{kind}s/{folder}/{wood}/short_grass.json')[f'minecraft:{kind}']

    dead, profane = (source(wood, 'block', 'vb') for wood in ('dead', 'profane'))
    dead_item, profane_item = (source(wood, 'item', 'bg') for wood in ('dead', 'profane'))
    dead_id, profane_id = (f'{NS}:{wood}_short_grass' for wood in ('dead', 'profane'))
    # Both block definitions are stateless; the only non-ID block difference is map color.
    profane_as_dead = json.loads(json.dumps(profane).replace(profane_id, dead_id))
    profane_as_dead['components']['minecraft:map_color'] = '#716C53'
    if dead != profane_as_dead or dead_item != json.loads(json.dumps(profane_item).replace(profane_id, dead_id)):
        raise ValueError('Dead and Profane Short Grass source bindings differ')
    components = dead['components']
    placement, = components['minecraft:placement_filter']['conditions']
    if (dead['description'].keys() != {'identifier', 'menu_category'}
            or placement['allowed_faces'] != ['up']
            or dead_item['components']['minecraft:block_placer']['use_on'] != placement['block_filter']
            or dead_item['components']['minecraft:max_stack_size'] != 64):
        raise ValueError('Unexpected short grass state or item placement definition')

    outputs = import_short_grass(archive)
    for kind in ('terrain', 'item'):
        atlas = read(f'{rp}/textures/{kind}_texture.json')['texture_data']
        if atlas[dead_id]['textures'] != 'textures/wypnt/vb/blocks/dead_short_grass':
            raise ValueError(f'Unexpected Dead Short Grass {kind} texture')
    for path, data in tuple(outputs.items()):
        if '/lang/' not in path:
            target = path.replace('profane_short_grass', 'dead_short_grass')
            outputs[target] = (archive.read(f'{rp}/textures/wypnt/vb/blocks/dead_short_grass.png')
                               if target.endswith('.png') else data.replace(b'profane_short_grass', b'dead_short_grass'))
    for locale in LOCALES:
        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
        names = dict(line.split('=', 1) for line in lines if '=' in line and not line.startswith('#'))
        outputs[f'assets/vampirebiomes_dead_short_grass/lang/{locale.lower()}.json'] = encode({
            'block.vampirebiomes_logs.dead_short_grass': names[f'tile.{dead_id}.name'],
            'item.bg_vampirebiome.dead_short_grass': names[f'item.{dead_id}'],
        })

    # main.js:11091–11109, 11970–11984, 12015–12029. Candidate filtering and resolution
    # each check 0.15 (8213 and 8177). The player-break hook (8305–8327) gates both pools.
    for wood in ('dead', 'profane'):
        name = f'{wood}_short_grass'
        pools = []
        for drop, condition in (
            ('minecraft:wheat_seeds', {'type': 'minecraft:random_chance', 'chance': 0.0225}),
            (f'{NS}:{name}', {'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}}),
        ):
            pools.append({'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': drop}],
                          'condition': {'type': 'minecraft:all_of', 'terms': [
                              {'type': 'minecraft:entity_properties', 'entity': 'this',
                               'predicate': {'minecraft:type_specific/player': {'gamemode': ['survival']}}},
                              {'type': 'minecraft:inverted', 'term': 'minecraft:tool/can_silk_touch'},
                              condition,
                          ]}})
        outputs[f'data/{NS}/loot_table/blocks/{name}.json'] = encode({
            'type': 'minecraft:block', 'pools': pools, 'random_sequence': f'{NS}:blocks/{name}',
        })
    return outputs


def stage(archive_path, output):
    try:
        with ZipFile(archive_path) as archive:
            outputs = resources(archive)
        for name in sorted(outputs):
            path = output / name
            if path.exists() or path.is_symlink():
                raise ValueError(f'output already exists: {name}')
        for name, data in sorted(outputs.items()):
            path = output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open('xb') as stream:
                stream.write(data)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Short grass import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} short grass resources.')
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('output', type=Path, help='staging root; all target files must be absent')
    args = parser.parse_args()
    return stage(args.archive, args.output)


if __name__ == '__main__':
    sys.exit(main())
