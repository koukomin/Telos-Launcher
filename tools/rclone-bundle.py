"""Pin the verified upstream release, without committing a large executable."""
from hashlib import sha256
from pathlib import Path
import re
import sys
import tempfile
from urllib.request import Request, urlopen
from zipfile import ZipFile

BASE = 'https://downloads.rclone.org/'
PIN = Path(__file__).with_name('rclone.properties')


def fetch(path):
    with urlopen(Request(BASE + path, headers={"User-Agent": "Telos-Sync-Build"}), timeout=90) as response:
        return response.read()


def version(value):
    if not re.fullmatch(r'v\d+\.\d+\.\d+', value):
        raise ValueError('Unexpected release version')
    return tuple(map(int, value[1:].split('.')))


def bundle(output, update):
    pin = dict(line.split('=', 1) for line in PIN.read_text().splitlines())
    tag = pin['version']
    if update:
        latest = fetch('version.txt').decode().strip().removeprefix('rclone ')
        if version(latest) <= version(tag):
            return
        tag = latest
    version(tag)
    name = f'rclone-{tag}-linux-arm64'
    archive = name + '.zip'
    sums = fetch(tag + '/SHA256SUMS').decode().splitlines()
    expected, = [line.split()[0] for line in sums if line.split()[1:] == [archive]]
    if not update and expected != pin['sha256']:
        raise ValueError('Release checksum changed')
    data = fetch(tag + '/' + archive)
    if sha256(data).hexdigest() != expected:
        raise ValueError('Invalid rclone archive')
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as directory:
        path = Path(directory) / archive
        path.write_bytes(data)
        with ZipFile(path) as z:
            binary = Path(directory) / 'rclone'
            binary.write_bytes(z.read(name + '/rclone'))
            binary.chmod(0o755)
            binary.replace(output)
    if update:
        PIN.write_text(f'version={tag}\nsha256={expected}\n')


if __name__ == '__main__':
    bundle(Path(sys.argv[1]), '--update' in sys.argv[2:])
