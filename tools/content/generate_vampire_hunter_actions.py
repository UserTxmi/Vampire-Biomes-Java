"""Convert the Bedrock Vampire Hunter action clips and their controller gates."""

import argparse
import json
from pathlib import Path
import sys
from zipfile import BadZipFile, ZipFile

if __package__:
    from .generate_vampire_hunter_locomotion import JSON_TOKENS, convert_channel
else:
    from generate_vampire_hunter_locomotion import JSON_TOKENS, convert_channel


RESOURCE = 'assets/bg_vampirebiome/animations/entity/vampire_hunter_actions.json'
ACTIONS = ('attack', 'reloading', 'shooting')


def import_actions(archive):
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
    clips = {}
    for action in ACTIONS:
        source = library[aliases[action]]
        if set(source) - {'animation_length', 'loop', 'bones'} or source.get('loop', False) is not False:
            raise ValueError(f'Expected a non-looping Vampire Hunter {action} clip')
        duration = source['animation_length']
        clips[action] = {
            'duration_seconds': duration, 'loop': False,
            'bones': {bone: {channel: convert_channel(track, duration) for channel, track in channels.items()}
                      for bone, channels in source['bones'].items()},
        }
    controller = read('animation_controllers/bg/vampire_hunter.json')['animation_controllers'][aliases['vampire_hunter']]
    states = controller['states']
    entry_states = {
        name: {'blend_transition': state['blend_transition'], 'transitions': state['transitions']}
        for name, state in states.items()
        if name not in ACTIONS and any(set(transition).intersection(ACTIONS)
                                       for transition in state.get('transitions', []))
    }
    return {
        'clips': clips,
        'controller': {'selector': states[controller['initial_state']], 'entry_states': entry_states,
                       'action_states': {action: states[action] for action in ACTIONS}},
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='local Bedrock .mcaddon archive')
    parser.add_argument('output', type=Path, help='Java gameplay resource root')
    args = parser.parse_args()
    try:
        with ZipFile(args.archive) as archive:
            actions = import_actions(archive)
        payload = (json.dumps(actions, indent=2, sort_keys=True, allow_nan=False) + '\n').encode('utf-8')
        path = args.output / RESOURCE
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(payload)
    except (BadZipFile, KeyError, ValueError, OSError) as error:
        print(f'Vampire Hunter actions import failed: {error}', file=sys.stderr)
        return 1
    print(f'Imported Vampire Hunter actions: {RESOURCE}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
