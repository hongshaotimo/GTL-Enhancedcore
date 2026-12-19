"""Identify and replace exactly one Enhancedcore provider, retaining a rollback copy."""
from __future__ import annotations

import argparse
import hashlib
import os
import re
import shutil
import tomllib
import zipfile
from datetime import datetime
from pathlib import Path

CORE = "gtl_enhancedcore"


def require(condition: bool, message: str) -> None:
    if not condition:
        raise RuntimeError(message)


def digest(path: Path) -> str:
    with path.open("rb") as fp:
        return hashlib.file_digest(fp, "sha256").hexdigest()


def is_provider(path: Path, *, release: bool = False) -> bool:
    require(path.is_file() and not path.is_symlink() and path.resolve() == path.absolute(),
            f"Not an ordinary JAR: {path}")
    with zipfile.ZipFile(path) as jar:
        name = "META-INF/mods.toml"
        if name not in jar.namelist():
            return False
        require(jar.namelist().count(name) == 1, f"Ambiguous metadata in {path.name}")
        data = jar.read(name).decode("utf-8-sig")
    try:
        mods = tomllib.loads(data).get("mods", [])
    except tomllib.TOMLDecodeError as error:
        # Some third-party Forge files contain nonstandard TOML. An unknown jar
        # that might bind our ID must not be silently treated as a non-provider.
        if CORE not in data and not release and "\\u" not in data and "\\U" not in data:
            return False
        raise RuntimeError(f"Cannot identify the owner of {path.name}: {error}") from error
    if not any(mod.get("modId") == CORE for mod in mods):
        return False
    require(len(mods) == 1, f"Refusing to replace a shared or duplicated mod declaration: {path.name}")
    if release:
        version = mods[0].get("version")
        require(version and path.name == f"GTL-Enhancedcore-{version}.jar", f"Wrong release name: {path.name}")
    return True


def installed(mods: Path) -> Path | None:
    found = []
    for jar in mods.iterdir():
        if jar.suffix.casefold() != ".jar":
            continue
        if is_provider(jar):
            found.append(jar)
        elif re.match(r"^(GTL-Enhancedcore|GTL-SHcore|SHcore)-", jar.name, re.I):
            raise RuntimeError(f"Unexpected core-like jar: {jar.name}")
    require(len(found) <= 1, f"Multiple active Enhancedcore providers: {found}")
    return found[0] if found else None


def move(source: Path, target: Path) -> None:
    # Windows rename refuses a concurrently created destination; never use replace().
    require(not os.path.lexists(target), f"Destination already exists: {target}")
    source.rename(target)


def deploy(artifact: Path, mods: Path, backups: Path, *, apply: bool = False) -> None:
    require(mods.is_dir() and mods.absolute() == mods.resolve(), f"Invalid mods path: {mods}")
    require(is_provider(artifact, release=True), f"Not an Enhancedcore release: {artifact}")
    require(artifact.parent.resolve() != mods.resolve(), "Release cannot originate in mods")
    expected = digest(artifact)
    require(os.getenv("GTLE_FROZEN_SHA256", expected).lower() == expected, "Release SHA-256 changed")
    old = installed(mods)
    previous = digest(old) if old else ""
    require(os.getenv("GTLE_PREVIOUS_SHA256", previous).lower() == previous, "Previous provider SHA-256 changed")
    target = mods / artifact.name
    pending = mods / (artifact.name + ".pending")
    require((old == target or not os.path.lexists(target)) and not os.path.lexists(pending),
            "An unrelated destination or stale pending copy exists")
    print("Previous:", old.name if old else "none", previous)
    print("Release:", target.name, expected)
    if not apply:
        return
    require(os.name == "nt", "Automatic installation is supported on Windows only")
    require(backups.absolute() == backups.resolve() and backups.drive.lower() == mods.drive.lower(),
            "Rollback directory must be on the same drive and must not be redirected")
    backup = backups / ("deploy-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f"))
    backup.mkdir(parents=True, exist_ok=False)
    with artifact.open("rb") as src, pending.open("xb") as staged:
        shutil.copyfileobj(src, staged)
        staged.flush()
        os.fsync(staged.fileno())
    require(digest(pending) == expected, "Staged copy SHA-256 mismatch")
    require(installed(mods) == old and (not old or digest(old) == previous),
            "Installed set changed while staging; no active file replaced")
    saved = active = False
    try:
        if old:
            move(old, backup / old.name)
            saved = True
            require(digest(backup / old.name) == previous, "Backup SHA-256 mismatch")
        move(pending, target)
        active = True
        require(installed(mods) == target and digest(target) == expected, "New provider verification failed")
    except BaseException:
        if active:
            require(digest(target) == expected, "New provider changed externally; restore manually from " + str(backup))
            move(target, backup / ("unverified-" + artifact.name))
        if saved:
            move(backup / old.name, old)
            require(digest(old) == previous, "Rollback SHA-256 mismatch")
        raise
    print("Installed:", target, "Previous provider retained in:", backup)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("artifact", type=Path)
    parser.add_argument("mods", type=Path)
    parser.add_argument("--apply", action="store_true")
    opts = parser.parse_args()
    deploy(opts.artifact, opts.mods, Path(__file__).resolve().parents[1] / ".codex-backups", apply=opts.apply)

