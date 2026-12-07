"""Synthetic v5 Room fixture and v6 verification for the disposable F-04 emulator."""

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
BASE_SCHEMA = 5
TARGET_SCHEMA = 6
SUBSCRIPTION_COLUMNS = '''id, name, accountLabel, priceMinor, intervalUnit, intervalCount, state,
anchorYear, anchorMonth, anchorDay, currentPeriodStartOverride, currentPeriodEnd,
cancelledAccessEndExclusive, frozenCancelledPeriodStart, logoAssetId, catalogLogoId,
createdAt, updatedAt, archivedAt'''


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
def copy_database(generation, *, stop=True, rooted=False):
    assert str(UUID(generation)) == generation
    assert shell('getprop', 'ro.kernel.qemu').strip() == b'1'
    if rooted:
        assert shell('id', '-u').strip() == b'0', 'Owner upgrade proof requires ADB root on the isolated emulator'
    if stop:
        shell('am', 'force-stop', PACKAGE)
    relative = f'databases/subscriptions-{generation}.db'
    with TemporaryDirectory(prefix='f04-room-') as scratch:
        local = Path(scratch) / 'subscriptions.db'
        local.write_bytes(open_app_file(relative, rooted))
        wal = relative + '-wal'
        if rooted:
            path = shlex.quote(f'/data/user/0/{PACKAGE}/{wal}')
            data = shell('sh', '-c', f'if test -f {path}; then cat {path}; fi')
        else:
            data = app_shell('cat', wal) if exists(wal) else b''
        if data:
            Path(str(local) + '-wal').write_bytes(data)
        yield relative, local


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
                    ('F04 Cancelled Service', 'CANCELLED', today + timedelta(days=14),
                     epoch_day(today + timedelta(days=14)), epoch_day(today - timedelta(days=14)), None),
                    ('F04 Archived Service', 'ARCHIVED', today - timedelta(days=4),
                     None, None, epoch_day(today - timedelta(days=5))),
                )
                for name, state, due, access_end, frozen_start, archived in records:
                    db.execute(f'INSERT INTO subscriptions ({SUBSCRIPTION_COLUMNS}) VALUES ({",".join("?" * 19)})',
                               (str(uuid4()), name, 'Synthetic account', 129900, 'MONTH', 1, state,
                                due.year, due.month, due.day, None, None, access_end, frozen_start,
                                None, 'generic-music', created, created, archived))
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
            assert sorted(row['state'] for row in subscriptions) == ['ACTIVE', 'ARCHIVED', 'CANCELLED']
            if expected_schema == TARGET_SCHEMA:
                assert db.execute('SELECT COUNT(*) FROM subscriptions WHERE manualPaymentDate IS NOT NULL').fetchone()[0] == 0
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
