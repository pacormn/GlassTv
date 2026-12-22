"""Check the targeted catalog; optionally probe Apple delivery without downloading videos."""
import argparse
import concurrent.futures
import pathlib
import re
import urllib.request

parser = argparse.ArgumentParser()
parser.add_argument("--probe", action="store_true")
args = parser.parse_args()
source = pathlib.Path("app/src/main/java/com/glasstv/launcher/AerialPlayer.java").read_text()
groups = {}
for group, body in re.findall(r'categories\.add\(new Category\("([^"]+)",([\s\S]*?)\)\);', source):
    if group.startswith("Villes · ") or group == "Océan Apple":
        groups[group] = re.findall(r'new Clip\("([^"]+)","([^"]+)","([^"]+)"\)', body)
expected = {
    "Villes · Dubai": 5, "Villes · Hong Kong": 4,
    "Villes · San Francisco": 7, "Villes · Los Angeles": 5,
    "Villes · New York": 4, "Villes · London": 4, "Océan Apple": 21,
}
assert {group: len(clips) for group, clips in groups.items()} == expected
assert len({name for clips in groups.values() for name, _, _ in clips}) == 50
for entries in groups.values():
    for name, primary, fallback in entries:
        assert primary.startswith("https://sylvan.apple.com/") and primary.endswith("HEVC.mov"), name
        assert fallback.startswith("https://sylvan.apple.com/") and fallback.endswith(".mov"), name
        assert primary != fallback, name
print("Catalog: 29 city + 21 ocean clips have distinct SDR primary and backup URLs.")

if args.probe:
    def probe(url):
        request = urllib.request.Request(url, headers={
            "Range": "bytes=0-63", "User-Agent": "GlassTV/AndroidTV",
        })
        try:
            with urllib.request.urlopen(request, timeout=12) as result:
                data = result.read(64)
                mime = result.headers.get("Content-Type", "").lower()
                ok = result.status in (200, 206) and len(data) >= 8 and (
                    mime.startswith("video/") or "octet-stream" in mime or
                    data[4:8] in (b"ftyp", b"moov", b"mdat", b"wide", b"free"))
                return ok, f"HTTP {result.status}, {mime}"
        except Exception as exc:
            return False, str(exc)

    # Check the first clip in each city, then the first ocean clip.
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        checks = [(group, codec, executor.submit(probe, url))
                  for group, clips in groups.items()
                  for codec, url in zip(("HEVC", "H264"), clips[0][1:])]
        available = set()
        for group, codec, future in checks:
            ok, detail = future.result()
            print(f"{group} {codec}: {detail}", flush=True)
            if ok:
                available.add(group)
    unavailable = set(groups) - available
    if unavailable:
        raise SystemExit("Neither source responded for: " + ", ".join(sorted(unavailable)))
