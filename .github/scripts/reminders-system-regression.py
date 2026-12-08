#!/usr/bin/env python3
"""External ADB tests: real process boundaries/reboot/Doze, never an instrumentation process.
Only the disposable emulator and the opt-in .f04test package may be reset.
Observable-state polling has a deadline; it does not simulate WorkManager timing guarantees.
"""
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from datetime import date, datetime
from hashlib import sha256
from zoneinfo import ZoneInfo
import f04_upgrade_data

PACKAGE = f04_upgrade_data.PACKAGE
NAMESPACE = f04_upgrade_data.PRIMARY_PACKAGE
UPGRADE_FROM = (6, '0.6-f04-test')
UPGRADE_TO = (7, '0.7-f04-test')
REMINDER_WORKER = NAMESPACE + '.background.ReminderWorker'
REPORT = Path(os.environ.get('F04_SYSTEM_REPORT', 'app/build/reports/reminders-system-api35'))
REPORT.mkdir(parents=True, exist_ok=True)
RESULTS = []


def adb(*args, timeout=40, check=True, include_stderr=False):
    p = subprocess.run(['adb', *args], capture_output=True, text=True, timeout=timeout)
    if check and p.returncode:
        raise AssertionError(f'adb {args}: {p.stdout} {p.stderr}')
    return (p.stdout + p.stderr if include_stderr else p.stdout).strip()


def shell(*args, **kwargs):
    return adb('shell', *args, **kwargs)


def until(label, read, valid, timeout=30):
    end = time.monotonic() + timeout
    value = None
    while time.monotonic() < end:
        value = read()
        if valid(value):
            return value
        time.sleep(.3)
    raise AssertionError(f'{label}: deadline exceeded; last={value}')


def probe(command='inspect', *, package=PACKAGE):
    assert package in (PACKAGE, NAMESPACE)
    if package == NAMESPACE:
        assert shell('getprop', 'ro.kernel.qemu') == '1'

    def read():
        out = shell('am', 'broadcast', '-f', '0x10000000', '-n', f'{package}/{NAMESPACE}.app.ReminderSystemProbeReceiver',
                    '--es', 'command', command)
        match = re.search(r'Broadcast completed: result=(\d+), data="(.*)"', out)
        assert match, f'No ordered probe result: {out}'
        return match[1], json.loads(match[2])

    def is_temporary(result):
        code, payload = result
        return (code == '1' and payload.get('error') == 'StorageUnavailable'
                and payload.get('detail') == 'Storage unavailable: TEMPORARY')

    # The read-only probe opens Room independently while startup can update the ledger.
    # Retry only that transient read. Write commands and other failures are kept strict.
    if command == 'inspect':
        code, payload = until('Read-only probe snapshot is stable', read, lambda result: not is_temporary(result), timeout=5)
    else:
        code, payload = read()
    assert code == '0', payload
    return payload


def start(package=PACKAGE):
    shell('input', 'keyevent', 'KEYCODE_WAKEUP')
    shell('wm', 'dismiss-keyguard')
    result = shell('am', 'start', '-W', '-a', 'android.intent.action.MAIN',
                   '-c', 'android.intent.category.LAUNCHER', '-n', f'{package}/{NAMESPACE}.app.MainActivity')
    assert re.search(r'^Status: ok$', result, re.M), result
    return result


def ui_xml():
    path = '/data/local/tmp/f04-ui.xml'
    dump = shell('uiautomator', 'dump', path, include_stderr=True)
    if f'dumped to: {path}' not in dump:
        # UiAutomator can return exit code zero before a window hierarchy exists.
        # Report that attempt to the caller's poll instead of reading an absent or stale file.
        return ET.tostring(ET.Element('hierarchy', {'dump_output': dump}), encoding='unicode')
    xml = shell('cat', path)
    if "Pixel Launcher isn't responding" in xml:
        close_pixel_launcher_anr(xml)
    return xml


def close_pixel_launcher_anr(xml):
    # On a disposable emulator only, recover once from the verified system overlay.
    # Application ANRs and repeated system failures remain visible to the assertions.
    evidence = REPORT / 'pixel-launcher-anr.xml'
    if evidence.exists():
        return
    nodes = list(ET.fromstring(xml).iter('node'))
    title = "Pixel Launcher isn't responding"
    if not any(n.get('package') == 'android' and n.get('resource-id') == 'android:id/alertTitle'
               and n.get('text') == title for n in nodes):
        return
    events = shell('logcat', '-b', 'events', '-d', '-s', 'am_anr')
    if ',com.google.android.apps.nexuslauncher,' not in events:
        return
    close = next((n for n in nodes if n.get('package') == 'android' and n.get('resource-id') == 'android:id/aerr_close'
                  and n.get('clickable') == 'true'), None)
    if close is None:
        return
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', close.attrib['bounds']))
    evidence.write_text(xml, encoding='utf-8')
    (REPORT / 'pixel-launcher-anr-events.txt').write_text(events, encoding='utf-8')
    print('Dismissing verified Pixel Launcher ANR on the disposable emulator', flush=True)
    shell('input', 'tap', str((x1+x2)//2), str((y1+y2)//2))


def home_xml(xml, package=PACKAGE):
    return any(node.get('package') == package and 'Подписки' in node.get('text', '')
               for node in ET.fromstring(xml).iter('node'))


def assert_fixture_delivery(state, before, expected_state):
    rows = state['rows']
    keys = [(row['type'], row['target'], row['offset']) for row in rows]
    assert len(keys) == len(set(keys)) and all(key[0] == 'RENEWAL' for key in keys), state
    target = before['fixture']['target']
    matching = [row for row in rows if row['target'] == target and row['offset'] == 1]
    expected = [row['id'] for row in before['rows'] if row['target'] == target and row['offset'] == 1]
    assert len(matching) == 1 and [row['id'] for row in matching] == expected, state
    # JSONObject omits a property when its Kotlin value is null.
    assert matching[0]['state'] == expected_state and matching[0].get('claim') is None, state


def control_ids(state):
    return {work['id'] for work in state['work'] if work['control']}


def completed_control_since(previous_ids, state):
    return any(work['control'] and work['id'] not in previous_ids and work['state'] == 'SUCCEEDED'
               for work in state['work'])


def fixture():
    # Destructive ONLY for a fresh CI sandbox, behind emulator + exact package guards in main().
    assert shell('getprop', 'ro.kernel.qemu') == '1'
    assert PACKAGE.endswith('.f04test')
    shell('pm', 'clear', PACKAGE)
    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    return prepare_fixture()


def prepare_fixture(package=PACKAGE):
    start(package)
    until('Main screen loaded', ui_xml, lambda xml: home_xml(xml, package))
    until('Startup reconciliation completed', lambda: probe(package=package),
          lambda s: all(w['state'] not in ('RUNNING', 'ENQUEUED', 'BLOCKED') for w in s['work'] if w['control']))
    shell('input', 'keyevent', 'KEYCODE_BACK')
    until('Activity finished', lambda: shell('dumpsys', 'activity', 'activities'),
          lambda x: not any(f'{package}/' in line and 'mResumedActivity' in line for line in x.splitlines()))
    state = probe('prepare', package=package)
    assert_fixture_delivery(state, state, 'PENDING')
    assert not state['notifications'] and state['currentTarget'] == state['fixture']['target'], state
    return state


def apk_version(apk, tools, package_id=PACKAGE):
    badging = subprocess.check_output([str(tools / 'aapt'), 'dump', 'badging', str(apk)], text=True)
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    assert package and package[1] == package_id, f'Expected package {package_id} in {apk}'
    return int(package[2]), package[3]


def certificate_sha256(apk, tools):
    details = subprocess.check_output([str(tools / 'apksigner'), 'verify', '--print-certs', str(apk)], text=True)
    digests = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$', details, re.M)
    assert len(digests) == 1, details
    return digests[0]


def assert_owner_apk(apk, tools):
    aapt = str(tools / 'aapt')
    badging = subprocess.check_output([aapt, 'dump', 'badging', str(apk)], text=True)
    manifest = subprocess.check_output([aapt, 'dump', 'xmltree', str(apk), 'AndroidManifest.xml'], text=True)
    assert 'application-debuggable' not in badging, f'Debuggable APK: {apk}'
    assert 'ReminderSystemProbeReceiver' not in manifest and 'IsolatedMainActivity' not in manifest, apk


def assert_non_debuggable_install(package=PACKAGE):
    run_as = shell('run-as', package, 'true', check=False, include_stderr=True)
    assert 'not debuggable' in run_as, f'Owner APK permitted run-as or returned an unrelated error: {run_as}'


def installed_build(package_id=PACKAGE):
    info = shell('dumpsys', 'package', package_id)
    version = re.search(r'^\s*versionCode=(\d+)\b', info, re.M)
    if not version:
        return None
    name = re.search(r'^\s*versionName=(.+)$', info, re.M)
    first_install = re.search(r'^\s*firstInstallTime=(.+)$', info, re.M)
    assert name and first_install, info
    return {'version_code': int(version[1]), 'version_name': name[1].strip(), 'first_install_time': first_install[1].strip()}


def settings_sha256(generation, *, rooted=False, package=PACKAGE):
    assert re.fullmatch(r'[0-9a-f-]{36}', generation), generation
    path = f'files/datastore/settings-{generation}.preferences_pb'
    settings = f04_upgrade_data.open_app_file(path, rooted, package=package)
    assert settings, 'Missing persisted preferences'
    return sha256(settings).hexdigest()


def find_ui_control(root, label, attribute, clickable):
    parents = {child: node for node in root.iter() for child in node}
    for node in root.iter('node'):
        if node.get('package') != PACKAGE or label not in node.get(attribute, ''):
            continue
        area = tuple(map(int, re.findall(r'\d+', node.get('bounds', ''))))
        if len(area) != 4 or area[2] <= area[0] or area[3] <= area[1]:
            continue
        if not clickable:
            return area
        # UiAutomator has separate native nodes for a Compose label and its owning button.
        action = node
        while action is not None and action.get('package') == PACKAGE:
            if action.get('clickable') == 'true' and action.get('enabled') == 'true':
                return area
            action = parents.get(action)
    return None


def wait_for_ui_control(label, attribute, clickable=False):
    return until(f'Visible control: {label}',
                 lambda: find_ui_control(ET.fromstring(ui_xml()), label, attribute, clickable), bool)


def tap_ui_control(label, attribute):
    x1, y1, x2, y2 = wait_for_ui_control(label, attribute, clickable=True)
    shell('input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2))


def settings_time_card():
    label = 'Время уведомлений'
    for _ in range(5):
        xml = ui_xml()
        (REPORT / 'upgrade-settings.xml').write_text(xml, encoding='utf-8')
        root = ET.fromstring(xml)
        card = (find_ui_control(root, label, 'text', clickable=False)
                or find_ui_control(root, label, 'content-desc', clickable=False))
        viewport = next((node for node in root.iter('node')
                         if node.get('package') == PACKAGE and node.get('scrollable') == 'true'
                         and node.get('class') == 'android.widget.ScrollView'), None)
        if viewport is None:
            viewport = next((node for node in root.iter('node')
                             if node.get('package') == PACKAGE and node.get('scrollable') == 'true'), None)
        coords = tuple(map(int, re.findall(r'\d+', viewport.get('bounds', '')))) if viewport is not None else ()
        if len(coords) != 4:
            if card:
                return card
            continue
        x1, y1, x2, y2 = coords
        if card and y1 + (y2 - y1) * 0.08 < (card[1] + card[3]) / 2 < y1 + (y2 - y1) * 0.8:
            return card
        # Open the card above the floating navigation island using a real scroll gesture.
        x = str((x1 + x2) // 2)
        height = y2 - y1
        shell('input', 'swipe', x, str(y1 + height * 3 // 4), x, str(y1 + height // 3), '420')
    raise AssertionError(f'Visible control: {label}; see upgrade-settings.xml')


def choose_upgrade_reminder_time():
    # Configure reminders through the baseline UI before replacing its APK.
    start()
    tap_ui_control('Настройки', 'content-desc')
    wait_for_ui_control('Оформление', 'text')
    x1, y1, x2, y2 = settings_time_card()
    shell('input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2))
    x1, y1, x2, y2 = wait_for_ui_control('Минуты', 'content-desc')
    x = str((x1 + x2) // 2)
    y = (y1 + y2) // 2
    distance = (y2 - y1) // 5
    shell('input', 'swipe', x, str(y + distance), x, str(y - distance), '500')
    x1, y1, x2, y2 = wait_for_ui_control('Готово', 'text')
    shell('input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2))
    return until('A non-default reminder time is persisted', probe, lambda state: state['time'] != '09:00')


def package_upgrade(previous, candidate, tools, coexistence_apk, *, seed_apk=None):
    owner = seed_apk is not None
    assert apk_version(previous, tools) == UPGRADE_FROM
    assert apk_version(candidate, tools) == UPGRADE_TO
    previous_cert = certificate_sha256(previous, tools)
    candidate_cert = certificate_sha256(candidate, tools)
    assert previous_cert == candidate_cert, (previous_cert, candidate_cert)
    if owner:
        assert apk_version(seed_apk, tools) == UPGRADE_FROM
        assert certificate_sha256(seed_apk, tools) == previous_cert
        assert_owner_apk(previous, tools)
        assert_owner_apk(candidate, tools)
    assert installed_build() is None, 'Upgrade requires a fresh emulator with no installed test package'
    previous_anrs = shell('logcat', '-b', 'events', '-d', '-s', 'am_anr').count(PACKAGE)

    main_version = apk_version(coexistence_apk, tools, NAMESPACE)
    assert installed_build(NAMESPACE) is None, 'Coexistence check requires a fresh emulator'
    assert adb('install', '-t', str(coexistence_apk)).splitlines()[-1] == 'Success'
    main_app = installed_build(NAMESPACE)
    assert main_app and (main_app['version_code'], main_app['version_name']) == main_version, main_app

    assert adb('install', '-t', str(seed_apk if owner else previous)).splitlines()[-1] == 'Success'
    before_install = installed_build()
    assert before_install and (before_install['version_code'], before_install['version_name']) == UPGRADE_FROM, before_install
    configured = choose_upgrade_reminder_time()
    # Persist the selected time before authoring the missed reminder. Changing it afterwards
    # intentionally invalidates the previously planned occurrence instead of inventing a past one.
    shell('am', 'force-stop', PACKAGE)
    seeded = prepare_fixture()
    before = probe()
    assert before['time'] == configured['time'], (configured, before)
    assert before['fixture'] == seeded['fixture'], (seeded, before)
    assert_fixture_delivery(before, seeded, 'PENDING')
    generation = before['fixture']['generation']
    before_settings = settings_sha256(generation)
    f04_upgrade_data.seed(generation, before['fixture']['subscription'], date.fromisoformat(before['fixture']['target']))
    before_data = f04_upgrade_data.snapshot(generation, f04_upgrade_data.BASE_SCHEMA)
    reminder_days = sorted({row['offset'] for row in seeded['rows']})
    assert reminder_days == [1], seeded
    due = next(row for row in seeded['rows'] if row['target'] == before['fixture']['target'])
    pending_work = None
    if owner:
        # Switch from the fixture builder to the exact, unoptimized owner APK before 6 -> 7.
        # The app is stopped while the test reads its data. ADB root is limited to this emulator.
        assert adb('install', '-r', str(previous)).splitlines()[-1] == 'Success'
        assert installed_build() == before_install, 'Replacing the seed APK changed the baseline installation'
        assert_non_debuggable_install()
        adb('root')
        adb('wait-for-device')
        assert shell('id', '-u') == '0', 'The disposable emulator must provide ADB root'
        assert f04_upgrade_data.snapshot(generation, f04_upgrade_data.BASE_SCHEMA, rooted=True) == before_data
        assert settings_sha256(generation, rooted=True) == before_settings
        assert f04_upgrade_data.owner_delivery_state(generation, due['id']) == ('PENDING',)
        pending_work = f04_upgrade_data.persisted_work(before['fixture']['work'])
        assert pending_work == (REMINDER_WORKER, 0), f'Expected persisted ENQUEUED worker: {pending_work}'
    (REPORT / 'upgrade-before.json').write_text(json.dumps({
        'installed': before_install, 'fixture': before['fixture'], 'settings_sha256': before_settings,
        'certificate_sha256': previous_cert, 'reminder_time': before['time'], 'reminder_days': reminder_days,
        'room_schema': f04_upgrade_data.BASE_SCHEMA, 'room_data': before_data,
        'non_debuggable_baseline': owner, 'persisted_work': pending_work,
    }, indent=2), encoding='utf-8')

    # Finish the old task so the upgraded launcher opens the list with the saved fixture.
    shell('am', 'force-stop', PACKAGE)
    options = ('-r',) if owner else ('-r', '-t')
    assert adb('install', *options, str(candidate)).splitlines()[-1] == 'Success'
    after_install = installed_build()
    assert after_install and (after_install['version_code'], after_install['version_name']) == UPGRADE_TO, after_install
    assert after_install['first_install_time'] == before_install['first_install_time'], (before_install, after_install)
    assert installed_build(NAMESPACE) == main_app, 'Primary package changed while upgrading the isolated app'
    if owner:
        assert_non_debuggable_install()
        assert f04_upgrade_data.persisted_work(before['fixture']['work']) == pending_work
    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    start()
    xml = until('Saved subscription is shown by the upgraded app', ui_xml, lambda value: any(
        node.get('package') == PACKAGE and 'F04 Test Service' in (node.get('text', '') + node.get('content-desc', ''))
        for node in ET.fromstring(value).iter('node')))
    (REPORT / 'upgrade-subscription.xml').write_text(xml, encoding='utf-8')
    (REPORT / 'upgrade-subscription.png').write_bytes(subprocess.check_output(['adb', 'exec-out', 'screencap', '-p']))
    notification_tag = f"reminder:v1:{generation}:{before['fixture']['subscription']}"
    cold_notification = False
    if owner:
        until('Owner APK displayed the persisted reminder', lambda: shell('cmd', 'notification', 'list'),
              lambda state: notification_tag in state, timeout=45)
        until('Owner APK acknowledged the original ledger row',
              lambda: f04_upgrade_data.owner_delivery_state(generation, due['id']),
              lambda state: state == ('DELIVERED',), timeout=45)
        # A force-stop for the database snapshot clears live notifications. Open the real
        # notification while it is still published, after killing the now-background process.
        kill_owner_background_process()
        assert notification_tag in shell('cmd', 'notification', 'list')
        open_notification_details(require_cold=True)
        cold_notification = True
    else:
        after = probe()
        assert after['fixture'] == before['fixture'], (before, after)
        assert after['currentTarget'] == before['currentTarget'] and after['time'] == before['time'], (before, after)
        assert any(row['id'] == due['id'] for row in after['rows']), 'Persisted reminder ledger row disappeared during upgrade'
        probe('kick')
        reminder_after = until('Persisted reminder remains deliverable', probe, lambda value: any(
            row['id'] == due['id'] and row['state'] == 'DELIVERED' for row in value['rows'])
            and len(value['notifications']) == 1, timeout=45)
        assert_fixture_delivery(reminder_after, seeded, 'DELIVERED')
        assert reminder_after['notifications'][0]['tag'] == notification_tag
    assert settings_sha256(generation, rooted=owner) == before_settings, 'Persisted reminder preferences changed during upgrade'
    assert shell('logcat', '-b', 'events', '-d', '-s', 'am_anr').count(PACKAGE) == previous_anrs, 'Application ANR during upgrade'
    after_data = f04_upgrade_data.snapshot(generation, f04_upgrade_data.TARGET_SCHEMA, rooted=owner)
    assert after_data == before_data, 'Persisted subscriptions, appearance or asset changed during upgrade'
    (REPORT / 'upgrade-after.json').write_text(json.dumps({
        'installed': after_install, 'room_schema': f04_upgrade_data.TARGET_SCHEMA, 'room_data': after_data,
        'settings_sha256': before_settings, 'delivered_reminder_id': due['id'],
        'preserved_work_before_launch': pending_work,
    }, indent=2), encoding='utf-8')
    return {'from': before_install, 'to': after_install, 'certificate_sha256': candidate_cert,
            'baseline_apk_sha256': sha256(previous.read_bytes()).hexdigest(),
            'candidate_apk_sha256': sha256(candidate.read_bytes()).hexdigest(),
            'fixture': before['fixture'], 'settings_sha256': before_settings, 'subscription_visible': True,
            'reminder_time': before['time'], 'reminder_days': reminder_days, 'coexisting_primary_app': main_app,
            'owner_apk_non_debuggable': owner,
            'persisted_work_class': pending_work[0] if pending_work else None,
            'cold_notification_details': cold_notification,
            'room_schemas': [f04_upgrade_data.BASE_SCHEMA, f04_upgrade_data.TARGET_SCHEMA],
            'preserved_subscription_ids': [row['id'] for row in after_data['subscriptions']],
            'preserved_image_sha256': after_data['assets'][0]['sha256'], 'delivered_reminder_id': due['id']}


def recover(before, kick=True):
    state = probe()
    assert state['fixture'] == before['fixture'], (before, state)
    old_id = before['fixture']['work']
    assert any(w['id'] == old_id for w in state['work']), state
    if kick:
        probe('kick')
    due = next(row for row in before['rows'] if row['target'] == before['fixture']['target'])
    state = until('Native publish and durable acknowledgment', probe,
                  lambda s: any(r['id'] == due['id'] and r['state'] == 'DELIVERED' for r in s['rows'])
                  and len(s['notifications']) == 1, timeout=45)
    assert_fixture_delivery(state, before, 'DELIVERED')
    expected = f"reminder:v1:{state['fixture']['generation']}:{state['fixture']['subscription']}"
    notification = state['notifications'][0]
    assert notification['tag'] == expected and notification['title'] == 'Скоро продление: F04 Test Service', state
    day = date.fromisoformat(due['target']).strftime('%d.%m.%y')
    assert notification['text'] == f'Сегодня ожидается платёж 399,00 RUB · {day}', state
    state = until('Prior reconciliation completed', probe,
                  lambda s: not any(work['control'] and work['state'] in ('RUNNING', 'ENQUEUED', 'BLOCKED')
                                    for work in s['work']))
    previous_controls = control_ids(state)
    probe('kick')
    repeated = until('Repeat reconciliation completed', probe,
                     lambda s: completed_control_since(previous_controls, s))
    assert_fixture_delivery(repeated, before, 'DELIVERED')
    assert {row['id'] for row in state['rows']} == {row['id'] for row in repeated['rows']}, repeated
    assert repeated['notifications'] == [notification], repeated
    return repeated


def kill_cached():
    old = shell('pidof', PACKAGE, check=False)
    assert old, 'No process to terminate'
    packages = shell('pm', 'list', 'packages', '-U', '--user', '0', PACKAGE)
    uid = re.search(rf'^package:{re.escape(PACKAGE)} uid:(\d+)$', packages, re.M)
    assert uid, packages
    # The ordered debug broadcast may have returned before AMS has made the UID cached.
    # A kill issued during Receiver/Service priority leaves the process running.
    until('Android reports the test UID cached', lambda: shell('am', 'get-uid-state', uid[1]),
          lambda state: re.fullmatch(r'\d+ \(CACHED_[A-Z_]+\)', state) is not None)
    assert shell('pidof', PACKAGE, check=False) == old
    shell('am', 'kill', '--user', '0', PACKAGE)
    until('Cached process actually terminated', lambda: shell('pidof', PACKAGE, check=False), lambda x: not x)
    assert 'stopped=true' not in shell('dumpsys', 'package', PACKAGE)
    return old


def kill_owner_background_process(package=PACKAGE):
    assert shell('getprop', 'ro.kernel.qemu') == '1'
    assert package in (PACKAGE, NAMESPACE)
    assert shell('id', '-u') == '0'
    shell('input', 'keyevent', 'KEYCODE_HOME')

    def app_in_foreground():
        activities = shell('dumpsys', 'activity', 'activities')
        return any(f'{package}/' in line and ('topResumedActivity' in line or 'mResumedActivity' in line)
                   for line in activities.splitlines())

    until('Android moved the owner app to the background', app_in_foreground, lambda current: not current)
    pid = shell('pidof', package)
    assert re.fullmatch(r'[1-9]\d*', pid), f'Expected one owner process, got {pid!r}'
    assert shell('cat', f'/proc/{pid}/cmdline').rstrip('\x00') == package
    # LAST_ACTIVITY is background, but Android may retain it through am kill.
    shell('kill', '-KILL', pid)
    until('Owner process terminated', lambda: shell('pidof', package, check=False), lambda current: not current)
    assert 'stopped=true' not in shell('dumpsys', 'package', package)


def cold_launcher(package=PACKAGE):
    # The launcher path owns the process in both palettes after the install or upgrade.
    initial = shell('cmd', 'uimode', 'night').split(':', 1)[-1].strip()
    assert initial in ('auto', 'yes', 'no', 'custom_schedule', 'custom_bedtime'), initial
    launches = []
    try:
        for theme, night in (('light', 'no'), ('dark', 'yes')):
            shell('cmd', 'uimode', 'night', night)
            shell('am', 'force-stop', package)
            assert not shell('pidof', package, check=False)
            failures = package_failures(package)
            launch = start(package)
            assert re.search(r'^LaunchState: COLD$', launch, re.M), launch
            xml = until(f'{theme} cold launch renders the home screen', ui_xml, lambda value: home_xml(value, package))
            pid = shell('pidof', package)
            (REPORT / f'cold-launch-{theme}.xml').write_text(xml, encoding='utf-8')
            (REPORT / f'cold-launch-{theme}.png').write_bytes(subprocess.check_output(['adb', 'exec-out', 'screencap', '-p']))
            assert shell('pidof', package) == pid, launch
            assert not (package_failures(package) - failures), launch
            launches.append({'theme': theme, 'am_start': launch})
    finally:
        shell('cmd', 'uimode', 'night', initial, check=False)
    return {'launches': launches}


def activity_finished():
    before = fixture()
    after = recover(before)
    assert not any(PACKAGE in x and 'mResumedActivity' in x for x in shell('dumpsys', 'activity', 'activities').splitlines())
    return {'work': before['fixture']['work'], 'covered': sum(r['state'] == 'DELIVERED' for r in after['rows'])}


def process_restart():
    before = fixture()
    old = kill_cached()
    after = probe()
    assert str(after['pid']) != old
    assert {r['id'] for r in after['rows']} == {r['id'] for r in before['rows']}
    recover(before)
    # Actual cold process launch via a SystemUI notification click, not Activity recreation.
    until('Workers completed', probe, lambda s: not any(w['state'] == 'RUNNING' for w in s['work']))
    kill_cached()
    open_notification_details()
    return {'old_pid': old, 'new_pid': after['pid'], 'cold_pending_intent': 'PASS'}


def open_notification_details(*, require_cold=False, package=PACKAGE, service='F04 Test Service', evidence_prefix=''):
    shell('cmd', 'statusbar', 'expand-notifications')
    xml = until('Native notification visible in SystemUI', ui_xml, lambda x: service in x)
    (REPORT / f'{evidence_prefix}cold-notification.xml').write_text(xml, encoding='utf-8')
    node = next(n for n in ET.fromstring(xml).iter('node') if service in n.get('text', ''))
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.attrib['bounds']))
    if require_cold:
        assert not shell('pidof', package, check=False), 'Owner process restarted before tapping the notification'
    shell('input', 'tap', str((x1+x2)//2), str((y1+y2)//2))
    xml = until('Cold PendingIntent opens details', ui_xml,
                lambda x: all(any(n.get('package') == package and n.get('text') == text
                                  for n in ET.fromstring(x).iter('node'))
                              for text in (service, 'Редактировать')))
    (REPORT / f'{evidence_prefix}cold-details.xml').write_text(xml, encoding='utf-8')
    (REPORT / f'{evidence_prefix}cold-details.png').write_bytes(subprocess.check_output(['adb', 'exec-out', 'screencap', '-p']))
    shell('input', 'keyevent', 'KEYCODE_BACK')
    until('Back returns to subscriptions', ui_xml, lambda x: home_xml(x, package) and 'Редактировать' not in x)


def reboot_device():
    boot_id = shell('cat', '/proc/sys/kernel/random/boot_id')
    adb('reboot')
    adb('wait-for-device', timeout=150)
    until('Real guest reboot completes', lambda: shell('getprop', 'sys.boot_completed'), lambda x: x == '1', timeout=180)
    assert boot_id != shell('cat', '/proc/sys/kernel/random/boot_id'), 'No genuine reboot'
    shell('input', 'keyevent', 'KEYCODE_WAKEUP'); shell('wm', 'dismiss-keyguard')
    # sys.boot_completed alone is not proof that credential-encrypted app data is available.
    return until('User credential storage unlocked after reboot',
                 lambda: shell('am', 'get-started-user-state', '0'),
                 lambda x: 'RUNNING_UNLOCKED' in x, timeout=90)


def reboot():
    before = fixture()
    user_state = reboot_device()
    persisted = until('Saved fixture readable after unlock',
                      lambda: shell('run-as', PACKAGE, 'cat', 'files/f04-system-fixture.json', check=False),
                      lambda x: before['fixture']['work'] in x, timeout=30)
    assert json.loads(persisted) == before['fixture']
    jobs = until('WorkManager restores native jobs after boot', lambda: shell('dumpsys', 'jobscheduler', PACKAGE),
                 lambda x: f'{PACKAGE}/androidx.work.impl.background.systemjob.SystemJobService' in x)
    (REPORT / 'reboot-jobs.txt').write_text(jobs, encoding='utf-8')
    after = recover(before)
    return {'same_work': before['fixture']['work'], 'covered': sum(r['state'] == 'DELIVERED' for r in after['rows']),
            'real_reboot': True, 'user_state': user_state, 'native_jobs_restored': True}


def owner_reboot(upgrade):
    user_state = reboot_device()
    assert_non_debuggable_install()
    assert installed_build() == upgrade['to']
    start()
    xml = until('Subscription remains visible after reboot', ui_xml,
                lambda value: home_xml(value) and 'F04 Test Service' in value)
    (REPORT / 'owner-reboot.xml').write_text(xml, encoding='utf-8')
    adb('root')
    adb('wait-for-device')
    generation = upgrade['fixture']['generation']
    assert settings_sha256(generation, rooted=True) == upgrade['settings_sha256']
    assert f04_upgrade_data.owner_delivery_state(generation, upgrade['delivered_reminder_id']) == ('DELIVERED',)
    return {'real_reboot': True, 'user_state': user_state, 'persisted_preferences_and_ledger': True}


def package_failures(package=PACKAGE):
    events = shell('logcat', '-b', 'events', '-d', '-s', 'am_crash', 'am_anr')
    return {line for line in events.splitlines() if ',' + package + ',' in line}


def run_owner_scenarios(upgrade, previous_failures):
    record_scenario('owner_cold_launcher', cold_launcher)
    before_reboot = package_failures() - previous_failures
    record_scenario('owner_real_reboot', lambda: owner_reboot(upgrade))

    def assert_no_app_failures():
        failures = before_reboot | (package_failures() - previous_failures)
        assert not failures, sorted(failures)
        return {'application_crash_or_anr_events': 0}

    record_scenario('owner_runtime_errors', assert_no_app_failures)



def force_stop():
    before = fixture()
    shell('am', 'force-stop', PACKAGE)
    assert 'stopped=true' in shell('dumpsys', 'package', PACKAGE)
    # No expectation of background execution while stopped. Resume only through launcher.
    start()
    until('Allowed launch renders saved subscription', ui_xml, lambda value: home_xml(value) and 'F04 Test Service' in value)
    after = recover(before, kick=False)
    return {'restored_after_allowed_launch': True, 'covered': sum(r['state'] == 'DELIVERED' for r in after['rows'])}


def doze():
    before = fixture()
    try:
        shell('dumpsys', 'battery', 'unplug')
        shell('input', 'keyevent', 'KEYCODE_SLEEP')
        response = shell('dumpsys', 'deviceidle', 'force-idle')
        idle = shell('dumpsys', 'deviceidle')
        assert 'mState=IDLE' in idle, (response, idle)
        jobs = shell('dumpsys', 'jobscheduler')
        (REPORT / 'doze-jobs.txt').write_text(jobs, encoding='utf-8')
        assert PACKAGE in jobs, 'No persisted OS job in Doze'
    finally:
        shell('dumpsys', 'deviceidle', 'unforce', check=False)
        shell('dumpsys', 'battery', 'reset', check=False)
        shell('input', 'keyevent', 'KEYCODE_WAKEUP')
        shell('wm', 'dismiss-keyguard')
    after = recover(before)
    return {'deep_idle': True, 'covered': sum(r['state'] == 'DELIVERED' for r in after['rows']), 'one_current_notification': True}


def timezone_receiver():
    initial = shell('getprop', 'persist.sys.timezone')
    automatic = shell('settings', 'get', 'global', 'auto_time_zone')
    visited = []
    try:
        shell('settings', 'put', 'global', 'auto_time_zone', '0')
        # Compare rescheduling across offsets on the same local date, leaving midnight to TIME_SET.
        zones = ('Europe/Amsterdam', 'Asia/Yekaterinburg', 'America/New_York',
                 'America/Los_Angeles', 'Asia/Tokyo', 'Pacific/Auckland')
        instant = int(shell('date', '+%s'))
        local = {zone: datetime.fromtimestamp(instant, ZoneInfo(zone)) for zone in zones}
        initial_zone, alternate_zone = next((first, second) for first in zones for second in zones
                                             if first != second and local[first].date() == local[second].date()
                                             and all(0 < local[zone].hour < 23 for zone in (first, second)))
        shell('cmd', 'alarm', 'set-timezone', initial_zone)
        until('Fixture timezone observed', lambda: shell('getprop', 'persist.sys.timezone'), lambda x: x == initial_zone)
        before = fixture()
        recover(before)
        for zone in (alternate_zone, initial_zone, alternate_zone):
            old_controls = control_ids(probe())
            response = shell('cmd', 'alarm', 'set-timezone', zone)
            assert 'SecurityException' not in response and 'Unknown command' not in response, response
            until('System timezone changed', lambda: shell('getprop', 'persist.sys.timezone'), lambda x: x == zone)
            state = until('Receiver reconciliation observed', probe,
                          lambda x: x['zone'] == zone and completed_control_since(old_controls, x))
            assert state['currentTarget'] == before['fixture']['target']
            assert state['time'] == before['time']
            assert_fixture_delivery(state, before, 'DELIVERED')
            assert len(state['notifications']) <= 1, state
            assert not any(w['delivery'] and w['state'] in ('ENQUEUED', 'RUNNING', 'BLOCKED') for w in state['work']), state
            visited.append(zone)
    finally:
        shell('cmd', 'alarm', 'set-timezone', initial, check=False)
        if automatic == 'null':
            shell('settings', 'delete', 'global', 'auto_time_zone', check=False)
        else:
            shell('settings', 'put', 'global', 'auto_time_zone', automatic, check=False)
    return {'zones': visited, 'same_target_date': True, 'no_second_processing': True}


class NotRun(Exception):
    """Only explicit missing system capability, never an application assertion failure."""


def set_clock(iso):
    epoch = int(datetime.fromisoformat(iso).replace(tzinfo=ZoneInfo('Europe/Amsterdam')).timestamp())
    set_emulator_epoch(epoch)


def set_emulator_epoch(epoch):
    assert shell('getprop', 'ro.kernel.qemu') == '1'
    result = shell('cmd', 'alarm', 'set-time', str(epoch * 1000), check=False, include_stderr=True)
    if ('securityexception' in result.lower() or 'permission denial' in result.lower()
            or 'unknown command' in result.lower()):
        raise NotRun('Emulator shell cannot set wall clock: ' + result)
    until('Actual wall clock moved', lambda: int(shell('date', '+%s')),
          lambda x: abs(x - epoch) < 20)


def wall_clock_receiver():
    automatic = shell('settings', 'get', 'global', 'auto_time')
    automatic_zone = shell('settings', 'get', 'global', 'auto_time_zone')
    initial_zone = shell('getprop', 'persist.sys.timezone')
    try:
        shell('settings', 'put', 'global', 'auto_time', '0')
        shell('settings', 'put', 'global', 'auto_time_zone', '0')
        shell('cmd', 'alarm', 'set-timezone', 'Europe/Amsterdam')
        set_clock('2028-01-01T00:00:00')
        before = fixture()
        assert before['currentTarget'] == '2028-01-01'
        old_controls = control_ids(before)
        set_clock('2027-12-31T08:55:00')
        pre_midnight = until('Clock rollback schedules the pending renewal', probe,
                            lambda state: completed_control_since(old_controls, state)
                            and any(w['delivery'] and w['state'] == 'ENQUEUED' for w in state['work']))
        assert_fixture_delivery(pre_midnight, before, 'PENDING')
        assert not pre_midnight['notifications'], pre_midnight
        set_clock('2028-01-01T00:00:10')
        recover(before, kick=False)  # TIME_SET receiver must request real reconciliation.
        set_clock('2027-12-31T23:56:00')
        after = until('Clock rollback cleans stale day copy', probe,
                      lambda x: not x['notifications'] and all(r['state'] == 'DELIVERED' for r in x['rows']))
        assert_fixture_delivery(after, before, 'DELIVERED')
        set_clock('2028-01-02T00:00:10')
        after = until('Expired renewal has no delivery work in the scheduling window', probe,
                      lambda x: not x['notifications'] and not any(w['delivery'] and w['state'] in ('ENQUEUED', 'RUNNING', 'BLOCKED') for w in x['work']))
        assert_fixture_delivery(after, before, 'DELIVERED')
        assert sum(w['state'] in ('ENQUEUED', 'RUNNING', 'BLOCKED') for w in after['work']) <= 2
        return {'local_midnight': True, 'year_rollover': True, 'rollback_no_duplicate': True, 'expired_target': True}
    finally:
        # Host UTC is unaffected by guest changes; restore wall clock and original automatic settings.
        shell('cmd', 'alarm', 'set-time', str(int(time.time()*1000)), check=False)
        shell('cmd', 'alarm', 'set-timezone', initial_zone, check=False)
        for key, value in [('auto_time', automatic), ('auto_time_zone', automatic_zone)]:
            if value == 'null':
                shell('settings', 'delete', 'global', key, check=False)
            else:
                shell('settings', 'put', 'global', key, value, check=False)


def record_scenario(name, test):
    try:
        result = {'scenario': name, 'status': 'PASS', 'evidence': test()}
    except NotRun as error:
        result = {'scenario': name, 'status': 'NOT RUN', 'reason': str(error)}
    except Exception as error:
        result = {'scenario': name, 'status': 'FAIL', 'error': str(error)}
        try:
            platform = adb('logcat', '-d', '-t', '300', '-s', 'ActivityManager', 'BroadcastQueue', 'AndroidRuntime', 'ReminderWorker')
            (REPORT / f'{name}-logcat.txt').write_text(platform, encoding='utf-8')
            (REPORT / f'{name}-anrs.txt').write_text(shell('logcat', '-b', 'events', '-d', '-s', 'am_anr'), encoding='utf-8')
            print('SYSTEM_DIAGNOSTICS ' + name + '\n' + '\n'.join(platform.splitlines()[-35:]), flush=True)
        except Exception as diagnostic_error:
            result['diagnostic_error'] = str(diagnostic_error)
    RESULTS.append(result)
    print(json.dumps(result, ensure_ascii=False), flush=True)
    (REPORT / 'results.json').write_text(json.dumps(RESULTS, ensure_ascii=False, indent=2), encoding='utf-8')


def main():
    assert shell('getprop', 'ro.kernel.qemu') == '1', 'Refusing to run on a physical device'
    assert PACKAGE == 'com.glebskorobogatov.subscriptiontracker.f04test'
    apk = Path(os.environ.get('F04_CANDIDATE_APK', 'app/build/outputs/apk/debug/app-debug.apk'))
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    assert sdk, 'Missing Android SDK for APK identity check'
    tools = Path(sdk) / 'build-tools/35.0.0'
    apk_version(apk, tools)
    upgraded = False
    owner_upgrade = os.environ.get('F04_OWNER_UPGRADE') == 'true'
    previous = os.environ.get('F04_UPGRADE_BASELINE_APK')
    previous_failures = package_failures() if owner_upgrade else set()
    seed_apk = Path(os.environ['F04_UPGRADE_SEED_APK']) if owner_upgrade else None
    if previous:
        primary = os.environ['F04_MAIN_DEBUG_APK']
        assert primary, 'Missing primary Debug APK for coexistence'
        record_scenario('package_upgrade', lambda: package_upgrade(Path(previous), apk, tools, Path(primary), seed_apk=seed_apk))
        upgraded = RESULTS[-1]['status'] == 'PASS'
    if owner_upgrade:
        assert upgraded, 'Owner APK upgrade did not pass; inspect results.json'
        run_owner_scenarios(RESULTS[-1]['evidence'], previous_failures)
        assert all(r['status'] == 'PASS' for r in RESULTS), 'Owner APK checks failed; inspect results.json'
        return
    if not upgraded:
        adb('install', '-r', '-t', str(apk))
    for name, test in [('cold_launcher', cold_launcher), ('finished_activity', activity_finished), ('process_and_cold_intent', process_restart),
                       ('real_reboot', reboot), ('force_stop_resume', force_stop), ('doze_recovery', doze), ('timezone_receiver', timezone_receiver), ('wall_clock_receiver', wall_clock_receiver)]:
        record_scenario(name, test)
    allowed = ('PASS',) if previous else ('PASS', 'NOT RUN')
    assert all(r['status'] in allowed for r in RESULTS), 'System scenarios failed or were not run; inspect results.json'


if __name__ == '__main__':
    main()
