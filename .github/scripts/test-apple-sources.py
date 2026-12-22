"""Check the targeted catalog; optionally probe Apple delivery without downloading videos."""
import argparse
import hashlib
import ssl
import xml.etree.ElementTree as ET
import concurrent.futures
import pathlib
import re
import urllib.request
import urllib.parse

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

# Match Android's domain-scoped trust configuration in the external HTTPS check.
root_pem = pathlib.Path("app/src/main/res/raw/apple_root_ca.pem")
root_der = ssl.PEM_cert_to_DER_cert(root_pem.read_text())
assert hashlib.sha256(root_der).hexdigest() == "b0b1730ecbc7ff4505142c49f1295e6eda6bcaed7e2c68c5be91b5a11001f024"
policy = ET.parse("app/src/main/res/xml/network_security_config.xml").getroot()
base = policy.find("base-config")
assert base.get("cleartextTrafficPermitted") == "false"
assert [x.get("src") for x in base.findall("./trust-anchors/certificates")] == ["system"]
domains = policy.findall("domain-config")
assert len(domains) == 1
domain = domains[0].find("domain")
assert domain.text == "sylvan.apple.com" and domain.get("includeSubdomains") == "false"
assert domains[0].get("cleartextTrafficPermitted") == "false"
assert {x.get("src") for x in domains[0].findall("./trust-anchors/certificates")} == {"system", "@raw/apple_root_ca"}
manifest = ET.parse("app/src/main/AndroidManifest.xml").getroot()
assert manifest.find("application").get("{http://schemas.android.com/apk/res/android}networkSecurityConfig") == "@xml/network_security_config"
# The optional launcher fallback must not receive screen content or key events.
home_access = ET.parse("app/src/main/res/xml/home_return_service.xml").getroot()
android = "{http://schemas.android.com/apk/res/android}"
assert home_access.get(android+"canRetrieveWindowContent") == "false"
assert home_access.get(android+"canRequestFilterKeyEvents") == "false"
assert home_access.get(android+"accessibilityEventTypes") == "typeWindowStateChanged"
assert set(home_access.get(android+"packageNames").split(",")) == {"com.google.android.tvlauncher","com.google.android.apps.tv.launcherx"}
print("TLS: verified official Apple root, exact-host scope, cleartext disabled, normal system trust preserved.")

if args.probe:
    apple_context = ssl.create_default_context(cafile=None)
    apple_context.load_verify_locations(cafile=str(root_pem))
    assert apple_context.check_hostname and apple_context.verify_mode == ssl.CERT_REQUIRED
    class AppleOnlyRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, req, fp, code, msg, headers, newurl):
            target = urllib.parse.urlsplit(newurl)
            if target.scheme != "https" or target.hostname != "sylvan.apple.com":
                raise ValueError(f"Unexpected redirect in Apple CDN probe: {target.hostname}")
            return super().redirect_request(req, fp, code, msg, headers, newurl)

    opener = urllib.request.build_opener(
        urllib.request.HTTPSHandler(context=apple_context), AppleOnlyRedirect())
    def probe(url):
        request = urllib.request.Request(url, headers={
            "Range": "bytes=0-63", "User-Agent": "GlassTV/AndroidTV",
        })
        try:
            with opener.open(request, timeout=12) as result:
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
