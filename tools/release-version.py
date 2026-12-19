#!/usr/bin/env python3
"""Validate the single release version before any expensive builds or publishing."""
import os
from pathlib import Path
import re
import subprocess
import sys


RELEASE_TAG_PATTERN = re.compile(r'v[0-9]+\.[0-9]+\.[0-9]+')


def parse_properties(text):
    return dict(line.split('=', 1) for line in text.splitlines()
                if line and not line.startswith('#'))


def version_tuple(value):
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", value):
        raise ValueError(f"Invalid semantic version: {value}")
    return tuple(map(int, value.split('.')))


def release_versions(tags):
    return [version_tuple(t[1:]) for t in tags if RELEASE_TAG_PATTERN.fullmatch(t) and int(t.split('.')[2]) < 10000]


def is_version_ahead_of_tags(version_name, tags):
    versions = release_versions(tags)
    return bool(versions) and version_tuple(version_name) > max(versions)


def check_tag_target(tag, tags, head, tagged_commit):
    if tag in tags and tagged_commit != head:
        raise ValueError(
            f'Tag {tag} already points to {tagged_commit}, not {head}; '
            'bump version.properties in git before releasing'
        )


def validate(properties, event, ref, tags):
    name = properties['versionName']
    current = version_tuple(name)
    code = int(properties['versionCode'])
    if not 0 < code <= 2100000000:
        raise ValueError('versionCode must be a positive Android version code')
    tag = f'v{name}'
    publish = event in ('push', 'workflow_dispatch')
    if event == 'push' and ref not in (f'refs/tags/{tag}', 'refs/heads/main'):
        raise ValueError(f'Tag must match version.properties: {tag}')
    if event == 'workflow_dispatch' and not (ref.startswith('refs/heads/main') or ref == 'main' or ref.startswith('refs/tags/v') or ref.startswith('v')):
        raise ValueError(f'Release dispatch is allowed only from main or v* tags, got {ref}')
    versions = release_versions(tags)
    if publish and versions and current < max(versions):
        raise ValueError('Refusing to publish an older version than an existing tag')
    return tag, publish


def main():
    props = parse_properties(Path('version.properties').read_text())
    tags = subprocess.check_output(['git', 'tag', '-l', 'v*'], text=True).splitlines()
    if '--is-ahead-of-tags' in sys.argv[1:]:
        raise SystemExit(0 if is_version_ahead_of_tags(props['versionName'], tags) else 1)
    tag, publish = validate(props, os.environ.get('GITHUB_EVENT_NAME', 'pull_request'),
                            os.environ.get('GITHUB_REF', ''), tags)
    if publish:
        head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
        subprocess.run(['git', 'merge-base', '--is-ancestor', head, 'origin/main'], check=True)
        if tag in tags:
            tagged = subprocess.check_output(['git', 'rev-parse', f'{tag}^{{commit}}'], text=True).strip()
            check_tag_target(tag, tags, head, tagged)
        previous = sorted((t for t in tags if RELEASE_TAG_PATTERN.fullmatch(t)
                           and version_tuple(t[1:]) < version_tuple(props['versionName'])),
                          key=lambda t: version_tuple(t[1:]))
        if previous:
            old = subprocess.run(['git', 'show', f'{previous[-1]}:version.properties'],
                                 capture_output=True, text=True)
            if old.returncode == 0:
                old_code = int(parse_properties(old.stdout)['versionCode'])
            else:
                old_build = subprocess.check_output([
                    'git', 'show', f'{previous[-1]}:app/app/build.gradle.kts'], text=True)
                old_code = int(re.search(r'versionCode[^\n]*\?: (\d+)', old_build)[1])
            if int(props['versionCode']) <= old_code:
                raise ValueError(f'versionCode must exceed {old_code} from {previous[-1]}')
    print(f'tag={tag}')
    print(f'publish={str(publish).lower()}')


if __name__ == '__main__':
    main()
