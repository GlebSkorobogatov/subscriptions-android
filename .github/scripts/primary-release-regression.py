#!/usr/bin/env python3
"""Verify the two exact, signed non-debuggable APKs on a disposable emulator."""

import json
import os
from datetime import date, datetime
from hashlib import sha256
from pathlib import Path
import re
import runpy
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from zoneinfo import ZoneInfo

import f04_upgrade_data as data


PRIMARY = data.PRIMARY_PACKAGE
F04 = data.PACKAGE
BASELINE = (1, '0.1')
CANDIDATE = (2, '1.0.0')
F04_VERSION = (7, '0.7-f04-test')
REPORT = Path(os.environ.get('PRIMARY_SYSTEM_REPORT', 'app/build/reports/primary-release-api35'))
os.environ['F04_SYSTEM_REPORT'] = str(REPORT)
runtime = runpy.run_path(str(Path(__file__).with_name('reminders-system-regression.py')))
adb, shell, start, ui_xml, until = (runtime[name] for name in ('adb', 'shell', 'start', 'ui_xml', 'until'))
installed_build = runtime['installed_build']
settings_sha256 = runtime['settings_sha256']
package_failures = runtime['package_failures']


def checked(name, scenario):
    runtime['record_scenario'](name, scenario)
    result = runtime['RESULTS'][-1]
    assert result['status'] == 'PASS', f'{name} failed. See {REPORT}/results.json'
    return result['evidence']


def write_json(name, content):
    (REPORT / name).write_text(json.dumps(content, ensure_ascii=False, indent=2), encoding='utf-8')


def apk_sha256(apk):
    return sha256(apk.read_bytes()).hexdigest()


def install(apk, *flags):
    assert adb('install', *flags, str(apk)).splitlines()[-1] == 'Success'


def app_root():
    adb('root')
    adb('wait-for-device')
    until('ADB root available on the disposable emulator', lambda: shell('id', '-u'), lambda value: value == '0')


def assert_installed_apk(package, apk):
    installed = shell('pm', 'path', package)
    assert re.fullmatch(r'package:/data/app/[^\s]+/base\.apk', installed), installed
    installed_hash = shell('sha256sum', installed.removeprefix('package:')).split()[0]
    assert installed_hash == apk_sha256(apk), (installed_hash, apk)
    return installed_hash


def assert_version(package, expected):
    installed = installed_build(package)
    assert installed and (installed['version_code'], installed['version_name']) == expected, installed
    return installed


def check_inputs(tools, primary_baseline, primary_seed, candidate, f04_seed, f04_apk):
    inputs = (
        (primary_baseline, PRIMARY, BASELINE, False),
        (primary_seed, PRIMARY, BASELINE, True),
        (candidate, PRIMARY, CANDIDATE, False),
        (f04_seed, F04, F04_VERSION, True),
        (f04_apk, F04, F04_VERSION, False),
    )
    certificates = {}
    aapt = str(tools / 'aapt')
    for apk, package, version, debug_seed in inputs:
        assert runtime['apk_version'](apk, tools, package) == version
        manifest = subprocess.check_output([aapt, 'dump', 'xmltree', str(apk), 'AndroidManifest.xml'], text=True)
        if debug_seed:
            badging = subprocess.check_output([aapt, 'dump', 'badging', str(apk)], text=True)
            assert 'application-debuggable' in badging and 'ReminderSystemProbeReceiver' in manifest, apk
        else:
            runtime['assert_owner_apk'](apk, tools)
            for component in ('LargeFontReviewActivity', 'StorageFailureTestActivity', 'Instrumentation'):
                assert component not in manifest, f'Debug component in {apk}: {component}'
        certificates[apk] = runtime['certificate_sha256'](apk, tools)
    assert certificates[primary_baseline] == certificates[primary_seed] == certificates[candidate]
    assert certificates[f04_seed] == certificates[f04_apk]
    assert BASELINE[0] < CANDIDATE[0]
    return {apk.name: {'package': package, 'version': version, 'debug_seed': debug_seed,
                       'certificate_sha256': certificates[apk], 'apk_sha256': apk_sha256(apk)}
            for apk, package, version, debug_seed in inputs}


def ui_contains(xml, package, text):
    return any(node.get('package') == package and text in (node.get('text', '') + node.get('content-desc', ''))
               for node in ET.fromstring(xml).iter('node'))


def visible_subscription(fixture):
    package, service = fixture['package'], fixture['service']
    return until(f'{package} shows its saved subscription', ui_xml,
                 lambda value: runtime['home_xml'](value, package) and ui_contains(value, package, service))


def clean_install(candidate):
    assert installed_build(PRIMARY) is None and installed_build(F04) is None
    install(candidate)
    installed = assert_version(PRIMARY, CANDIDATE)
    runtime['assert_non_debuggable_install'](PRIMARY)
    launch = start(PRIMARY)
    assert re.search(r'^LaunchState: COLD$', launch, re.M), launch
    xml = until('Clean release shows an empty list', ui_xml,
                lambda value: runtime['home_xml'](value, PRIMARY) and ui_contains(value, PRIMARY, 'Подписок пока нет'))
    (REPORT / 'clean-install.xml').write_text(xml, encoding='utf-8')
    (REPORT / 'clean-install.png').write_bytes(subprocess.check_output(['adb', 'exec-out', 'screencap', '-p'], timeout=35))
    installed_hash = assert_installed_apk(PRIMARY, candidate)
    # This installation was created above on an emulator without either package.
    assert adb('uninstall', PRIMARY).splitlines()[-1] == 'Success'
    assert installed_build(PRIMARY) is None
    return {'installed': installed, 'candidate_apk_sha256': installed_hash, 'empty_subscription_list': True}


def seeded_release(package, seed_apk, release_apk, version, *, service, reminder_time):
    install(seed_apk, '-t')
    installed = assert_version(package, version)
    shell('pm', 'grant', package, 'android.permission.POST_NOTIFICATIONS')
    seeded = runtime['prepare_fixture'](package)
    assert seeded['time'] == reminder_time, seeded['time']
    fixture = seeded['fixture']
    generation, active_id, work, target = (fixture[key] for key in ('generation', 'subscription', 'work', 'target'))
    due = next(row for row in seeded['rows'] if row['target'] == target and row['offset'] == 1)
    preferences = settings_sha256(generation, package=package)
    data.seed(generation, active_id, date.fromisoformat(target), package=package)
    rows = data.snapshot(generation, data.BASE_SCHEMA, package=package)
    assert any(row['id'] == active_id and row['name'] == service for row in rows['subscriptions'])
    install(release_apk, '-r')
    assert assert_version(package, version) == installed
    runtime['assert_non_debuggable_install'](package)
    before = {'package': package, 'service': service, 'installed': installed, 'fixture': fixture,
              'apk_sha256': assert_installed_apk(package, release_apk), 'room_schema': data.BASE_SCHEMA,
              'room_data': rows, 'settings_sha256': preferences, 'reminder_time': reminder_time,
              'reminder_id': due['id'], 'notification_tag': f'reminder:v1:{generation}:{active_id}'}
    assert_persisted(before, pending=True)
    return before


def assert_persisted(before, *, pending=False):
    package = before['package']
    fixture = before['fixture']
    generation = fixture['generation']
    assert data.snapshot(generation, data.TARGET_SCHEMA, rooted=True, package=package) == before['room_data']
    assert settings_sha256(generation, rooted=True, package=package) == before['settings_sha256']
    assert data.open_app_file('files/active-generation.pointer', rooted=True, package=package).decode().strip() == generation
    state = 'PENDING' if pending else 'DELIVERED'
    assert data.owner_delivery_state(generation, before['reminder_id'], package=package) == (state,)
    if pending:
        assert data.persisted_work(fixture['work'], package=package) == (runtime['REMINDER_WORKER'], 0)


def package_uid(package):
    listing = shell('pm', 'list', 'packages', '-U', '--user', '0', package)
    uid = re.search(rf'^package:{re.escape(package)} uid:(\d+)$', listing, re.M)
    assert uid, listing
    assert shell('stat', '-c', '%u', f'/data/user/0/{package}') == uid[1]
    return uid[1]


def assert_isolation(primary, isolated):
    primary_ids, f04_ids = ({row['id'] for row in item['room_data']['subscriptions']} for item in (primary, isolated))
    assert primary_ids.isdisjoint(f04_ids)
    assert primary['settings_sha256'] != isolated['settings_sha256']
    assert primary['room_data']['assets'][0]['sha256'] != isolated['room_data']['assets'][0]['sha256']
    assert all(primary['fixture'][key] != isolated['fixture'][key] for key in ('generation', 'work'))
    assert primary['reminder_id'] != isolated['reminder_id']
    uids = {item['package']: package_uid(item['package']) for item in (primary, isolated)}
    assert uids[PRIMARY] != uids[F04]
    for own, other in ((primary, isolated), (isolated, primary)):
        foreign = other['fixture']['generation']
        root = f"/data/user/0/{own['package']}"
        for path in (f'databases/subscriptions-{foreign}.db', f'files/datastore/settings-{foreign}.preferences_pb',
                     f'files/assets/{foreign}'):
            absent = data.shell('sh', '-c', f'test ! -e {root}/{path} && echo yes')
            assert absent.strip() == b'yes', f'Cross-package storage in {own["package"]}: {path}'
    return {'distinct_package_uids': uids, 'distinct_generations': True, 'distinct_room_and_images': True,
            'distinct_datastore': True, 'distinct_pending_work_and_ledger': True, 'foreign_paths_absent': True}


def notification_key(listing, fixture):
    for line in listing.splitlines():
        fields = line.strip().split('|')
        if len(fields) >= 5 and fields[1] == fixture['package'] and fields[3] == fixture['notification_tag']:
            return line.strip()
    return None


def background_notification_keys(fixtures, initial_time):
    zone = ZoneInfo(shell('getprop', 'persist.sys.timezone'))
    target = datetime.fromtimestamp(initial_time, zone).date().isoformat()
    assert all(fixture['fixture']['target'] == target for fixture in fixtures), target
    set_epoch = runtime['set_emulator_epoch']
    set_epoch(initial_time - 48 * 3600)
    for fixture in fixtures:
        start(fixture['package'])
        visible_subscription(fixture)

    def resumed_activities():
        activities = shell('dumpsys', 'activity', 'activities').splitlines()
        return [line.strip() for line in activities if 'topResumedActivity' in line or 'mResumedActivity' in line]

    def apps_in_background(activities):
        return activities and not any(f"{fixture['package']}/" in line for fixture in fixtures for line in activities)

    shell('input', 'keyevent', 'KEYCODE_HOME')
    at_home = until('Both APKs have left the foreground', resumed_activities, apps_in_background)
    listing = shell('cmd', 'notification', 'list')
    for fixture in fixtures:
        package, generation = fixture['package'], fixture['fixture']['generation']
        assert 'stopped=true' not in shell('dumpsys', 'package', package)
        assert not notification_key(listing, fixture), f'{package} already published its reminder'
        assert data.owner_delivery_state(generation, fixture['reminder_id'], package=package) == ('PENDING',)

    # A real Android TIME_SET makes both reminders eligible while neither activity is foreground.
    set_epoch(initial_time)

    def notification_listing_at_home():
        activities = resumed_activities()
        assert apps_in_background(activities), activities
        return shell('cmd', 'notification', 'list'), activities

    (listing, at_delivery) = until('Both packages post their own native reminder in the background',
                                  notification_listing_at_home,
                                  lambda snapshot: all(notification_key(snapshot[0], fixture) for fixture in fixtures),
                                  timeout=55)
    return listing, at_home, at_delivery


def verify_notifications(fixtures):
    automatic = shell('settings', 'get', 'global', 'auto_time')
    initial_time = int(shell('date', '+%s'))
    started = time.monotonic()
    try:
        shell('settings', 'put', 'global', 'auto_time', '0')
        return verify_notification_routes(fixtures, *background_notification_keys(fixtures, initial_time))
    finally:
        shell('cmd', 'alarm', 'set-time', str((initial_time + int(time.monotonic() - started)) * 1000))
        if automatic == 'null':
            shell('settings', 'delete', 'global', 'auto_time')
        else:
            shell('settings', 'put', 'global', 'auto_time', automatic)


def verify_notification_routes(fixtures, listing, at_home, at_delivery):
    evidence = {}
    for fixture in fixtures:
        package, generation = fixture['package'], fixture['fixture']['generation']
        until(f'{package} acknowledges its original ledger row',
              lambda: data.owner_delivery_state(generation, fixture['reminder_id'], package=package),
              lambda state: state == ('DELIVERED',), timeout=45)
        evidence[package] = {'system_notification_key': notification_key(listing, fixture),
                             'original_ledger_row': fixture['reminder_id'], 'ledger_state': 'DELIVERED'}
    for fixture in fixtures:
        package = fixture['package']
        start(package)
        visible_subscription(fixture)
        runtime['kill_owner_background_process'](package)
        assert notification_key(shell('cmd', 'notification', 'list'), fixture)
        prefix = 'primary-' if package == PRIMARY else 'f04-'
        runtime['open_notification_details'](require_cold=True, package=package,
                                             service=fixture['service'], evidence_prefix=prefix)
        evidence[package]['cold_click_routes_to_own_subscription'] = True
    return {'at_home_before_time_set': at_home, 'at_delivery': at_delivery, 'notifications': evidence}


def upgrade(candidate, primary, isolated):
    assert installed_build(F04) == isolated['installed']
    install(candidate, '-r')
    installed = assert_version(PRIMARY, CANDIDATE)
    assert installed['first_install_time'] == primary['installed']['first_install_time']
    runtime['assert_non_debuggable_install'](PRIMARY)
    runtime['assert_non_debuggable_install'](F04)
    assert_persisted(primary, pending=True)
    assert_persisted(isolated, pending=True)
    assert installed_build(F04) == isolated['installed']
    return {'before': primary['installed'], 'after': installed, 'candidate_apk_sha256': assert_installed_apk(PRIMARY, candidate),
            'f04_unchanged': installed_build(F04), 'room_schema': [data.BASE_SCHEMA, data.TARGET_SCHEMA],
            'preserved_subscription_ids': [row['id'] for row in primary['room_data']['subscriptions']],
            'settings_sha256': primary['settings_sha256'], 'image_sha256': primary['room_data']['assets'][0]['sha256'],
            'pending_work_uuid': primary['fixture']['work'], 'pending_work_class': runtime['REMINDER_WORKER']}


def reboot(fixtures, candidate, f04_apk):
    user_state = runtime['reboot_device']()
    app_root()
    for fixture, apk in zip(fixtures, (candidate, f04_apk), strict=True):
        package = fixture['package']
        runtime['assert_non_debuggable_install'](package)
        assert_installed_apk(package, apk)
        start(package)
        xml = visible_subscription(fixture)
        prefix = 'primary' if package == PRIMARY else 'f04'
        (REPORT / f'{prefix}-reboot.xml').write_text(xml, encoding='utf-8')
        assert_persisted(fixture)
    return {'real_reboot': True, 'user_state': user_state, 'both_packages_and_datasets_opened': True}


def main():
    assert shell('getprop', 'ro.kernel.qemu') == '1', 'Refusing to run on a physical device'
    assert installed_build(PRIMARY) is None and installed_build(F04) is None, 'A fresh emulator is required'
    sdk = os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT']
    tools = Path(sdk) / 'build-tools/35.0.0'
    main_baseline, primary_seed, candidate, f04_seed, f04_apk = (Path(os.environ[name]) for name in (
        'PRIMARY_BASELINE_APK', 'PRIMARY_SEED_APK', 'PRIMARY_CANDIDATE_APK', 'F04_ISOLATION_SEED_APK', 'F04_ISOLATION_APK'))
    inputs = checked('signed_apk_inputs', lambda: check_inputs(tools, main_baseline, primary_seed, candidate, f04_seed, f04_apk))
    write_json('apk-inputs.json', inputs)
    before_failures = {package: package_failures(package) for package in (PRIMARY, F04)}
    app_root()
    checked('primary_clean_install', lambda: clean_install(candidate))
    isolated = checked('f04_optimized_fixture', lambda: seeded_release(
        F04, f04_seed, f04_apk, F04_VERSION, service='F04 Test Service', reminder_time='09:00'))
    primary = checked('primary_unmodified_baseline_fixture', lambda: seeded_release(
        PRIMARY, primary_seed, main_baseline, BASELINE, service='Primary Test Service', reminder_time='10:34'))
    write_json('upgrade-before.json', primary)
    write_json('f04-before.json', isolated)
    checked('primary_in_place_upgrade', lambda: upgrade(candidate, primary, isolated))
    checked('package_storage_isolation', lambda: assert_isolation(primary, isolated))
    fixtures = (primary, isolated)
    checked('both_native_notifications_and_cold_routes', lambda: verify_notifications(fixtures))
    for fixture in fixtures:
        assert_persisted(fixture)
    checked('primary_cold_launcher', lambda: runtime['cold_launcher'](PRIMARY))
    pre_reboot = {package: package_failures(package) - before_failures[package] for package in (PRIMARY, F04)}
    checked('reboot_preserves_both_installations', lambda: reboot(fixtures, candidate, f04_apk))

    def primary_ui():
        script = Path(__file__).with_name('f04-owner-ui.py')
        subprocess.run([sys.executable, str(script), '--primary-release', str(CANDIDATE[0]), CANDIDATE[1]],
                       check=True, timeout=600)
        return {'cases': json.loads((REPORT / 'owner-ui-results.json').read_text(encoding='utf-8'))}

    checked('primary_optimized_ui', primary_ui)

    def final_isolation():
        assert_persisted(isolated)
        assert installed_build(F04) == isolated['installed']
        assert assert_installed_apk(F04, f04_apk) == isolated['apk_sha256']
        failures = {package: sorted(pre_reboot[package] | (package_failures(package) - before_failures[package]))
                    for package in (PRIMARY, F04)}
        assert not any(failures.values()), failures
        return {'f04_data_and_apk_unchanged_after_primary_ui_writes': True, 'app_crash_or_anr_events': 0}

    checked('final_isolation_and_runtime_errors', final_isolation)


if __name__ == '__main__':
    main()
