"""Stage Dead and Plasmatic chest self-drops, not initial inventory loot."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

NS = 'bg_vampirebiome'
TABLES = Path(f'data/{NS}/loot_table/blocks')
PROFANE = Path(__file__).resolve().parents[2] / 'src/gameplay/resources' / TABLES / 'profane_chest.json'


def recovery_tables(archive):
    bp, = {p.split('/')[0] for p in archive.namelist() if ' BP/' in p}
    script = archive.read(f'{bp}/scripts/vb/index.js').decode('utf-8-sig')
    if 'import "./itemSpawn.js";' not in script.splitlines():
        raise ValueError('itemSpawn.js is not imported by the source entrypoint')
    spawns = archive.read(f'{bp}/scripts/vb/itemSpawn.js').decode('utf-8-sig')
    profane = PROFANE.read_bytes()
    outputs = {}
    for wood in ('dead', 'plasmatic'):
        name = f'{wood}_chest'
        chest = f'{NS}:{name}'
        event = f'{NS}:spawn_{name}'
        entity = json.loads(archive.read(f'{bp}/entities/bg/chest/{wood}.json'))['minecraft:entity']
        events = entity['events']
        hit = events[f'{NS}:hit']['sequence'][-1]
        if (entity['description']['identifier'] != chest
                or entity['components']['minecraft:inventory']['inventory_size'] != 27
                or hit['filters'] != {'test': 'int_property', 'domain': f'{NS}:destroy_int', 'operator': '==', 'value': 4}
                or {'queue_command': {'command': f'scriptevent {event}'}} not in hit['sequence']
                or {'queue_command': {'command': ['kill @s']}} not in events[f'{NS}:despawn']['sequence']
                or f'"{event}": "{chest}",' not in spawns):
            raise ValueError(f'unexpected source destruction event for {chest}')
        outputs[TABLES / f'{name}.json'] = profane.replace(b'profane_chest', name.encode())
    return outputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('output', type=Path, help='staging root; both targets must be absent')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            outputs = recovery_tables(archive)
        for path in outputs:
            target = args.output / path
            if target.exists() or target.is_symlink():
                raise ValueError(f'output already exists: {path.as_posix()}')
        for path, data in outputs.items():
            target = args.output / path
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('xb') as stream:
                stream.write(data)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        print(f'Wood chest recovery failed: {error}', file=sys.stderr)
        return 1
    print(f'Staged {len(outputs)} wood chest recovery tables.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
