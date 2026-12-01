import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
TOOLKIT = ROOT / '.local/toolkit-v074'
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
SCRIPT = ROOT / 'tools/content/audit_native_entity_goals.py'
LOOK = 'minecraft:behavior.look_at_player'
IDLE = 'minecraft:behavior.random_look_around'
HURT = 'minecraft:behavior.hurt_by_target'
WALK = 'minecraft:navigation.walk'


@unittest.skipUnless(ARCHIVE.is_file() and all(
    (TOOLKIT / version / 'plan-detail.json').is_file()
    and (TOOLKIT / 'specialized' / version / 'export-behaviors').is_dir()
    for version in ('v073', 'v074')
), 'original archive and isolated Toolkit 0.7.3/0.7.4 artifacts required')
class NativeEntityGoals(unittest.TestCase):
    def invoke(self, toolkit=TOOLKIT):
        return subprocess.run(
            [sys.executable, '-B', str(SCRIPT), str(ARCHIVE), str(toolkit)],
            cwd=ROOT, capture_output=True, text=True, check=False,
        )

    def test_export_delta_preserves_authored_look_rules_and_reports_ground_gates(self):
        result = self.invoke()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stderr, '')
        report = json.loads(result.stdout)
        deer, mouse = (report[f'bg_vampirebiome:{name}'] for name in ('deer', 'mouse'))
        for entity, missing, tier in (
            (deer, [WALK], 'ground-host-first'),
            (mouse, ['minecraft:jump.static', 'minecraft:movement.basic', WALK], 'locomotion-first'),
        ):
            self.assertEqual(set(entity['newly_recognized']), {LOOK, IDLE})
            self.assertEqual(entity['runtime'], 'not_generated')
            self.assertEqual(entity['tier'], tier)
            self.assertEqual(entity['plan'], {
                'behavior': ['partial', 'implement'],
                'entity': ['blocked', 'resolve_blocker'],
                'requires_behavior': True,
                'client_entity_resolution': 'missing',
            })
            self.assertTrue(entity['client_binding_matches_archive'])
            for key, priority, kind in ((LOOK, 6, 'look_at_player'), (IDLE, 7, 'random_look_around')):
                goal = entity['newly_recognized'][key]
                self.assertEqual(goal['previous_rejection'], 'outside the supported goal subset')
                self.assertEqual(goal['missing_dependencies'], missing)
                self.assertEqual(goal['normalized'], {'kind': kind, 'priority': priority, 'selector': 'goal'}
                                 | ({'look_distance': 8.0, 'probability': 0.02} if key == LOOK else {}))
        self.assertEqual(deer['newly_recognized'][LOOK]['source_fields'],
                         {'priority': 6, 'look_distance': 8, 'probability': 0.02})
        self.assertEqual(mouse['newly_recognized'][LOOK]['source_fields'], {'priority': 6})
        self.assertEqual(deer['locomotion'][WALK], {
            'source_fields': {'can_path_over_water': True, 'avoid_water': True, 'avoid_damage_blocks': True},
            'rejection': 'unsupported component fields: avoid_damage_blocks, avoid_water, can_path_over_water',
        })
        self.assertIn('MOVE', deer['newly_recognized'][IDLE]['fidelity_caveat'])
        self.assertIn('minecraft:behavior.random_stroll', deer['unchanged_accepted'])
        self.assertEqual(deer['unresolved']['filtered_base_goals']['minecraft:behavior.avoid_mob_type']
                         ['entity_types'][0]['filters']['value'], 'player')
        self.assertIn('randomize', deer['unresolved']['events']['minecraft:entity_spawned'])

    def test_gargoyle_exports_retaliation_not_the_anger_lifecycle(self):
        result = self.invoke()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stderr, '')
        gargoyle = json.loads(result.stdout)['bg_vampirebiome:gargoyle']
        self.assertEqual(gargoyle['tier'], 'flight-and-events-first')
        self.assertEqual(set(gargoyle['newly_recognized']), {HURT})
        goal = gargoyle['newly_recognized'][HURT]
        self.assertEqual(goal['source_fields'], {'priority': 1})
        self.assertEqual(goal['normalized'], {'kind': 'hurt_by_target', 'priority': 1, 'selector': 'target'})
        self.assertEqual(goal['java_candidate'], 'HurtByTargetGoal')
        self.assertEqual(goal['missing_dependencies'], ['minecraft:movement', 'minecraft:movement.basic', WALK])
        self.assertEqual(gargoyle['locomotion']['minecraft:navigation.fly']['rejection'],
                         'outside the terrestrial movement subset')
        groups = gargoyle['unresolved']['component_groups']
        angry = groups['bg_vampirebiome:gargoyle_angry']
        self.assertTrue(angry['minecraft:angry']['broadcast_anger'])
        self.assertEqual(angry['minecraft:behavior.nearest_attackable_target']['entity_types'][0]['filters'],
                         {'test': 'is_family', 'subject': 'other', 'value': 'player'})
        self.assertEqual(groups['bg_vampirebiome:gargoyle_calm']['minecraft:on_target_acquired']['event'],
                         'bg_vampirebiome:become_angry')
        self.assertIn(LOOK, groups['bg_vampirebiome:gargoyle_wild'])
        self.assertEqual(gargoyle['unresolved']['events']['bg_vampirebiome:become_angry']['add'],
                         {'component_groups': ['bg_vampirebiome:gargoyle_angry']})

    def test_statue_is_unchanged_and_not_a_retaliation_candidate(self):
        result = self.invoke()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stderr, '')
        statue = json.loads(result.stdout)['bg_vampirebiome:gargoyle_statue']
        self.assertEqual(statue['tier'], 'no-new-goal')
        self.assertEqual(statue['newly_recognized'], {})
        self.assertEqual(statue['runtime'], 'not_generated')
        self.assertIn('minecraft:damage_sensor', statue['unresolved']['rejected'])

    def test_mismatched_export_is_rejected_without_partial_output_or_writes(self):
        profile = Path('specialized/v074/export-behaviors/bg_vampirebiome/deer.goals.json')
        with tempfile.TemporaryDirectory() as directory:
            toolkit = Path(directory)
            for version in ('v073', 'v074'):
                relative = Path('specialized') / version / 'export-behaviors/bg_vampirebiome'
                (toolkit / relative).mkdir(parents=True)
                for name in ('deer', 'mouse', 'gargoyle', 'gargoyle_statue'):
                    entry = relative / f'{name}.goals.json'
                    shutil.copyfile(TOOLKIT / entry, toolkit / entry)
                (toolkit / version).mkdir()
                shutil.copyfile(TOOLKIT / version / 'plan-detail.json', toolkit / version / 'plan-detail.json')
            path = toolkit / profile
            data = json.loads(path.read_text(encoding='utf-8'))
            data['source_sha256'] = '0' * 64
            path.write_text(json.dumps(data), encoding='utf-8')
            before = {p.relative_to(toolkit): p.read_bytes() for p in toolkit.rglob('*') if p.is_file()}
            result = self.invoke(toolkit)
            self.assertEqual(result.returncode, 2)
            self.assertEqual(result.stdout, '')
            self.assertEqual(result.stderr, 'audit_native_entity_goals: bg_vampirebiome:deer: source hash mismatch\n')
            self.assertEqual({p.relative_to(toolkit): p.read_bytes() for p in toolkit.rglob('*') if p.is_file()}, before)


if __name__ == '__main__':
    unittest.main()
