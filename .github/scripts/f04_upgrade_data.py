"""Synthetic Room v6 fixture and verification for the disposable F-04 emulator."""

from contextlib import contextmanager, closing
from datetime import date, timedelta
from hashlib import sha256
from pathlib import Path
import shlex
import sqlite3
import struct
import subprocess
from tempfile import TemporaryDirectory
from uuid import UUID, uuid4
import zlib


PACKAGE = 'com.glebskorobogatov.subscriptiontracker.f04test'
BASE_SCHEMA = 6
TARGET_SCHEMA = 6
SUBSCRIPTION_COLUMNS = '''id, name, accountLabel, priceMinor, intervalUnit, intervalCount, state,
anchorYear, anchorMonth, anchorDay, currentPeriodStartOverride, currentPeriodEnd,
cancelledAccessEndExclusive, frozenCancelledPeriodStart, logoAssetId, catalogLogoId,
createdAt, updatedAt, archivedAt, manualPaymentDate'''


def shell(*args, data=None):
    # -T keeps binary SQLite and PNG bytes unchanged in both directions.
    return subprocess.run(['adb', 'shell', '-T', shlex.join(args)], input=data,
                          capture_output=True, check=True, timeout=40).stdout


def app_shell(*args, data=None):
    return shell('run-as', PACKAGE, *args, data=data)


def exists(path):
    return app_shell('sh', '-c', f'test -f {shlex.quote(path)} && echo yes || echo no').strip() == b'yes'


def put(path, data):
    app_shell('sh', '-c', f'cat > {shlex.quote(path)}', data=data)


def open_app_file(path, rooted):
    if rooted:
        return shell('cat', f'/data/user/0/{PACKAGE}/{path}')
    return app_shell('cat', path)


@contextmanager
def copy_sqlite_file(relative, *, stop=True, rooted=False):
    assert shell('getprop', 'ro.kernel.qemu').strip() == b'1'
    if rooted:
        assert shell('id', '-u').strip() == b'0', 'Owner upgrade proof requires ADB root on the isolated emulator'
    if stop:
        shell('am', 'force-stop', PACKAGE)
    with TemporaryDirectory(prefix='f04-room-') as scratch:
        local = Path(scratch) / Path(relative).name
        local.write_bytes(open_app_file(relative, rooted))
        wal = relative + '-wal'
        if rooted:
            path = shlex.quote(f'/data/user/0/{PACKAGE}/{wal}')
            data = shell('sh', '-c', f'if test -f {path}; then cat {path}; fi')
        else:
            data = app_shell('cat', wal) if exists(wal) else b''
        if data:
            Path(str(local) + '-wal').write_bytes(data)
        yield local


@contextmanager
def copy_database(generation, *, stop=True, rooted=False):
    assert str(UUID(generation)) == generation
    relative = f'databases/subscriptions-{generation}.db'
    with copy_sqlite_file(relative, stop=stop, rooted=rooted) as local:
        yield relative, local


def persisted_work(work_id):
    assert str(UUID(work_id)) == work_id
    with copy_sqlite_file('no_backup/androidx.work.workdb', rooted=True) as local:
        with closing(sqlite3.connect(local)) as db:
            return db.execute('SELECT worker_class_name, state FROM workspec WHERE id=?', (work_id,)).fetchone()


def fixture_png():
    def chunk(name, body):
        return (struct.pack('>I', len(body)) + name + body
                + struct.pack('>I', zlib.crc32(name + body)))

    return (b'\x89PNG\r\n\x1a\n'
            + chunk(b'IHDR', struct.pack('>IIBBBBB', 2, 2, 8, 2, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress(b'\x00\x18\x60\xcc\xcc\x60\x18' * 2))
            + chunk(b'IEND', b''))


def epoch_day(value):
    return (value - date(1970, 1, 1)).days


def seed(generation, active_id, today):
    """Append records to the already-created historical database, before APK update."""
    asset_id = str(uuid4())
    image = fixture_png()
    relative_image = f'assets/{generation}/images/{asset_id}.png'
    with copy_database(generation) as (relative, local):
        with closing(sqlite3.connect(local)) as db:
            assert db.execute('PRAGMA user_version').fetchone() == (BASE_SCHEMA,)
            assert db.execute('SELECT id, state FROM subscriptions').fetchall() == [(active_id, 'ACTIVE')]
            db.execute('PRAGMA foreign_keys=ON')
            created, = db.execute('SELECT createdAt FROM subscriptions WHERE id=?', (active_id,)).fetchone()
            with db:
                db.execute('INSERT INTO assets VALUES (?, ?, ?, ?, ?, ?)',
                           (asset_id, relative_image, 'image/png', len(image), sha256(image).hexdigest(), created))
                db.execute('UPDATE subscriptions SET logoAssetId=? WHERE id=?', (asset_id, active_id))
                records = (
                    ('F04 Cancelled Service', 'CANCELLED', 'MONTH', 1, today + timedelta(days=14),
                     epoch_day(today + timedelta(days=14)), epoch_day(today - timedelta(days=14)), None, None),
                    ('F04 Archived Service', 'ARCHIVED', 'MONTH', 1, today - timedelta(days=4),
                     None, None, epoch_day(today - timedelta(days=5)), None),
                    ('F04 Legacy Service', 'ACTIVE', 'DAY', 45, today + timedelta(days=20),
                     None, None, None, None),
                    ('F04 Manual Service', 'ACTIVE', 'DAY', 1, today + timedelta(days=180),
                     None, None, None, epoch_day(today + timedelta(days=180))),
                )
                for name, state, unit, count, due, access_end, frozen_start, archived, manual in records:
                    db.execute(f'INSERT INTO subscriptions ({SUBSCRIPTION_COLUMNS}) VALUES ({",".join("?" * 20)})',
                               (str(uuid4()), name, 'Synthetic account', 129900, unit, count, state,
                                due.year, due.month, due.day, None, None, access_end, frozen_start,
                                None, 'generic-music', created, created, archived, manual))
            assert db.execute('PRAGMA quick_check').fetchall() == [('ok',)]
            assert db.execute('PRAGMA foreign_key_check').fetchall() == []
            # Checkpoint the copied WAL before writing the single fixture file back.
            db.execute('PRAGMA wal_checkpoint(TRUNCATE)').fetchall()
        app_shell('mkdir', '-p', f'files/assets/{generation}/images')
        put(f'files/{relative_image}', image)
        put(relative, local.read_bytes())
        app_shell('rm', '-f', relative + '-wal', relative + '-shm')


def snapshot(generation, expected_schema, *, rooted=False):
    with copy_database(generation, rooted=rooted) as (_, local):
        with closing(sqlite3.connect(local)) as db:
            assert db.execute('PRAGMA user_version').fetchone() == (expected_schema,)
            assert db.execute('PRAGMA quick_check').fetchall() == [('ok',)]
            assert db.execute('PRAGMA foreign_key_check').fetchall() == []
            db.row_factory = sqlite3.Row
            subscriptions = [dict(row) for row in db.execute(
                f'SELECT {SUBSCRIPTION_COLUMNS} FROM subscriptions ORDER BY id')]
            assert sorted(row['state'] for row in subscriptions) == ['ACTIVE', 'ACTIVE', 'ACTIVE', 'ARCHIVED', 'CANCELLED']
            named = {row['name']: row for row in subscriptions}
            legacy = named['F04 Legacy Service']
            manual = named['F04 Manual Service']
            assert (legacy['intervalUnit'], legacy['intervalCount'], legacy['manualPaymentDate']) == ('DAY', 45, None)
            assert manual['manualPaymentDate'] == epoch_day(date(manual['anchorYear'], manual['anchorMonth'], manual['anchorDay']))
            assert sum(row['manualPaymentDate'] is not None for row in subscriptions) == 1
            assets = [dict(row) for row in db.execute('SELECT * FROM assets ORDER BY id')]
            assert len(assets) == 1 and assets[0]['id'] in [s['logoAssetId'] for s in subscriptions]
            assert assets[0]['relativePath'] == f"assets/{generation}/images/{UUID(assets[0]['id'])}.png"
            image = open_app_file('files/' + assets[0]['relativePath'], rooted)
            assert image == fixture_png()
            assert len(image) == assets[0]['sizeBytes'] and sha256(image).hexdigest() == assets[0]['sha256']
            return {'subscriptions': subscriptions, 'assets': assets}


def owner_delivery_state(generation, reminder_id):
    with copy_database(generation, stop=False, rooted=True) as (_, local):
        with closing(sqlite3.connect(local)) as db:
            return db.execute('SELECT state FROM notification_delivery_ledger WHERE id=?', (reminder_id,)).fetchone()
