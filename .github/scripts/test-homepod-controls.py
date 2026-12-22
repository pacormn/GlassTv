#!/usr/bin/env python3
"""Check real Android TV controls by D-pad with stable accessibility snapshots."""
import pathlib
import subprocess
import time
import xml.etree.ElementTree as ET

OUT = pathlib.Path("screenshots")
OUT.mkdir(exist_ok=True)
REMOTE = "/sdcard/homepod-smoke.xml"

def adb(*args, check=True):
    return subprocess.run(["adb", *args], check=check, text=True, capture_output=True)

def key(*codes):
    adb("shell", "input", "keyevent", *map(str, codes))
    time.sleep(0.8)

def snapshot(name):
    target = OUT / (name + ".xml")
    for attempt in range(3):
        adb("shell", "rm", "-f", REMOTE)
        result = adb("shell", "uiautomator", "dump", REMOTE, check=False)
        pulled = adb("pull", REMOTE, str(target), check=False)
        if pulled.returncode == 0:
            try:
                return list(ET.parse(target).iter("node"))
            except ET.ParseError:
                pass
        print("Accessibility snapshot retry:", result.stdout, result.stderr, pulled.stderr, flush=True)
        time.sleep(1)
    raise AssertionError("Could not capture " + name)

def require(nodes, label):
    matching = [n for n in nodes if label in (n.get("text", "") + n.get("content-desc", ""))]
    assert matching, (label, [(n.get("text"), n.get("content-desc"), n.get("focused")) for n in nodes])
    return matching

nodes = snapshot("volumes")
require(nodes, "Actualiser le réseau")
key(20)
nodes = snapshot("homepod-refresh")
assert any(n.get("focused") == "true" for n in require(nodes, "Actualiser le réseau"))
key(23)
key(20, 20)
nodes = snapshot("homepod-pair")
assert any(n.get("focused") == "true" for n in require(nodes, "Créer une paire de HomePods"))
key(23)
nodes = snapshot("homepod-pair-dialog")
assert any("Paire" in n.get("text", "") for n in nodes), "Pair selection dialog did not open"
key(4)
key(20)
nodes = snapshot("volumes-homepod")
assert any(n.get("focused") == "true" for n in require(nodes, "Volume HomePod"))
key(20)
nodes = snapshot("volumes-local")
require(nodes, "Volume TV / sortie locale")
print("HomePod controls: discovery refresh, pair dialog, independent volume controls passed.")
