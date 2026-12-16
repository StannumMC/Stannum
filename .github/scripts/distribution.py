"""Check the exact standalone Forge JAR at every release boundary (Python 3.11+)."""

import argparse
import hashlib
import io
import json
import os
import re
import tomllib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NUMBER = r"(?:0|[1-9][0-9]*)"
RELEASE = rf"{NUMBER}\.{NUMBER}\.{NUMBER}(?:-(?:beta|rc)\.[1-9][0-9]*)?"
PACKAGE = "io/github/stannummc/stannum"
AGENT = "io.github.stannummc.stannum.startup.StartupAgent"
NATIVE = "META-INF/stannum/native"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def archive(data, version, commit, mc, nested=()):
    with zipfile.ZipFile(io.BytesIO(data)) as jar:
        names = jar.namelist()
        require(len(names) == len(set(names)), "Duplicate ZIP entry")
        require(jar.testzip() is None, "Bad ZIP checksum")
        require({s for s in names if s.endswith(".jar")} == set(nested), "Unexpected nested JARs")
        for name in names:
            if name.endswith(".class"):
                require(name.startswith(PACKAGE + "/") and not any(
                    k in name for k in ("SmokeTest", "BenchSwitch", "Bench3750Probe", "/stubs/")
                ), f"Unexpected class: {name}")
        files = {s: jar.read(s) for s in names if not s.endswith("/")}
    for license_name in ("LICENSE", "LICENSE_CN"):
        require(files[license_name].strip(), f"Empty {license_name}")
    manifest = files["META-INF/MANIFEST.MF"].decode().replace("\r\n ", "")
    headers = dict(line.split(": ", 1) for line in manifest.splitlines() if ": " in line)
    for key, expected in (("Implementation-Version", version), ("Git-Commit", commit),
                          ("Minecraft-Version", mc)):
        require(headers.get(key) == expected, f"Bad {key} in manifest")
    return files, headers


def inspect(data, version, commit, mc):
    game = "META-INF/stannum/game.jar"
    agent = "META-INF/stannum/startup-agent.jar"
    outer, _ = archive(data, version, commit, mc, (game, agent))
    for service, entry in (("cpw.mods.modlauncher.api.ITransformationService", "PackStartupService"),
                           ("net.minecraftforge.forgespi.locating.IModLocator", "PackModLocator")):
        target = f"{PACKAGE}/bootstrap/{entry}"
        locator = outer[f"META-INF/services/{service}"].decode().strip()
        require(locator == target.replace("/", ".") and target + ".class" in outer, service)
    startup, manifest = archive(outer[agent], version, commit, mc)
    require(manifest.get("Premain-Class") == manifest.get("Agent-Class") == AGENT
            and manifest.get("Can-Retransform-Classes") == "true", "Invalid startup agent")
    for cls in ("StartupAgent", "AttachParent"):
        require(f"{PACKAGE}/startup/{cls}.class" in startup, f"Missing {cls}")
    mod, manifest = archive(outer[game], version, commit, mc)
    cfg = tomllib.loads(mod["META-INF/mods.toml"].decode())
    require(len(cfg["mods"]) == 1 and cfg["mods"][0]["modId"] == "stannum"
            and cfg["mods"][0]["version"] == version, "Wrong mod ID or version")
    required = {x["modId"]: x for x in cfg["dependencies"]["stannum"] if x["mandatory"]}
    require(set(required) == {"minecraft", "forge"} and
            required["minecraft"]["versionRange"].startswith(f"[{mc},"), "Incorrect dependencies")
    mixins = "stannum.mixins.json"
    require(manifest.get("MixinConfigs") == mixins and f"{PACKAGE}/Stannum.class" in mod,
            "Missing entry point or Mixin configuration")
    plugin = json.loads(mod[mixins])["plugin"].replace(".", "/")
    require(plugin + ".class" in mod, "Missing Mixin plugin")
    dll = f"{NATIVE}/windows-x86_64/velox.dll"
    so = f"{NATIVE}/linux-x86_64/libvelox.so"
    require(mod[dll].startswith(b"MZ") and mod[so].startswith(b"\x7fELF"), "Invalid native files")

    meta = json.loads(outer["META-INF/velox/velox.json"])
    source = outer["META-INF/velox/NOTICE"].decode()
    license_text = outer["META-INF/velox/LICENSE"]
    require(license_text.startswith(b"Mozilla Public License Version 2.0") and
            f"https://github.com/StannumMC/Velox/tree/{meta['commit']}" in source,
            "Missing Velox license or corresponding source URL")
    for name, content in (("velox.dll", mod[dll]), ("libvelox.so", mod[so]), ("LICENSE", license_text)):
        require(meta["sha256"][name] == hashlib.sha256(content).hexdigest(),
                f"Velox {name} differs from the release manifest")
    return meta


def verify(folder, version, commit, mc, *, create=False, approved=None):
    valid = re.fullmatch(RELEASE, version) or (
        create and re.fullmatch(rf"{NUMBER}\.{NUMBER}\.{NUMBER}-alpha\.{NUMBER}", version))
    require(valid and re.fullmatch(r"[a-f0-9]{40}", commit), "Invalid version or source commit")
    require(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", mc), "Invalid Minecraft version")
    jar = folder / f"stannum-forge-{mc}-{version}.jar"
    sums = folder / "SHA256SUMS"
    require(jar.is_file() and not jar.is_symlink(), f"Expected {jar.name}")
    require(set(folder.iterdir()) <= {jar, sums} and not sums.is_symlink(), "Unexpected artifact")
    data = jar.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    line = f"{digest}  {jar.name}\n"
    if not create:
        require(sums.read_bytes() == line.encode(), "SHA256SUMS mismatch")
    if approved is not None:
        require(digest == approved, "File differs from the tested candidate")
    velox = inspect(data, version, commit, mc)
    if create:
        props = properties()
        expected = (props["veloxVersion"], props["veloxCommit"], int(props["veloxAbi"]))
        require((velox["version"], velox["commit"], velox["abi"]) == expected, "Velox pin mismatch")
        sums.write_bytes(line.encode())
    return jar, digest


def properties():
    lines = (ROOT / "gradle.properties").read_text("utf-8").splitlines()
    return dict(s.split("=", 1) for s in lines if "=" in s and not s.startswith("#"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    props = properties()
    target = props["modVersion"]
    requested = os.environ.get("RELEASE_VERSION", "")
    if requested:
        require(re.fullmatch(RELEASE, requested) and requested.split("-")[0] == target,
                "Release must match modVersion")
    version = requested or f"{target}-alpha.{os.environ['GITHUB_RUN_NUMBER']}"
    jar, digest = verify(args.directory, version, os.environ["GITHUB_SHA"],
                         props["minecraftVersion"], create=True)
    print(jar.name, digest)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
            print(f"### {jar.name}\n\nRun ID `{os.environ['GITHUB_RUN_ID']}`\n\n"
                  f"Commit `{os.environ['GITHUB_SHA']}`\n\nSHA-256 `{digest}`", file=summary)
