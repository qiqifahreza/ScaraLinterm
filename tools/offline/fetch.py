"""Run from app/build/offline with a verified Debian ARM64 Packages.xz and APT URI plan."""
import concurrent.futures
import hashlib
import lzma
from pathlib import Path
import re
import subprocess
from urllib.parse import unquote

def sha(file):
    return hashlib.sha256(file.read_bytes()).hexdigest()

packages = Path("Packages.xz")
if sha(packages) != "5b9a010e6730e4019e90fcb81c92ad59f061955890d691b7d111637d3f8d3dab":
    raise SystemExit("Unexpected Packages.xz, verify InRelease first")
index = {}
for record in lzma.open(packages, "rt").read().split("\n\n"):
    fields = dict(re.findall(r"^(Filename|SHA256): (.*)$", record, re.M))
    if fields:
        index[fields["Filename"]] = fields["SHA256"]
files = sorted({unquote(s) for s in re.findall(r"^'http://deb.debian.org/debian/(pool/[^']+)'", Path(__file__).with_name("apt-plan.txt").read_text(), re.M)})
if len(files) != 207 or not set(files).issubset(index):
    raise SystemExit("Unexpected package plan")
Path("debs").mkdir(exist_ok=True)
def fetch(path):
    dest = Path("debs", Path(path).name)
    if not dest.exists() or sha(dest) != index[path]:
        subprocess.run(["curl", "-fsSL", "--retry", "3", "--max-time", "180", "https://deb.debian.org/debian/" + path, "-o", dest], check=True)
    if sha(dest) != index[path]:
        raise ValueError(path)
with concurrent.futures.ThreadPoolExecutor(8) as pool:
    list(pool.map(fetch, files))
Path("SHA256SUMS").write_text("".join(f"{index[p]}  debs/{Path(p).name}\n" for p in files))
