"""Regression for the official deploy helper; only fresh private fixtures are modified."""
from __future__ import annotations

import os
from datetime import datetime
from pathlib import Path
from unittest import mock
import zipfile

import deploy_guard as guard


def make(path: Path, *, version="6.7.0", name=guard.CORE, second=False) -> Path:
    record = f'[[mods]]\nmodId = "{name}"\nversion = "{version}"\n'
    with zipfile.ZipFile(path, "x") as jar:
        jar.writestr("META-INF/mods.toml", record * (2 if second else 1))
    return path


def suite(base: Path) -> None:
    checked = []
    for case in ("first", "renew", "renamed", "same_name", "wrong_mod", "wrong_version",
                 "unexpected", "duplicate", "shared", "pending", "change_new", "change_old",
                 "fault_switch", "fault_post"):
        directory = base / case
        mods, backups = directory / "mods", directory / "backups"
        mods.mkdir(parents=True, exist_ok=False)
        innocent = make(mods / "never-move.jar", name="other_mod")
        version = "6.7.1"
        current = f"GTL-Enhancedcore-{version}.jar"
        artifact = make(directory / current,
                        name="another_mod" if case == "wrong_mod" else guard.CORE,
                        version="wrong" if case == "wrong_version" else version)
        old = None
        if case != "first":
            name = "other-name.jar" if case == "renamed" else (
                current if case == "same_name" else "GTL-Enhancedcore-6.7.0.jar")
            old = make(mods / name, version=version if case == "same_name" else "6.7.0",
                       second=case == "shared")
        if case == "unexpected":
            make(mods / current, name="different")
        if case == "duplicate":
            make(mods / "unexpected.jar")
        if case == "pending":
            (mods / (current + ".pending")).write_bytes(b"preserve")
        environment = {"GTLE_FROZEN_SHA256": guard.digest(artifact),
                       "GTLE_PREVIOUS_SHA256": guard.digest(old) if old else ""}
        if case == "change_new":
            environment["GTLE_FROZEN_SHA256"] = "abcd"
        if case == "change_old":
            environment["GTLE_PREVIOUS_SHA256"] = "abcd"

        before = {p.name: guard.digest(p) for p in mods.iterdir()}
        saved_move = guard.move
        saved_installed = guard.installed
        def move(source, target):
            if case == "fault_switch" and source.name.endswith(".pending"):
                raise OSError("injected switch failure")
            saved_move(source, target)
        def installed(path):
            if case == "fault_post" and (mods / current).exists():
                raise RuntimeError("injected verifier failure")
            return saved_installed(path)
        success = case in ("first", "renew", "renamed", "same_name")
        with mock.patch.dict(os.environ, environment), mock.patch.object(guard, "move", move), \
                mock.patch.object(guard, "installed", installed):
            try:
                guard.deploy(artifact, mods, backups, apply=True)
            except (OSError, RuntimeError) as error:
                assert not success, error
                if case.startswith("fault_"):
                    assert "injected" in str(error), error
                for file, value in before.items():
                    assert guard.digest(mods / file) == value, (case, file)
                assert {p.name for p in mods.glob("*.jar")} == {n for n in before if n.endswith(".jar")}
            else:
                assert success, case
                assert guard.digest(mods / current) == guard.digest(artifact)
                assert guard.installed(mods) == mods / current
                if old:
                    copies = list(backups.glob("deploy-*/" + old.name))
                    assert len(copies) == 1 and guard.digest(copies[0]) == before[old.name]
        assert guard.digest(innocent) == before[innocent.name]
        checked.append(case)
    print("Deployment checks:", len(checked), "fixtures retained:", base)


if __name__ == "__main__":
    if not __debug__ or os.name != "nt":
        raise RuntimeError("Run on Windows with assertions enabled")
    suite(Path(__file__).resolve().parents[1] / "_work" /
          ("deploy-check-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f")))

