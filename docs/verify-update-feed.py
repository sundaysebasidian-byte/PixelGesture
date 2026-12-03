"""Verify the committed stable feed against a public GitHub asset. No credentials."""
from hashlib import sha256
import re
from pathlib import Path
from urllib.request import urlopen

p = Path(__file__).with_name("site") / "update.properties"
feed = dict(line.split("=", 1) for line in p.read_text().splitlines() if line)
assert feed["schema"] == "1" and feed["package"] in ("com.pixelgesture", "com.pixelgesture.next")
version = feed["version"]
assert re.fullmatch(r"(0|[1-9][0-9]{0,5})(\.(0|[1-9][0-9]{0,5})){2}", version)
assert re.fullmatch(r"[1-9][0-9]{0,9}", feed["versionCode"])
assert int(feed["versionCode"]) <= 2_100_000_000
size = int(feed["size"])
assert 0 < size <= 32 * 1024 * 1024
assert re.fullmatch(r"[0-9a-f]{64}", feed["sha256"])
asset = f"Pixel-Gesture-{version}.apk"
url = f"https://github.com/sundaysebasidian-byte/PixelGesture/releases/download/v{version}/{asset}"
with urlopen(url, timeout=30) as response:
    apk = response.read(size + 1)
assert len(apk) == size and sha256(apk).hexdigest() == feed["sha256"]
assert 'id="v' + version.replace(".", "-") + '"' in p.with_name("index.html").read_text()
print(f"Verified v{version}: {size} bytes; SHA-256 and release history match.")
