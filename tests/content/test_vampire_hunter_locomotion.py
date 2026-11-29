import json
from pathlib import Path
import re
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
RESOURCE = ROOT / 'src/gameplay/resources/assets/bg_vampirebiome/animations/entity/vampire_hunter_locomotion.json'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
DURATIONS = {'idle': 122.1667, 'idle2': 122.1667, 'walk': 1.25, 'walk2': 1.25}
STATES = ('select_variant', 'variant_default', 'variant_alt', 'walk_alt')


class VampireHunterLocomotion(unittest.TestCase):
    def test_only_locomotion_clips_and_source_gates_are_packaged(self):
        data = json.loads(RESOURCE.read_text(encoding='utf-8'))
        clips = data['clips']
        self.assertEqual({name: clip['duration_seconds'] for name, clip in clips.items()}, DURATIONS)
        self.assertTrue(all(clip['loop'] is True for clip in clips.values()))
        for name in ('idle', 'idle2'):
            self.assertEqual(len(clips[name]['bones']), 13)
            self.assertEqual(clips[name]['bones']['upper_body']['position'],
                             {'vector': [0, '-0.5+math.sin(query.anim_time*40*4)*0.4', 0]})
        for name in ('walk', 'walk2'):
            bones = clips[name]['bones']
            self.assertEqual(len(bones), 20)
            channels = [channel for bone in bones.values() for channel in bone.values() if 'keyframes' in channel]
            self.assertEqual(sum(len(channel['keyframes']) for channel in channels), 187)
            self.assertTrue(all(channel['interpolation'] == 'linear' for channel in channels))
            for channel in channels:
                times = [frame['time_seconds'] for frame in channel['keyframes']]
                self.assertEqual(times, sorted(set(times)))
                self.assertGreaterEqual(times[0], 0)
                self.assertLessEqual(times[-1], DURATIONS[name])

        controller = data['controller']
        self.assertEqual(controller['initial_state'], 'select_variant')
        self.assertEqual(set(controller['states']), set(STATES))
        states = controller['states']
        self.assertEqual(states['select_variant']['transitions'], [
            {'variant_default': 'query.skin_id == 0 || query.skin_id == 2'},
            {'variant_alt': 'query.skin_id == 1'},
        ])
        self.assertEqual(states['variant_default']['animations'], [
            {'idle': 'math.clamp(1.0 - (query.modified_move_speed / 0.2), 0.0, 1.0)'},
            {'walk': 'math.clamp(query.modified_move_speed / 0.2, 0.0, 1.0)'},
        ])
        self.assertEqual(states['variant_alt']['transitions'], [
            {'attack': 'v.attack_time > 0'},
            {'walk_alt': 'query.is_on_ground && query.modified_move_speed >= 0.05 && v.attack_time <= 0'},
        ])
        self.assertEqual(states['walk_alt']['transitions'], [
            {'attack': 'v.attack_time > 0'},
            {'variant_alt': 'query.modified_move_speed < 0.05 && v.attack_time <= 0'},
        ])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_every_channel_and_locomotion_state_matches_the_archive(self):
        data = json.loads(RESOURCE.read_text(encoding='utf-8'))
        with ZipFile(ARCHIVE) as archive:
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}

            def read(path):
                source = archive.read(f'{rp}/{path}').decode('utf-8-sig')
                # The controller uses line comments. Keep quoted strings intact.
                source = re.sub(r'"(?:\\.|[^"\\])*"|//[^\r\n]*',
                                lambda match: '' if match[0].startswith('//') else match[0], source)
                return json.loads(source)

            client = read('entity/bg/vampire_hunter.json')['minecraft:client_entity']['description']
            aliases = client['animations']
            library = read('animations/bg/anims.json')['animations']
            controller = read('animation_controllers/bg/vampire_hunter.json')['animation_controllers'][aliases['vampire_hunter']]

        self.assertEqual(data['controller'], {'initial_state': controller['initial_state'],
                                              'states': {name: controller['states'][name] for name in STATES}})
        expected = {}
        for name in DURATIONS:
            clip = library[aliases[name]]
            bones = {}
            for bone, channels in clip['bones'].items():
                bones[bone] = {}
                for name_of_channel, source in channels.items():
                    if isinstance(source, list):
                        channel = {'vector': source}
                    else:
                        frames = []
                        for time in sorted(source, key=float):
                            self.assertIsInstance(source[time], list, 'non-default interpolation needs a new fixture')
                            frames.append({'time_seconds': float(time), 'vector': source[time]})
                        channel = {'interpolation': 'linear', 'keyframes': frames}
                    bones[bone][name_of_channel] = channel
            expected[name] = {'duration_seconds': clip['animation_length'], 'loop': clip['loop'], 'bones': bones}
        self.assertEqual(data, {'clips': expected, 'controller': data['controller']})


if __name__ == '__main__':
    unittest.main()
