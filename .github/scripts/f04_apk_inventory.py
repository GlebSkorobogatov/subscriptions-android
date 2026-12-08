#!/usr/bin/env python3
"""Compare the contents of the unsigned baseline and optimized f04Owner APKs."""

import argparse
import hashlib
import json
import re
import struct
import zipfile
from collections import defaultdict
from pathlib import Path


ROOM_ASSETS = "assets/com.glebskorobogatov.subscriptiontracker.data.room.TrackerDatabase/"
DEBUG_MARKERS = (
    b"ReminderSystemProbeReceiver",
    b"IsolatedMainActivity",
    b"StorageFailureTestActivity",
    b"LargeFontReviewActivity",
    b"DesignReviewGallery",
    b"TrackerDesignPreviews",
    b"Landroidx/test/runner/AndroidJUnitRunner;",
)


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def inventory(path):
    groups = defaultdict(lambda: {"entries": 0, "raw_bytes": 0, "zip_bytes": 0})
    dex = {}
    assets = {}
    native_libs = {}
    raster_images = defaultdict(list)
    with zipfile.ZipFile(path) as apk:
        invalid_entry = apk.testzip()
        if invalid_entry is not None:
            raise ValueError(f"{path.name} has an invalid ZIP entry: {invalid_entry}")
        manifest = apk.read("AndroidManifest.xml")
        check_debug_markers(path, "AndroidManifest.xml", manifest)
        for entry in apk.infolist():
            name = entry.filename
            if re.fullmatch(r"classes\d*\.dex", name):
                group = "dex"
                data = apk.read(entry)
                if not data.startswith(b"dex\n"):
                    raise ValueError(f"{path.name} has an invalid DEX header: {name}")
                check_debug_markers(path, name, data)
                dex[name] = {
                    "raw_bytes": entry.file_size,
                    "zip_bytes": entry.compress_size,
                    # The standard DEX header stores method_ids_size and class_defs_size here.
                    "method_ids": struct.unpack_from("<I", data, 88)[0],
                    "class_definitions": struct.unpack_from("<I", data, 96)[0],
                }
            elif name == "resources.arsc" or name.startswith("res/"):
                group = "resources"
                if Path(name).suffix.lower() in {".png", ".webp", ".jpg", ".jpeg", ".gif"}:
                    raster_images[sha256(apk.read(entry))].append(name)
            elif name.startswith("assets/"):
                group = "art_profiles" if name.startswith("assets/dexopt/") else "assets"
                assets[name] = {"bytes": entry.file_size, "sha256": sha256(apk.read(entry))}
            elif name.startswith("lib/"):
                group = "native_libs"
                native_libs[name] = {"bytes": entry.file_size, "sha256": sha256(apk.read(entry))}
            else:
                group = "other"
            groups[group]["entries"] += 1
            groups[group]["raw_bytes"] += entry.file_size
            groups[group]["zip_bytes"] += entry.compress_size
        if not dex:
            raise ValueError(f"{path.name} has no DEX entries")

    size = path.stat().st_size
    return {
        "sha256": sha256(path.read_bytes()),
        "apk_bytes": size,
        "apk_mb_decimal": size / 1_000_000,
        "zip_contents": groups,
        "dex": dex,
        "assets": assets,
        "native_libs": native_libs,
        "raster_entries": sum(len(names) for names in raster_images.values()),
        "byte_identical_raster_groups": [names for names in raster_images.values() if len(names) > 1],
        "debug_component_markers": [],
    }


def check_debug_markers(path, entry, data):
    for marker in DEBUG_MARKERS:
        if marker in data or marker.decode().encode("utf-16le") in data:
            raise ValueError(f"{path.name} contains debug marker {marker.decode()} in {entry}")


def room_snapshots(assets):
    return {
        name: metadata for name, metadata in assets.items()
        if name.startswith(ROOM_ASSETS) and name.endswith(".json")
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path)
    parser.add_argument("optimized", type=Path)
    args = parser.parse_args()
    try:
        baseline = inventory(args.baseline)
        optimized = inventory(args.optimized)
        snapshots = room_snapshots(baseline["assets"])
        if not snapshots or snapshots != room_snapshots(optimized["assets"]):
            raise ValueError("Room schema snapshots are absent or differ between APKs")
    except (OSError, ValueError, KeyError, struct.error, zipfile.BadZipFile) as error:
        parser.exit(1, f"{error}\n")

    reduction = baseline["apk_bytes"] - optimized["apk_bytes"]
    report = {
        "baseline": baseline,
        "optimized": optimized,
        "apk_reduction_bytes": reduction,
        "apk_reduction_mb_decimal": reduction / 1_000_000,
        "apk_reduction_percent": 100 * reduction / baseline["apk_bytes"],
        "identical_room_snapshots": len(snapshots),
    }
    print(json.dumps(report, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
