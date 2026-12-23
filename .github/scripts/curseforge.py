"""Submit a published GitHub asset for CurseForge review. Never build or repackage it here."""

import json
import os
import re
import subprocess
import tempfile
from pathlib import Path

from distribution import RELEASE, require, verify
from draft import gh

API = "https://minecraft.curseforge.com/api"


def curseforge(path, *args):
    # Supply the token to curl on stdin, never in the URL or command line.
    result = subprocess.run(
        ["curl", "--fail", "--silent", "--show-error", "--max-time", "120",
         "--header", "@-", *args, API + path],
        input="X-Api-Token: " + os.environ["CURSEFORGE_TOKEN"] + "\n",
        capture_output=True, text=True, check=True)
    return json.loads(result.stdout)


def version_id(versions, name):
    matches = {v["id"] for v in versions if v["name"] == name}
    require(len(matches) == 1, f"Unknown or ambiguous CurseForge version: {name}")
    return matches.pop()


def distribute():
    require(os.environ.get("PACKAGING_APPROVED") == "true",
            "CurseForge approval for the bundled JARs and agent is not configured")
    project = os.environ["PROJECT_ID"]
    tag = os.environ["RELEASE_TAG"]
    repo = os.environ["GITHUB_REPOSITORY"]
    require(re.fullmatch(r"[1-9][0-9]*", project) and os.environ.get("CURSEFORGE_TOKEN"),
            "Configure the CurseForge project ID and upload token")
    require(re.fullmatch("v" + RELEASE, tag), "Expected a stable, beta or RC release tag")
    loader = os.environ["LOADER"]
    require(loader in ("Forge", "NeoForge"), "Unknown loader")
    version = tag[1:]
    prerelease = "-" in version
    previous = gh("api", f"repos/{repo}/actions/workflows/distribute.yml/runs", "--paginate",
                  "--jq", '.workflow_runs[] | select(.head_branch == "main" and .conclusion == "success") | .display_title')
    titles = set(previous.splitlines())
    require(f"CurseForge {tag} {loader}" not in titles and
            (loader != "Forge" or f"CurseForge {tag}" not in titles), "Tag already submitted for this loader")
    release = json.loads(gh("api", f"repos/{repo}/releases/tags/{tag}"))
    require(not release["draft"] and release["tag_name"] == tag
            and release["prerelease"] == prerelease and (release["body"] or "").strip(),
            "Review the published release, channel and changelog")
    sha = gh("api", f"repos/{repo}/commits/{tag}", "--jq", ".sha")
    with tempfile.TemporaryDirectory() as tmp:
        gh("release", "download", tag, "--repo", repo, "--dir", tmp,
           "--pattern", "*.jar", "--pattern", "SHA256SUMS")
        folder = Path(tmp)
        platforms = {}
        for asset in folder.glob("*.jar"):
            match = re.fullmatch(r"stannum-(forge|neoforge)-([0-9]+\.[0-9]+\.[0-9]+)-" + re.escape(version)
                                 + r"\.jar", asset.name)
            require(match and match[1] not in platforms, "Wrong release asset name")
            platforms[match[1]] = match[2]
        require(loader.lower() in platforms, "Release has no file for this loader")
        mc = platforms[loader.lower()]
        jar, digest = verify(folder, version, sha, platforms)[loader.lower()]
        versions = curseforge("/game/versions")
        meta = {
            "gameVersions": [version_id(versions, mc), version_id(versions, loader)],
            "displayName": f"Stannum {version} ({loader} {mc})",
            "releaseType": "beta" if prerelease else "release",
            "changelogType": "markdown",
            "changelog": release["body"],
            "isMarkedForManualRelease": True,
        }
        metadata = folder / "metadata.json"
        metadata.write_text(json.dumps(meta, ensure_ascii=False), encoding="utf-8")
        result = curseforge(f"/projects/{project}/upload-file", "--form",
                            f"metadata=<{metadata};type=application/json", "--form", f"file=@{jar}")
        file_id = int(result["id"])
        require(file_id > 0, "No file ID. Check the dashboard before retrying.")
        receipt = (f"CurseForge project {project} / file {file_id} / {tag} / {loader}\n\n"
                   f"SHA-256 {digest}\n\nAwaiting moderation and manual release.")
        print(receipt)
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
            print(receipt, file=summary)


if __name__ == "__main__":
    distribute()
