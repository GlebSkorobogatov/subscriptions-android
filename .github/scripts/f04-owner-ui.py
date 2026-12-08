"""Exercise the installed optimized APK using Android accessibility and synthetic data."""

import json
import re
import runpy
import sqlite3
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from contextlib import closing
from datetime import datetime, timedelta
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory


import f04_upgrade_data

runtime = runpy.run_path(str(Path(__file__).with_name('reminders-system-regression.py')))
PACKAGE = runtime['PACKAGE']
REPORT = runtime['REPORT']
adb = runtime['adb']
shell = runtime['shell']
until = runtime['until']
ui_xml = runtime['ui_xml']


def area(node):
    return tuple(map(int, re.findall(r'\d+', node.get('bounds', ''))))


def point(bounds):
    x1, y1, x2, y2 = bounds
    return (x1 + x2) // 2, (y1 + y2) // 2


def locate(xml, label, *, action=False, contains=False, selected=False):
    root = ET.fromstring(xml)
    parents = {child: parent for parent in root.iter() for child in parent}
    for node in root.iter('node'):
        if node.get('package') != PACKAGE:
            continue
        values = (node.get('text', ''), node.get('content-desc', ''))
        if not (any(label in value for value in values) if contains else label in values):
            continue
        bounds = area(node)
        if len(bounds) != 4 or bounds[2] <= bounds[0] or bounds[3] <= bounds[1]:
            continue
        parent = node
        while parent is not None and parent.get('package') == PACKAGE:
            if selected and (parent.get('selected') == 'true' or parent.get('checked') == 'true'):
                return bounds
            if action and parent.get('clickable') == 'true' and parent.get('enabled') == 'true':
                return bounds
            if not action and not selected:
                return bounds
            parent = parents.get(parent)
    return None


def wait(label, **options):
    return until(label, ui_xml, lambda xml: locate(xml, label, **options), timeout=42)


def gesture(start_xy, end_xy, millis=330):
    shell('input', 'swipe', *(str(value) for value in (*start_xy, *end_xy, millis)))


def scroll(xml, *, up=False):
    root = ET.fromstring(xml)
    containers = [area(node) for node in root.iter('node') if node.get('package') == PACKAGE
                  and node.get('scrollable') == 'true']
    candidates = [b for b in containers if len(b) == 4 and b[3] - b[1] > 100 and b[2] - b[0] > 200]
    if candidates:
        x1, y1, x2, y2 = max(candidates, key=lambda b: (b[2] - b[0]) * (b[3] - b[1]))
    else:
        x1, y1, x2, y2 = area(next(node for node in root.iter('node') if node.get('package') == PACKAGE))
    width, height = x2 - x1, y2 - y1
    x = x1 + width // 8
    high, low = y1 + height // 4, y2 - height // 4
    gesture((x, high if up else low), (x, low if up else high))


def find(label, *, scroll_direction=None, **options):
    if scroll_direction is None:
        return locate(wait(label, **options), label, **options)
    for _ in range(10):
        xml = ui_xml()
        found = locate(xml, label, **options)
        if found:
            return found
        if PACKAGE in xml:
            scroll(xml, up=scroll_direction == 'up')
    raise AssertionError(f'Cannot find {label} while scrolling {scroll_direction}')


def tap(label, **options):
    x, y = point(find(label, action=True, **options))
    shell('input', 'tap', str(x), str(y))


def open_home():
    shell('am', 'force-stop', PACKAGE)
    runtime['start'](PACKAGE)
    wait('Добавить подписку', action=True)


def evidence(label):
    (REPORT / f'owner-ui-{label}.xml').write_text(ui_xml(), encoding='utf-8')
    (REPORT / f'owner-ui-{label}.png').write_bytes(adb_bytes('exec-out', 'screencap', '-p'))


def adb_bytes(*args):
    return subprocess.check_output(['adb', *args], timeout=35)


def input_text(field, text, *, replace=False):
    tap(field, scroll_direction='up' if replace else 'down')
    if replace:
        shell('input', 'keycombination', '113', '29')
    shell('input', 'text', text.replace(' ', '%s'))
    wait(text)
    ime = shell('dumpsys', 'input_method')
    if re.search(r'\b(?:mInputShown|mIsInputViewShown)=true\b', ime):
        shell('input', 'keyevent', 'KEYCODE_BACK')


def select_period(period):
    tap(period, scroll_direction='down')
    until(f'Selected period: {period}', ui_xml, lambda value: locate(value, period, selected=True))


def check_calendar_and_wheels():
    tap('Открыть календарь', scroll_direction='down')
    wait('Выбор даты в календаре')
    xml = ui_xml()
    selected_headings = [n.get('text') for n in ET.fromstring(xml).iter('node')
                         if re.fullmatch(r'\d{2}\.\d{2}\.\d{2}', n.get('text', ''))]
    assert selected_headings, 'Calendar did not display a selected date'
    tap('Выбрать')
    until('Calendar closes after confirmation', ui_xml, lambda xml: 'Выбор даты в календаре' not in xml)
    wheel = find('День', scroll_direction='up')
    x, y = point(wheel)
    distance = (wheel[3] - wheel[1]) // 4
    assert distance > 12, wheel
    gesture((x, y + distance), (x, y - distance), 410)
    def selected_date(xml):
        return next((node.get('text') for node in ET.fromstring(xml).iter('node')
                     if re.fullmatch(r'\d{2}\.\d{2}\.\d{2}', node.get('text', ''))), None)
    xml = until('Wheel changes the selected date', ui_xml,
                lambda xml: selected_date(xml) is not None and selected_date(xml) not in selected_headings)
    evidence('wheel')
    return selected_date(xml)


def attach_synthetic_photo():
    remote = '/sdcard/Pictures/r5-optimized-picker.png'
    shell('mkdir', '-p', '/sdcard/Pictures')
    with TemporaryDirectory() as temporary:
        image = Path(temporary) / 'r5-optimized-picker.png'
        image.write_bytes(f04_upgrade_data.fixture_png(package=PACKAGE))
        adb('push', str(image), remote)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', f'file://{remote}')
    until('Synthetic Photo Picker image is indexed',
          lambda: shell('content', 'query', '--uri', 'content://media/external/images/media', '--projection', '_display_name'),
          lambda value: image.name in value, timeout=30)
    tap('Изменить значок', scroll_direction='up')
    tap('Выбрать своё изображение')
    def picker_image(xml):
        for node in ET.fromstring(xml).iter('node'):
            if node.get('package') in (PACKAGE, 'com.android.systemui', 'android'):
                continue
            resource = node.get('resource-id', '').partition(':id/')[2]
            if image.name in (node.get('text'), node.get('content-desc')) or resource in (
                'icon_thumbnail', 'media_thumbnail', 'thumbnail', 'image_thumbnail', 'icon_thumbnail_small'
            ):
                bounds = area(node)
                if len(bounds) == 4 and bounds[2] > bounds[0] and bounds[3] > bounds[1]:
                    return bounds
        return None
    xml = until('Photo Picker presents the only synthetic image', ui_xml, picker_image)
    x, y = point(picker_image(xml))
    shell('input', 'tap', str(x), str(y))
    def returned_or_confirmed(xml):
        if locate(xml, 'Убрать оформление'):
            return True
        root = ET.fromstring(xml)
        parents = {child: parent for parent in root.iter() for child in parent}
        for node in root.iter('node'):
            if node.get('package') == PACKAGE or not re.fullmatch(r'(?:Добавить|Готово|Add|Done)(?:\s*\(1\))?', node.get('text', '')):
                continue
            while node is not None and node.get('package') != PACKAGE:
                if node.get('clickable') == 'true' and node.get('enabled') == 'true':
                    x, y = point(area(node))
                    shell('input', 'tap', str(x), str(y))
                    return True
                node = parents.get(node)
        return False
    until('Photo Picker returns or displays confirmation', ui_xml, returned_or_confirmed)
    wait('Убрать оформление')
    evidence('selected-photo')


def verify_editor():
    open_home()
    tap('Добавить подписку')
    wait('Добавление подписки')
    input_text('Название подписки', 'R5 Optimized Smoke')
    input_text('Стоимость', '149')
    periods = ('Неделя', 'Месяц', 'Квартал', 'Год', 'Другая')
    for period in periods:
        select_period(period)
    date = check_calendar_and_wheels()
    tap('Сохранить', scroll_direction='down')
    tap('R5 Optimized Smoke', scroll_direction='down', contains=True)
    wait('Редактировать')
    assert locate(ui_xml(), 'Другая', contains=True), 'Saved manual period is missing from details'
    evidence('created')
    tap('Редактировать')
    wait('Редактирование подписки')
    input_text('Название подписки', 'R5 Optimized Edited', replace=True)
    tap('Сохранить', scroll_direction='down')
    wait('R5 Optimized Edited', contains=True)
    evidence('edited')
    return {'periods_selected': periods, 'manual_date_after_wheel': date}


def verify_forecast():
    shell('input', 'keyevent', 'KEYCODE_BACK')
    wait('Подписки')
    tap('Финансы')
    wait('Ближайшие 30 дней')
    find('Прогноз по месяцам', scroll_direction='down')
    evidence('forecast')
    return {'forecast_summary': True, 'monthly_forecast': True}


def verify_cancel_and_restore():
    open_home()
    tap('R5 Optimized Edited', scroll_direction='down', contains=True)
    tap('Действия')
    tap('Отменить подписку')
    wait('Первый день без доступа')
    end = next(n.get('text') for n in ET.fromstring(ui_xml()).iter('node')
               if re.fullmatch(r'\d{2}\.\d{2}\.\d{2}', n.get('text', '')))
    tap('Подтвердить отмену')
    wait('Возобновить')
    evidence('cancelled')
    shell('input', 'keyevent', 'KEYCODE_BACK')
    tap('Настройки')
    tap('Архив', scroll_direction='down')
    assert not locate(ui_xml(), 'R5 Optimized Edited', contains=True), 'The cancellation was archived before its end date'
    auto = shell('settings', 'get', 'global', 'auto_time')
    try:
        shell('settings', 'put', 'global', 'auto_time', '0')
        zone = runtime['ZoneInfo'](shell('getprop', 'persist.sys.timezone'))
        target = datetime.strptime(end, '%d.%m.%y').replace(hour=13, tzinfo=zone) + timedelta(days=1)
        shell('cmd', 'alarm', 'set-time', str(int(target.timestamp() * 1000)))
        until('Guest time reaches the first day without access', lambda: int(shell('date', '+%s')),
              lambda epoch: abs(epoch - target.timestamp()) < 90)
        open_home()
        tap('Настройки')
        tap('Архив', scroll_direction='down')
        tap('R5 Optimized Edited', contains=True)
        wait('Восстановить')
        evidence('auto-archived')
    finally:
        shell('cmd', 'alarm', 'set-time', str(int(time.time() * 1000)))
        if auto == 'null':
            shell('settings', 'delete', 'global', 'auto_time')
        else:
            shell('settings', 'put', 'global', 'auto_time', auto)
    tap('Восстановить')
    tap('Сохранить')
    wait('Редактировать')
    evidence('restored')
    return {'cancelled': True, 'automatically_archived': True, 'restored': True}


def verify_photo():
    open_home()
    tap('R5 Optimized Edited', scroll_direction='down', contains=True)
    tap('Редактировать')
    attach_synthetic_photo()
    tap('Сохранить', scroll_direction='down')
    wait('Редактировать')
    shell('rm', '/sdcard/Pictures/r5-optimized-picker.png')
    tap('Редактировать')
    wait('Убрать оформление')
    evidence('persisted-photo')
    generation = json.loads((REPORT / 'upgrade-before.json').read_text(encoding='utf-8'))['fixture']['generation']
    with f04_upgrade_data.copy_database(generation, rooted=True, package=PACKAGE) as (_, local):
        with closing(sqlite3.connect(local)) as database:
            asset = database.execute('''
                SELECT a.relativePath, a.mimeType, a.sizeBytes, a.sha256 FROM subscriptions s
                JOIN assets a ON a.id = s.logoAssetId WHERE s.name = ?
            ''', ('R5 Optimized Edited',)).fetchone()
        assert asset, 'Image import did not link a private asset to the subscription'
        path, mime, size, expected_hash = asset
        assert re.fullmatch(rf'assets/{generation}/images/[0-9a-f-]+\.(?:png|jpg)', path), path
        data = f04_upgrade_data.open_app_file('files/' + path, rooted=True, package=PACKAGE)
        signatures = {'image/png': b'\x89PNG\r\n\x1a\n', 'image/jpeg': b'\xff\xd8\xff'}
        assert mime in signatures and data.startswith(signatures[mime]), mime
        assert len(data) == size and sha256(data).hexdigest() == expected_hash
    return {'picked': True, 'retained_after_original_removed': True, 'image_sha256': expected_hash}


def main(expected_version=runtime['UPGRADE_TO']):
    assert shell('getprop', 'ro.kernel.qemu') == '1', 'A disposable synthetic emulator is required'
    installed = runtime['installed_build'](PACKAGE)
    assert installed and (installed['version_code'], installed['version_name']) == expected_version, installed
    runtime['assert_non_debuggable_install'](PACKAGE)
    failures = runtime['package_failures'](PACKAGE)
    shell('wm', 'size', '720x1600')
    shell('wm', 'density', '240')
    results = []
    for name, test in [('editor', verify_editor), ('forecast', verify_forecast), ('lifecycle', verify_cancel_and_restore), ('photo_picker', verify_photo)]:
        try:
            result = {'scenario': name, 'status': 'PASS', 'evidence': test()}
        except Exception as error:
            evidence(name + '-failed')
            result = {'scenario': name, 'status': 'FAIL', 'error': str(error)}
        results.append(result)
        print(json.dumps(result, ensure_ascii=False), flush=True)
        (REPORT / 'owner-ui-results.json').write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')
        if result['status'] == 'FAIL':
            break
    shell('wm', 'size', 'reset')
    shell('wm', 'density', 'reset')
    assert not (runtime['package_failures'](PACKAGE) - failures), 'App crash or ANR during optimized UI checks'
    assert len(results) == 4 and all(result['status'] == 'PASS' for result in results)


if __name__ == '__main__':
    if len(sys.argv) == 1:
        main()
    elif len(sys.argv) == 4 and sys.argv[1] == '--primary-release':
        PACKAGE = runtime['NAMESPACE']
        main((int(sys.argv[2]), sys.argv[3]))
    else:
        raise SystemExit('Usage: f04-owner-ui.py [--primary-release VERSION_CODE VERSION_NAME]')
