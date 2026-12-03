#!/usr/bin/env python3
"""Exercise the real settings screen on an explicitly designated, disposable Android emulator.

Run on an unlocked, freshly seeded English *debug* install. This does not install, clear app data,
change Android's accessibility permissions, or touch a physical phone. Restores the Back action;
the synthetic last-selected app target remains available for repeat runs.
"""
import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

p = argparse.ArgumentParser(description=__doc__)
p.add_argument("--adb", default="adb")
p.add_argument("--serial", required=True)
p.add_argument("--package", choices=("com.pixelgesture", "com.pixelgesture.next"), default="com.pixelgesture.next")
p.add_argument("--isolated-test-avd", action="store_true", required=True)
p.add_argument("--evidence", type=Path, required=True)
args = p.parse_args()
PKG = args.package
APP_TITLE = "Pixel Gesture Next" if PKG.endswith(".next") else "Pixel Gesture"
if not re.fullmatch(r"emulator-\d+", args.serial):
    p.error("Expected a dedicated emulator serial")
adb = [args.adb, "-s", args.serial]
def run(*cmd, timeout=25):
    return subprocess.check_output(adb + list(cmd), text=True, timeout=timeout).strip()
def shell(*cmd):
    return run("shell", *cmd)
if shell("getprop", "ro.kernel.qemu") != "1" and shell("getprop","ro.boot.qemu") != "1":
    raise SystemExit("Refusing non-emulator device")
if not shell("run-as", PKG, "id").startswith("uid="):
    raise SystemExit("Refusing non-debug install")
args.evidence.mkdir(parents=True, exist_ok=True)
scratch = "/data/local/tmp/pixelgesture-settings-" + str(os.getpid()) + ".xml"
def tree():
    shell("uiautomator", "dump", scratch)
    return ET.fromstring(run("exec-out", "cat", scratch))
def snapshot(name, root):
    (args.evidence / (name + ".xml")).write_bytes(ET.tostring(root, encoding="utf-8"))
def center(node):
    l,t,r,b = map(int,re.findall(r"\d+",node.get("bounds")))
    return str((l+r)//2),str((t+b)//2)
def tap(node):
    shell("input", "tap", *center(node))
def find(root, *, text=None, desc=None, klass=None):
    return next((e for e in root.iter("node") if
                (text is None or e.get("text", "").casefold()==text.casefold()) and
                (desc is None or e.get("content-desc")==desc) and
                (klass is None or e.get("class")==klass)),None)
def expect(**condition):
    start=time.monotonic(); last=None
    while time.monotonic()-start < 12:
        last=tree(); e=find(last,**condition)
        if e is not None: return e
    snapshot("unexpected",last)
    raise AssertionError(str(condition))
def scrollto(cond):
    # All gestures remain inside the stock settings content (never at system edges).
    for _ in range(15):
        root=tree(); e=find(root,**cond)
        if e is not None: return e
        nodes=list(root.iter("node"))
        sx = max(int(x) for n in nodes for x in re.findall(r"\[(\d+),",n.get("bounds")))
        sy = max(int(y) for n in nodes for y in re.findall(r",(\d+)\]",n.get("bounds")))
        shell("input","swipe",str(sx//2),str(sy*4//5),str(sx//2),str(sy//3),"400")
    raise AssertionError(f"Could not reach {cond}")
def prefs():
    raw=run("exec-out","run-as",PKG,"cat","shared_prefs/pixel_gesture_preferences.xml")
    return {c.get("name"):c.get("value",c.text) for c in ET.fromstring(raw)}
def check(name, result=True):
    if not result: raise AssertionError(name)
    print("PASS",name,flush=True)
old_action=None
try:
    shell("am","start","-W","-n",PKG+"/com.pixelgesture.MainActivity")
    expect(text=APP_TITLE)
    initial=prefs()
    old_action=initial.get("left_in")
    if old_action != "back" or initial.get("left_in_app_package") not in (None, "", PKG):
        raise SystemExit("Expected fresh synthetic left edge binding; seed a disposable AVD")
    snap=tree();snapshot("home",snap)
    check("start keeps existing binding",prefs().get("left_in")=="back")

    choice={"desc":"Left edge inward swipe: Back"}
    tap(scrollto(choice))
    expect(text="Open app"); shell("input","keyevent","BACK")
    check("cancel does not modify action",prefs().get("left_in")=="back")

    tap(expect(**choice)); tap(expect(text="Open app"))
    edit=expect(klass="android.widget.EditText")
    check("first Open app choice does not replace Back before choosing a target",prefs().get("left_in")=="back")
    tap(edit); shell("input","text","thisisnotapackage999")
    expect(text="No matching apps"); snapshot("empty-search",tree())
    check("unmatched query shows recoverable empty state")
    # Back closes the IME followed by the picker. Do not change any package binding.
    root=tree()
    if find(root,text="Cancel") is None: shell("input","keyevent","BACK")
    tap(expect(text="Cancel"))
    check("cancelled first app choice preserves the previously working Back gesture",
          prefs().get("left_in")=="back" and prefs().get("left_in_app_package")==initial.get("left_in_app_package"))
    tap(scrollto(choice)); tap(expect(text="Open app")); edit=expect(klass="android.widget.EditText")
    tap(edit); shell("input","text",PKG)
    tap(expect(text=APP_TITLE,klass="android.widget.CheckedTextView"))
    expect(desc="Left edge inward swipe: Open app")
    state=prefs()
    check("filtered row commits both action and exact target",
          state.get("left_in")=="open_app" and state.get("left_in_app_package")==PKG)
    tap(scrollto({"desc":"Left edge inward swipe: Open app"}));tap(expect(text="Back",klass="android.widget.CheckedTextView"))
    expect(desc="Left edge inward swipe: Back")
    deadline = time.monotonic() + 4
    while prefs().get("left_in") != "back" and time.monotonic() < deadline:
        time.sleep(0.1)
    check("re-selecting Back restores saved action",prefs().get("left_in")=="back")
    # Opposite edges must not be affected by changes targeted at the left row.
    check("other gesture bindings preserved",prefs().get("right_in")==initial.get("right_in"))
finally:
    # Best effort restore action on failing test; avoid silently editing prefs outside the UI.
    if old_action=="back" and prefs().get("left_in")!="back":
        try:
            shell("am","force-stop",PKG);shell("am","start","-W","-n",PKG+"/com.pixelgesture.MainActivity")
            tap(scrollto({"desc":"Left edge inward swipe: Open app"}));tap(expect(text="Back",klass="android.widget.CheckedTextView"))
        except (AssertionError,subprocess.SubprocessError): pass
    shell("rm","-f",scratch)
