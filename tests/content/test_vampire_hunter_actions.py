import json
from pathlib import Path
import re
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
RESOURCE = ROOT / 'src/gameplay/resources/assets/bg_vampirebiome/animations/entity/vampire_hunter_actions.json'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
# Duration, bones, channels, keyed channels, and keyframes from the original clips.
CLIPS = {'attack': (0.75, 13, 15, 11, 111), 'reloading': (2.5, 15, 25, 13, 290),
         'shooting': (0.9167, 15, 25, 25, 243)}
ENTRY_STATES = ('variant_default', 'jump_default', 'variant_alt', 'walk_alt')


class VampireHunterActions(unittest.TestCase):
    def test_packaged_clips_keep_source_timing_and_channels(self):
        data = json.loads(RESOURCE.read_text(encoding='utf-8'))
        clips = data['clips']
        self.assertEqual(set(clips), set(CLIPS))
        for name, (duration, bone_count, channel_count, track_count, key_count) in CLIPS.items():
            with self.subTest(clip=name):
                clip = clips[name]
                self.assertEqual(clip['duration_seconds'], duration)
                self.assertIs(clip['loop'], False)
                bones = clip['bones']
                self.assertEqual(len(bones), bone_count)
                self.assertEqual({name for bone in bones.values() for name in bone}, {'position', 'rotation'})
                channels = [channel for bone in bones.values() for channel in bone.values()]
                tracks = [channel for channel in channels if 'keyframes' in channel]
                self.assertEqual((len(channels), len(tracks)), (channel_count, track_count))
                self.assertEqual(sum(len(track['keyframes']) for track in tracks), key_count)
                for track in tracks:
                    self.assertEqual(track['interpolation'], 'linear')
                    times = [frame['time_seconds'] for frame in track['keyframes']]
                    self.assertEqual(times, sorted(set(times)))
                    self.assertGreaterEqual(times[0], 0)
                    self.assertLessEqual(times[-1], duration)
        self.assertEqual(data['controller']['selector'], {'transitions': [
            {'variant_default': 'query.skin_id == 0 || query.skin_id == 2'},
            {'variant_alt': 'query.skin_id == 1'},
        ]})
        self.assertEqual(set(data['controller']['entry_states']), set(ENTRY_STATES))
        layers = [
            {'idle': 'math.clamp(1.0 - (query.modified_move_speed / 0.2), 0.0, 1.0)'},
            {'walk': 'math.clamp(query.modified_move_speed / 0.2, 0.0, 1.0)'},
        ]
        self.assertEqual(data['controller']['action_states'], {
            'attack': {'animations': [{'attack': '1.0'}], 'blend_transition': 0.25, 'transitions': [
                {'walk_alt': 'v.attack_time <= 0 && query.modified_move_speed >= 0.05'},
                {'variant_alt': 'v.attack_time <= 0 && query.modified_move_speed < 0.05'},
            ]},
            'reloading': {'animations': [{'reloading': '1.0'}, *layers], 'blend_transition': 0.0, 'transitions': [
                {'shooting': 'query.is_using_item && query.is_charged'},
                {'variant_default': '!query.is_charged && !query.is_using_item'},
            ]},
            'shooting': {'animations': [{'shooting': '1.0'}, *layers], 'blend_transition': 0.05, 'transitions': [
                {'jump_default': 'query.any_animation_finished && !query.is_on_ground'},
                {'variant_default': 'query.any_animation_finished && query.is_on_ground'},
            ]},
        })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_every_track_and_controller_gate_matches_the_archive(self):
        actual = json.loads(RESOURCE.read_text(encoding='utf-8'))
        with ZipFile(ARCHIVE) as archive:
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}

            def read(path):
                source = archive.read(f'{rp}/{path}').decode('utf-8-sig')
                return json.loads(re.sub(r'"(?:\\.|[^"\\])*"|//[^\r\n]*',
                                         lambda token: '' if token[0].startswith('//') else token[0], source))

            aliases = read('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']['animations']
            library = read('animations/bg/anims.json')['animations']
            controller = read('animation_controllers/bg/vampire_hunter.json')['animation_controllers'][aliases['vampire_hunter']]

        clips = {}
        for action in CLIPS:
            clip = library[aliases[action]]
            bones = {}
            for bone, channels in clip['bones'].items():
                bones[bone] = {}
                for channel, track in channels.items():
                    if isinstance(track, list):
                        bones[bone][channel] = {'vector': track}
                        continue
                    keys = []
                    for time in sorted(track, key=float):
                        self.assertIsInstance(track[time], list, 'non-default interpolation requires a new fixture')
                        keys.append({'time_seconds': float(time), 'vector': track[time]})
                    bones[bone][channel] = {'interpolation': 'linear', 'keyframes': keys}
            clips[action] = {'duration_seconds': clip['animation_length'], 'loop': clip.get('loop', False), 'bones': bones}
        states = controller['states']
        entry_states = {name: {key: state[key] for key in ('blend_transition', 'transitions')}
                        for name, state in states.items() if name not in CLIPS
                        and any(set(transition) & CLIPS.keys() for transition in state.get('transitions', []))}
        self.assertEqual(actual, {'clips': clips, 'controller': {
            'selector': states[controller['initial_state']], 'entry_states': entry_states,
            'action_states': {name: states[name] for name in CLIPS},
        }})


if __name__ == '__main__':
    unittest.main()
