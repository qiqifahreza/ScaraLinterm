"""Build a single Android asset from the pinned base tar and verified packages."""
import hashlib
import gzip
import tarfile
from pathlib import Path

def digest(path):
    with open(path, "rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

base = "base.tar.xz"
if digest(base) != "cda75346f2c9e09e8a802665745b5a7e2bd6d8584dbf1c86c8c57ef54c4e2d3c":
    raise SystemExit("Unexpected Debian base")
out = Path("../../src/main/assets/debian-arm64.tgz")
prefix = "debian-trixie-aarch64/"
with out.open("wb") as target, gzip.GzipFile(filename="debian-arm64.tar.gz", fileobj=target, mode="wb", compresslevel=2, mtime=0) as stream, \
     tarfile.open(fileobj=stream, mode="w|", format=tarfile.GNU_FORMAT) as tar, \
     tarfile.open(base, "r|xz") as source:
    for member in source:
        if member.name.startswith(prefix + "dev/"):
            continue
        tar.addfile(member, source.extractfile(member) if member.isfile() else None)
    script = Path(__file__).with_name("offline-bootstrap.sh")
    info = tarfile.TarInfo(prefix + "opt/offline-bootstrap.sh")
    info.size = script.stat().st_size
    with script.open("rb") as f:
        tar.addfile(info, f)
    for line in Path("SHA256SUMS").read_text().splitlines():
        expected, name = line.split()
        if digest(name) != expected:
            raise SystemExit(name)
        info = tarfile.TarInfo(prefix + "opt/rootterm-packages/" + Path(name).name)
        info.size = Path(name).stat().st_size
        with open(name, 'rb') as f:
            tar.addfile(info, f)
print(digest(out), out)
