#!/usr/bin/env python3
"""Inventory occupied custom blocks in source Bedrock templates, without converting them."""

import argparse
from collections import Counter
import json
import math
from pathlib import Path, PurePosixPath
import sys
import zipfile
import zlib

# This read-only command must not leave import caches beside the tools.
sys.dont_write_bytecode = True
from convert_structures import BP_STRUCTURES, BedrockNBT, int_list


def custom_blocks(data):
    root = BedrockNBT(data).root()
    try:
        size = root['size']
        source = root['structure']
        layers = source['block_indices']
        palette = source['palette']['default']['block_palette']
    except (KeyError, TypeError) as exc:
        raise ValueError('missing or invalid structure, block indices, or default palette') from exc
    if not int_list(size, 3) or not all(n > 0 for n in size):
        raise ValueError('invalid structure size')
    if (not isinstance(layers, list) or len(layers) != 2
            or not all(int_list(layer, math.prod(size)) for layer in layers)):
        raise ValueError('invalid block index layers')
    if not isinstance(palette, list):
        raise ValueError('invalid block palette')

    blocks = set()
    for index in (set(layers[0]) | set(layers[1])) - {-1}:
        if not 0 <= index < len(palette):
            raise ValueError('block palette index out of range')
        entry = palette[index]
        name = entry.get('name') if isinstance(entry, dict) else None
        if not isinstance(name, str) or not name:
            raise ValueError('invalid name in occupied block palette entry')
        namespace, sep, _ = name.partition(':')
        if sep and namespace and namespace != 'minecraft':
            blocks.add(name)
    return blocks


def inventory(archive):
    families = {}
    prefix = BP_STRUCTURES + '/'
    for entry in archive.infolist():
        pack, _, path = entry.filename.partition('/')
        if not (pack.endswith(' BP') and path.startswith(prefix) and path.endswith('.mcstructure')):
            continue
        directories = PurePosixPath(path[len(prefix):]).parts[:-1]
        family = '/'.join(directories[:2]) or '.'
        report = families.setdefault(family, {
            'decoded': 0, 'custom_blocks': Counter(), 'undecodable_reasons': Counter(),
        })
        try:
            blocks = custom_blocks(archive.read(entry))
        except (ValueError, zipfile.BadZipFile, RuntimeError, zlib.error) as exc:
            report['undecodable_reasons'][str(exc)] += 1
        else:
            report['decoded'] += 1
            report['custom_blocks'].update(blocks)

    decoded = undecodable = 0
    reasons = Counter()
    for report in families.values():
        report['undecodable'] = sum(report['undecodable_reasons'].values())
        report['total'] = report['decoded'] + report['undecodable']
        decoded += report['decoded']
        undecodable += report['undecodable']
        reasons.update(report['undecodable_reasons'])
    return {'families': families, 'decoded': decoded, 'undecodable': undecodable,
            'total': decoded + undecodable, 'undecodable_reasons': reasons}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local original .mcaddon archive')
    args = parser.parse_args()
    try:
        with zipfile.ZipFile(args.archive) as archive:
            report = inventory(archive)
    except (OSError, zipfile.BadZipFile) as exc:
        print(f'audit failed: {exc}', file=sys.stderr)
        return 1
    print(json.dumps(report, indent=2, sort_keys=True))
    return 0


if __name__ == '__main__':
    sys.exit(main())
