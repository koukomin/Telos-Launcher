#!/usr/bin/env python3
"""Check actual packaged Shizuku binaries, including 16 KB ELF/RELRO alignment of 64-bit payloads."""
# SPDX-License-Identifier: GPL-3.0-or-later
import argparse
from pathlib import Path
import struct
import zipfile


ELF64_MACHINES = {'arm64-v8a': (183, 'AArch64'), 'x86_64': (62, 'x86_64')}


def check_elf64(data, name, abi):
    machine, label = ELF64_MACHINES[abi]
    assert data[:6] == b'\x7fELF\x02\x01', f'{name}: expected little-endian ELF64'
    assert struct.unpack_from('<H', data, 18)[0] == machine, f'{name}: expected {label}'
    offset = struct.unpack_from('<Q', data, 32)[0]
    size, count = struct.unpack_from('<HH', data, 54)
    assert size >= 56 and offset + size * count <= len(data), f'{name}: invalid program headers'
    headers = [struct.unpack_from('<IIQQQQQQ', data, offset + i * size) for i in range(count)]
    loads = [p for p in headers if p[0] == 1]
    assert loads, f'{name}: no LOAD segments'
    for p in loads:
        assert p[7] >= 16384 and (p[2] - p[3]) % 16384 == 0, f'{name}: LOAD is not 16 KB aligned'
    for relro in (p for p in headers if p[0] == 0x6474e552):
        end = relro[3] + relro[6]
        containing = [p for p in loads if p[3] <= relro[3] and end <= p[3] + p[6]]
        assert end % 16384 == 0 or any(p[3] + p[6] == end for p in containing), f'{name}: unsafe RELRO trailing page'


def check_apk(apk, require_both=False, allow_x86_64=False):
    with zipfile.ZipFile(apk) as archive:
        names = set(archive.namelist())
        abis = {name.split('/')[1] for name in names if name.startswith('lib/') and name.endswith('.so')}
        arm_abis = {'arm64-v8a', 'armeabi-v7a'}
        if require_both:
            # AndroidX test dependencies include emulator binaries. They are not release payloads.
            assert arm_abis <= abis, f'harness is missing an ARM ABI: {abis}'
            for abi in abis - arm_abis:
                assert not any(f'lib/{abi}/{lib}' in names for lib in ('libadb.so', 'librish.so', 'libshizuku.so')), f'unsupported Shizuku ABI: {abi}'
        else:
            allowed = {'x86_64'} if allow_x86_64 else arm_abis
            assert abis and abis <= allowed, f'unexpected packaged ABIs: {abis}'
        for abi in sorted(abis & (arm_abis | ({'x86_64'} if allow_x86_64 else set()))):
            for library in ('libadb.so', 'librish.so', 'libshizuku.so'):
                name = f'lib/{abi}/{library}'
                assert name in names, f'missing {name}'
                data = archive.read(name)
                assert data.startswith(b'\x7fELF'), f'{name}: not an ELF binary'
                if abi in ELF64_MACHINES:
                    check_elf64(data, name, abi)
                print(f'OK {name}')
        if allow_x86_64:
            # The AppOps daemon asset is an ARM64 executable and must not ship in x86_64 APKs.
            assert not any(name.startswith('assets/arm64-v8a/') for name in names), 'x86_64 APK contains ARM64 assets'


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument('--require-both', action='store_true')
    modes.add_argument('--allow-x86-64', action='store_true')
    parser.add_argument('apk', nargs='?', type=Path)
    args = parser.parse_args()
    apks = [args.apk] if args.apk else list(Path('app/app/build/outputs/apk/default/release').glob('*.apk'))
    assert len(apks) == 1, 'expected exactly one APK'
    check_apk(apks[0], args.require_both, args.allow_x86_64)
