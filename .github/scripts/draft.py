"""Promote a manually tested Build artifact to a GitHub draft without rebuilding."""

import json
import os
import re
import subprocess
import tempfile
from pathlib import Path

from distribution import RELEASE, properties, require, verify


def gh(*args):
    return subprocess.check_output(["gh", *args], text=True, encoding="utf-8").strip()


def check_run(run, repository, branch, commit):
    require(run["path"] == ".github/workflows/build.yml"
            and run["event"] == "workflow_dispatch"
            and run["conclusion"] == "success"
            and run["head_repository"]["full_name"] == repository
            and run["head_branch"] == branch and run["head_sha"] == commit,
            "Select a successful manual Build from this repository, branch and commit")


def draft():
    repo = os.environ["GITHUB_REPOSITORY"]
    branch = os.environ["GITHUB_REF_NAME"]
    sha = os.environ["GITHUB_SHA"]
    build_id = os.environ["BUILD_ID"].strip()
    digest = os.environ["TESTED_SHA256"].strip().lower()
    notes = os.environ["CHANGELOG"].strip()
    require(re.fullmatch(r"[1-9][0-9]*", build_id), "Invalid Build run ID")
    require(re.fullmatch(r"[a-f0-9]{64}", digest) and notes, "Provide the tested SHA-256 and notes")
    run = json.loads(gh("api", f"repos/{repo}/actions/runs/{build_id}"))
    check_run(run, repo, branch, sha)

    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        gh("run", "download", build_id, "--repo", repo, "--name", "stannum", "--dir", tmp)
        props = properties()
        mc = props["minecraftVersion"]
        name, = folder.glob("*.jar")
        match = re.fullmatch(rf"stannum-forge-{re.escape(mc)}-({RELEASE})\.jar", name.name)
        require(match and match[1].split("-")[0] == props["modVersion"], "Unexpected version")
        version = match[1]
        jar, _ = verify(folder, version, sha, mc, approved=digest)
        tag = "v" + version
        refs = json.loads(gh("api", f"repos/{repo}/git/matching-refs/tags/{tag}"))
        require(not any(r["ref"] == "refs/tags/" + tag for r in refs), "Tag already exists")
        releases = gh("api", f"repos/{repo}/releases", "--paginate", "--jq", ".[].tag_name")
        require(tag not in releases.splitlines(), "Release or draft already exists")

        body = folder / "notes.md"
        body.write_text(
            f"Minecraft {mc} · Forge · Java 17\n\n{notes}\n\n"
            "Includes the startup agent and Velox native libraries for Windows and Linux x86-64. "
            "On supported clients, a local Java helper attaches the agent to the game JVM.\n\n"
            f"Velox {props['veloxVersion']} (MPL-2.0, ABI {props['veloxAbi']}) · "
            f"[Corresponding source](https://github.com/StannumMC/Velox/tree/{props['veloxCommit']})\n\n"
            f"Build {build_id} · Commit {sha}\n\nSHA-256: {digest}\n", encoding="utf-8")
        flags = ["--prerelease", "--latest=false"] if "-" in version else []
        print(gh("release", "create", tag, "--repo", repo, "--target", sha, "--draft",
                 "--title", f"Stannum {version}", "--generate-notes", "--notes-file", str(body),
                 *flags, str(jar), str(folder / "SHA256SUMS")))


if __name__ == "__main__":
    draft()
