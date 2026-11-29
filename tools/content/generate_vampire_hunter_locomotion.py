"""Convert the four Bedrock Vampire Hunter locomotion clips and their controller states."""

import argparse
import json
from pathlib import Path
import re
import sys
from zipfile import BadZipFile, ZipFile


RESOURCE = 'assets/bg_vampirebiome/animations/entity/vampire_hunter_locomotion.json'
CLIPS = ('idle', 'idle2', 'walk', 'walk2')
STATES = ('select_variant', 'variant_default', 'variant_alt', 'walk_alt')
JSON_TOKENS = re.compile(r'"(?:\\.|[^"\\])*"|//[^\r\n]*')


def import_locomotion(archive):
    roots = {member.split('/', 1)[0] for member in archive.namelist()}
    rp, = sorted(root for root in roots if root.endswith(' RP'))

    def read(path):
        source = archive.read(f'{rp}/{path}').decode('utf-8-sig')
        return json.loads(JSON_TOKENS.sub(lambda token: '' if token[0].startswith('//') else token[0], source))

    client = read('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']
    if client['identifier'] != 'bg_vampirebiome:vampire_hunter':
        raise ValueError('Unexpected Vampire Hunter client definition')
    aliases = client['animations']
    library = read('animations/bg/anims.json')['animations']
    controller = read('animation_controllers/bg/vampire_hunter.json')['animation_controllers'][aliases['vampire_hunter']]
    if controller['initial_state'] != 'select_variant':
        raise ValueError('Unexpected Vampire Hunter locomotion entry state')
    clips = {}
    for name in CLIPS:
        clip = library[aliases[name]]
        if set(clip) != {'animation_length', 'loop', 'bones'}:
            raise ValueError(f'Unsupported clip properties: {name}')
        duration = clip['animation_length']
        clips[name] = {
            'duration_seconds': duration, 'loop': clip['loop'],
            'bones': {bone: {channel: convert_channel(track, duration) for channel, track in channels.items()}
                      for bone, channels in clip['bones'].items()},
        }
    return {
        'clips': clips,
        'controller': {'initial_state': controller['initial_state'],
                       'states': {name: controller['states'][name] for name in STATES}},
    }


def convert_channel(track, duration):
    def vector(value):
        if not isinstance(value, list) or len(value) != 3 or any(type(v) not in (int, float, str) for v in value):
            raise ValueError('Unsupported Vampire Hunter animation vector or interpolation')
        return value

    if isinstance(track, list):
        return {'vector': vector(track)}
    if not isinstance(track, dict) or not track:
        raise ValueError('Expected a nonempty Vampire Hunter animation channel')
    frames = []
    for timestamp, value in sorted(track.items(), key=lambda entry: float(entry[0])):
        time = float(timestamp)
        if not 0 <= time <= duration or (frames and time <= frames[-1]['time_seconds']):
            raise ValueError(f'Invalid Vampire Hunter keyframe timestamp: {timestamp}')
        frames.append({'time_seconds': time, 'vector': vector(value)})
    return {'interpolation': 'linear', 'keyframes': frames}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            locomotion = import_locomotion(archive)
        payload = (json.dumps(locomotion, indent=2, sort_keys=True, allow_nan=False) + '\n').encode('utf-8')
        path = args.output / RESOURCE
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Vampire Hunter locomotion import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported Vampire Hunter locomotion: {RESOURCE}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
