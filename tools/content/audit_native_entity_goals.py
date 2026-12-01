"""Read-only source audit for the deer/look and gargoyle/retaliation slices.

Run: python -B tools/content/audit_native_entity_goals.py ARCHIVE .local/toolkit-v074
Mouse corroborates the look findings; the statue is the unchanged control.
The JSON is evidence for a Java 26.3 handoff, not generated code or runtime parity.
"""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import re
from zipfile import BadZipFile, ZipFile


NS = 'bg_vampirebiome'
MC = 'minecraft:'
BEHAVIOR = MC + 'behavior.'
WALK = MC + 'navigation.walk'
GROUND = {MC + key for key in ('movement', 'movement.basic', 'jump.static', 'navigation.walk')}
ENTITIES = {'deer': 'deer', 'mouse': 'mouse', 'gargoyle': 'gargoyle', 'gargoyle_statue': 'statue_gargoyle'}
JAVA = {
    'look_at_player': ('LookAtPlayerGoal',
                       'LOOK-only; verify target visibility, cone, duration and scheduling before claiming parity'),
    'random_look_around': ('LOOK-only custom goal',
                           'Java RandomLookAroundGoal also locks MOVE; preserve concurrent strolling and test yaw/timing'),
    'hurt_by_target': ('HurtByTargetGoal',
                       'TARGET only; no setAlertOthers, and vanilla attack eligibility and universal anger still apply'),
}


def addon_json(raw):
    source = raw.decode('utf-8-sig')
    return json.loads(re.sub(r'"(?:\\.|[^"\\])*"|//[^\r\n]*',
                             lambda m: '' if m[0].startswith('//') else m[0], source))


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def require(condition, entity, message):
    if not condition:
        raise ValueError(f'{entity}: {message}')


def plan_evidence(plan, profile):
    def key(family):
        return json.dumps([profile['pack_uuid'], family, profile['source'], '$', 1], separators=(',', ':'))

    entity, behavior = key('entity'), key('behavior')
    return {
        **{family: [plan['work'][k]['status'], plan['work'][k]['action']]
           for family, k in (('behavior', behavior), ('entity', entity))},
        'requires_behavior': any(
            edge['dependent'] == entity and edge['prerequisite'] == behavior
            and edge['necessity'] == 'required' and edge['certainty'] == 'proven'
            for edge in plan['constraints']['implementation']
        ),
        'client_entity_resolution': next((row['resolution'] for row in plan['requirements']
                                         if row.get('dependent') == entity and 'client_entity' in row['families']), None),
    }


def goal_evidence(entity, key, old, new, components):
    kind = key.removeprefix(BEHAVIOR)
    source = components[key]
    normalized = next(goal for goal in new['values']['goals'] if goal['kind'] == kind)
    require(key not in old['accepted'] and key in old['rejected']
            and not any(goal['kind'] == kind for goal in old['values']['goals'])
            and key not in new['rejected'], entity, f'inconsistent recognition change for {key}')
    expected = {'kind': kind, 'priority': source['priority'],
                'selector': 'target' if kind == 'hurt_by_target' else 'goal'}
    supported_fields = {'priority'}
    if kind == 'look_at_player':
        supported_fields |= {'look_distance', 'probability'}
        expected.update(look_distance=source.get('look_distance', 8), probability=source.get('probability', 0.02))
    elif kind == 'hurt_by_target':
        supported_fields |= {field for field in ('alert_same_type', 'hurt_owner') if source.get(field) is False}
    require(source.keys() <= supported_fields and normalized == expected,
            entity, f'normalized values do not match source for {key}')
    # Toolkit's terrestrial template gate: movement speed is checked by the
    # physical profile; the other ground components must be accepted here.
    present = set(new['accepted']) | (components.keys() & {MC + 'movement'})
    missing = sorted(GROUND - present)
    require(all(dep in components for dep in GROUND & present)
            and missing == new['values']['missing_dependencies'].get(key, []),
            entity, f'ground prerequisites do not match source/profile for {key}')
    candidate, caveat = JAVA[kind]
    return {'previous_rejection': old['rejected'][key], 'normalized': normalized,
            'source_fields': source, 'missing_dependencies': missing,
            'java_candidate': candidate, 'fidelity_caveat': caveat}


def inspect_entity(archive, packs, pack_uuid, toolkit, plans, name, stem):
    entity = f'{NS}:{name}'
    bp, rp = packs
    path = f'{bp}/entities/bg/{stem}.json'
    raw = archive.read(path)
    source = addon_json(raw)[MC + 'entity']
    digest = sha256(raw).hexdigest()
    require(source['description']['identifier'] == entity, entity, 'source ID mismatch')
    profiles = [read_json(toolkit / 'specialized' / version / 'export-behaviors' / NS / f'{name}.goals.json')
                for version in ('v073', 'v074')]
    for profile in profiles:
        require((profile['id'], profile['source'], profile['pack_uuid'], profile['profile'])
                == (entity, path, pack_uuid, 'goals'), entity, 'profile provenance mismatch')
        require(profile['source_sha256'] == digest, entity, 'source hash mismatch')
        require(profile['runtime'] == 'not_generated', entity, 'expected non-runtime goal profile')
    old, new = profiles
    old_plan, new_plan = (plan_evidence(plan, new) for plan in plans)
    require(old_plan == new_plan, entity, 'plan evidence changed between versions')
    client = addon_json(archive.read(f'{rp}/entity/bg/{stem}.json'))[MC + 'client_entity']
    components = source['components']
    added = sorted(set(new['accepted']) - set(old['accepted']))
    require(all(key in {BEHAVIOR + kind for kind in JAVA} for key in added), entity, 'unexpected new goal/component')
    goals = {key: goal_evidence(entity, key, old, new, components) for key in added}
    unchanged = [goal for goal in new['values']['goals'] if BEHAVIOR + goal['kind'] not in goals]
    require(unchanged == old['values']['goals'] and len(new['values']['goals']) == len(unchanged) + len(goals),
            entity, 'unexpected normalized goal delta')
    if not goals:
        tier = 'no-new-goal'
    elif MC + 'navigation.fly' in components:
        tier = 'flight-and-events-first'
    else:
        missing = {dep for row in goals.values() for dep in row['missing_dependencies']}
        tier = 'locomotion-first' if missing - {WALK} else 'ground-host-first'
    return {
        'source': path, 'source_sha256': new['source_sha256'], 'runtime': new['runtime'], 'tier': tier,
        'plan': new_plan, 'client_binding_matches_archive': client['description']['identifier'] == entity,
        'newly_recognized': goals, 'unchanged_accepted': sorted(set(old['accepted']) & set(new['accepted'])),
        'locomotion': {k: {'source_fields': v, 'rejection': new['rejected'].get(k)}
                       for k, v in components.items() if k in GROUND or k.startswith(
                           (MC + 'navigation.', MC + 'movement.', MC + 'jump.'))
                       or k in {MC + 'can_fly', MC + 'can_climb'}},
        'unresolved': {
            'filtered_base_goals': {k: components[k] for k in new['rejected'] if k.startswith(BEHAVIOR)
                                    and 'entity_types' in components.get(k, {})},
            'component_groups': source.get('component_groups', {}),
            'events': source.get('events', {}),
            'rejected': new['rejected'], 'blockers': new['blockers'],
        },
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path, help='original Bedrock .mcaddon')
    parser.add_argument('toolkit', type=Path, help='local root with v073/v074 plan-detail and specialized exports')
    args = parser.parse_args()
    try:
        plans = [read_json(args.toolkit / version / 'plan-detail.json') for version in ('v073', 'v074')]
        with ZipFile(args.archive) as archive:
            roots = {path.split('/')[0] for path in archive.namelist() if path.endswith('/manifest.json')}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            behavior_pack, resource_pack = (addon_json(archive.read(f'{root}/manifest.json')) for root in (bp, rp))
            companion = {key: resource_pack['header'][key] for key in ('uuid', 'version')}
            require(companion in behavior_pack.get('dependencies', []), 'archive', 'expected linked resource pack')
            report = {f'{NS}:{name}': inspect_entity(archive, (bp, rp), behavior_pack['header']['uuid'],
                                                    args.toolkit, plans, name, stem)
                      for name, stem in ENTITIES.items()}
    except (OSError, ValueError, KeyError, BadZipFile, StopIteration, TypeError, AttributeError) as error:
        parser.exit(2, f'{parser.prog.removesuffix(".py")}: {error}\n')
    print(json.dumps(report, indent=2, sort_keys=True))


if __name__ == '__main__':
    main()
