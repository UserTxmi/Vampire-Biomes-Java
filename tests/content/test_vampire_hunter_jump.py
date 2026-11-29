import json
from pathlib import Path
import re
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
RESOURCE = ROOT / 'src/gameplay/resources/assets/bg_vampirebiome/animations/entity/vampire_hunter_jump.json'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
JUMP_STATE = 'jump_default'


class VampireHunterJump(unittest.TestCase):
    def test_packaged_clip_and_ordered_controller_gates(self):
        data = json.loads(RESOURCE.read_text(encoding='utf-8'))
        clip = data['clip']
        self.assertEqual(clip['duration_seconds'], 0.625)
        self.assertIs(clip['loop'], False)
        self.assertEqual(len(clip['bones']), 16)
        channels = [channel for bone in clip['bones'].values() for channel in bone.values()]
        tracks = [channel for channel in channels if 'keyframes' in channel]
        self.assertEqual((len(channels), len(tracks)), (24, 22))
        self.assertEqual(sum(len(track['keyframes']) for track in tracks), 294)
        for track in tracks:
            self.assertEqual(track['interpolation'], 'linear')
            times = [frame['time_seconds'] for frame in track['keyframes']]
            self.assertEqual(times, sorted(set(times)))
            self.assertGreaterEqual(times[0], 0)
            self.assertLessEqual(times[-1], clip['duration_seconds'])
        self.assertEqual(clip['bones']['head']['position'], {'vector': [0, 0, 0]})
        self.assertEqual(clip['bones']['hat']['rotation'], {'vector': [0, 0, 0]})
        self.assertIn({'time_seconds': 0.25, 'vector': [0, 4, 0]}, clip['bones']['root']['position']['keyframes'])
        controller = data['controller']
        self.assertEqual(controller['selector']['transitions'], [
            {'variant_default': 'query.skin_id == 0 || query.skin_id == 2'},
            {'variant_alt': 'query.skin_id == 1'},
        ])
        self.assertEqual(controller['entry_states'], {
            'variant_default': {
                'blend_transition': 0.25,
                'transitions': [{'jump_default': '!query.is_on_ground'}, {'reloading': 'query.is_charged'},
                                {'shooting': 'query.is_using_item'}],
            },
            'shooting': {
                'blend_transition': 0.05,
                'transitions': [{'jump_default': 'query.any_animation_finished && !query.is_on_ground'},
                                {'variant_default': 'query.any_animation_finished && query.is_on_ground'}],
            },
        })
        self.assertEqual(controller['jump_state'], {
            'animations': [{'jump': '1.0'}], 'blend_transition': 0.1,
            'transitions': [{'variant_default': 'query.is_on_ground'}, {'reloading': 'query.is_charged'},
                            {'shooting': 'query.is_using_item'}],
        })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_every_channel_and_gate_matches_the_archive(self):
        actual = json.loads(RESOURCE.read_text(encoding='utf-8'))
        with ZipFile(ARCHIVE) as archive:
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}

            def read(path):
                source = archive.read(f'{rp}/{path}').decode('utf-8-sig')
                # The original controller has // comments. Do not strip slashes inside quoted expressions.
                source = re.sub(r'"(?:\\.|[^"\\])*"|//[^\r\n]*',
                                lambda token: '' if token[0].startswith('//') else token[0], source)
                return json.loads(source)

            aliases = read('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']['animations']
            clip = read('animations/bg/anims.json')['animations'][aliases['jump']]
            controller = read('animation_controllers/bg/vampire_hunter.json')['animation_controllers'][aliases['vampire_hunter']]

        bones = {}
        for name, channels in clip['bones'].items():
            bones[name] = {}
            for channel, source in channels.items():
                if isinstance(source, list):
                    bones[name][channel] = {'vector': source}
                else:
                    frames = []
                    for timestamp in sorted(source, key=float):
                        self.assertIsInstance(source[timestamp], list, 'non-default interpolation is not supported here')
                        frames.append({'time_seconds': float(timestamp), 'vector': source[timestamp]})
                    bones[name][channel] = {'interpolation': 'linear', 'keyframes': frames}
        states = controller['states']
        entry_states = {name: {key: state[key] for key in ('blend_transition', 'transitions')}
                        for name, state in states.items()
                        if any(JUMP_STATE in transition for transition in state.get('transitions', []))}
        self.assertEqual(actual, {
            'clip': {'duration_seconds': clip['animation_length'], 'loop': clip.get('loop', False), 'bones': bones},
            'controller': {'selector': states[controller['initial_state']], 'entry_states': entry_states,
                           'jump_state': states[JUMP_STATE]},
        })


if __name__ == '__main__':
    unittest.main()
