"""Stage the Dead and Profane Long Grass resource family from the Bedrock archive."""
import argparse
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

from generate_profane_short_grass import NS, _import_grass
from generate_short_grass_family import encode


def resources(archive):
    outputs = {}
    for wood in ('dead', 'profane'):
        outputs.update(_import_grass(archive, 'long', wood))
        name = f'{wood}_long_grass'
        # The Long Grass entries (main.js:11955–11969 and 12000–12014) independently use
        # WHEAT_LOOT and SHEAR_CONDITION. Candidate filtering and resolution roll 0.15 twice.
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
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Long grass import failed: {error}', file=sys.stderr)
        return 1
    print(f'Generated {len(outputs)} long grass resources.')
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('output', type=Path, help='staging root; existing targets are not overwritten')
    args = parser.parse_args()
    return stage(args.archive, args.output)


if __name__ == '__main__':
    sys.exit(main())
