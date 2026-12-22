"""Collect every built .cs3 into repo/ and generate plugins.json + repo.json.

Multi-plugin repo: each plugin lives in its own top-level folder with a
build.gradle.kts, and Gradle builds all of them (`./gradlew make`).

To add another site later:
  1. Create a new folder, e.g. NewSite/, with build.gradle.kts,
     src/main/AndroidManifest.xml and src/main/kotlin/... (provider + plugin).
  2. Add one entry for it to PLUGINS below.
  3. Push — the workflow builds everything and republishes repo/.

To publish an update for a plugin, bump its "version" below (and in its
build.gradle.kts).
"""
import json
import os
import shutil

REPO = os.environ.get("GITHUB_REPOSITORY", "kararriyadh6/cs-extra")
BRANCH = "main"
RAW = f"https://raw.githubusercontent.com/{REPO}/{BRANCH}/repo"

PLUGINS = [
    {
        "internalName": "PornHub",
        "name": "PornHub",
        "iconUrl": "https://www.pornhub.com/favicon.ico",
        "version": 3,
        "tvTypes": ["NSFW"],
        "language": "en",
    },
    {
        "internalName": "XHamster",
        "name": "xHamster",
        "iconUrl": "https://xhamster.com/favicon.ico",
        "version": 5,
        "tvTypes": ["NSFW"],
        "language": "en",
    },
    {
        "internalName": "XNXX",
        "name": "XNXX",
        "iconUrl": "https://www.xnxx.com/favicon.ico",
        "version": 1,
        "tvTypes": ["NSFW"],
        "language": "en",
    },
    {
        "internalName": "SexMazag",
        "name": "SexMazag",
        "iconUrl": "https://sexmazag.com/wp-content/uploads/zz-icon-192.png",
        "version": 1,
        "tvTypes": ["NSFW"],
        "language": "ar",
    },
    {
        "internalName": "ArabXN",
        "name": "ArabXN",
        "iconUrl": "https://arabxn.sex/favicon.ico",
        "version": 1,
        "tvTypes": ["NSFW"],
        "language": "ar",
    },
    {
        "internalName": "ArabX",
        "name": "ArabX",
        "iconUrl": "https://www.arabx.tv/favicon.ico",
        "version": 1,
        "tvTypes": ["NSFW"],
        "language": "ar",
    },
    {
        "internalName": "NaralSex",
        "name": "NaralSex",
        "iconUrl": "https://www.naralsex.com/favicon.ico",
        "version": 1,
        "tvTypes": ["NSFW"],
        "language": "ar",
    },
    {
        "internalName": "Eporner",
        "name": "Eporner",
        "iconUrl": "https://www.eporner.com/favicon.ico",
        "version": 1,
        "tvTypes": ["NSFW"],
        "language": "en",
    },
    {
        "internalName": "JavGuru",
        "name": "JavGuru",
        "iconUrl": "https://cdn.javguru.cc/wp-content/uploads/2016/09/favicon.ico",
        "version": 1,
        "tvTypes": ["NSFW"],
        "language": "en",
    },
]
os.makedirs("repo", exist_ok=True)
entries = []
for p in PLUGINS:
    built = f"{p['internalName']}/build/{p['internalName']}.cs3"
    if not os.path.exists(built):
        raise SystemExit(f"missing build output: {built}")
    shutil.copy(built, "repo/")
    entries.append({
        "iconUrl": p["iconUrl"],
        "apiVersion": 1,
        "repositoryUrl": f"https://github.com/{REPO}",
        "fileSize": os.path.getsize(built),
        "status": 1,
        "language": p["language"],
        "authors": ["kararriyadh6"],
        "tvTypes": p["tvTypes"],
        "version": p["version"],
        "internalName": p["internalName"],
        "url": f"{RAW}/{p['internalName']}.cs3",
        "name": p["name"],
    })

with open("repo/plugins.json", "w", encoding="utf-8") as f:
    json.dump(entries, f, indent=2, ensure_ascii=False)

with open("repo/repo.json", "w", encoding="utf-8") as f:
    json.dump({
        "name": "CS-Extra",
        "description": "Extra CloudStream extensions (18+)",
        "manifestVersion": 1,
        "pluginLists": [f"{RAW}/plugins.json"],
    }, f, indent=2, ensure_ascii=False)

print(f"repo/ ready with {len(entries)} plugins")
