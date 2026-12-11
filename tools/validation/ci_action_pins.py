"""Known Node 24 GitHub Actions pins for the workflow maintenance helpers."""

import re


ACTION_PINS = {
    "actions/cache": ("v6.1.0", "55cc8345863c7cc4c66a329aec7e433d2d1c52a9"),
    "actions/checkout": ("v7.0.1", "3d3c42e5aac5ba805825da76410c181273ba90b1"),
    "actions/configure-pages": ("v6.0.0", "45bfe0192ca1faeb007ade9deae92b16b8254a0d"),
    "actions/dependency-review-action": ("v5.0.1", "bbc44d14a204704ccc493733616cd1e93a0321ec"),
    "actions/deploy-pages": ("v5.0.1", "368f82528645a54fb793d4d04e342629a3f51346"),
    "actions/download-artifact": ("v8", "9000827ccba6bdab643e8b6fd33ac0654aef8333"),
    "actions/labeler": ("v7.0.0", "bf12e9b00b37c5c0ca2b87b79b2daf7891dbda13"),
    "actions/setup-go": ("v7.1.0", "d8cbb8045d7f43706b9177cceb36c1f91a6644d5"),
    "actions/setup-java": ("v6", "d1374f8ac74474200d16ef8ecee22c7ae7a51880"),
    "actions/setup-node": ("v7.2.0", "8fccf151e3ba8038c300f83b40c8fd1e94f9c5ce"),
    "actions/setup-python": ("v7.1.0", "6d4fd22b20465ccc0f7354476588e8df7c9ca0e0"),
    "actions/stale": ("v11.0.0", "4391f3da665fdf50b6810c1a66712fb9ba21aa93"),
    "actions/upload-artifact": ("v7", "cf430e030ddbb5b0abf93d22962f4752f3646cd9"),
    "actions/upload-pages-artifact": ("v5.0.0", "fc324d3547104276b827a68afc52ff2a11cc49c9"),
    "amannn/action-semantic-pull-request": ("v6.1.4", "66e72920af32222769c386d81f89656ebcb6d6d5"),
    "dependabot/fetch-metadata": ("v3.1.0", "25dd0e34f4fe68f24cc83900b1fe3fe149efef98"),
    "gradle/actions/dependency-submission": ("v6.4.1", "8da46b539cd8fe6ab27ca75128919a18d757604c"),
    "gradle/actions/setup-gradle": ("v6.4.1", "8da46b539cd8fe6ab27ca75128919a18d757604c"),
    "peter-evans/create-pull-request": ("v8.1.3", "3ffccacd46053766916f087ce41d627c0b8cf2d1"),
    "release-drafter/release-drafter": ("v7.11.0", "d1a19e60e81a7e650d00a7de9277f87e439117ea"),
}

_VERSIONED_USE = re.compile(
    r"(\buses:\s*)([\w.-]+/[\w./-]+)@(v\d+(?:\.\d+)*)(?:[ \t]+#[^\n]*)?(?=[ \t]*$)",
    re.MULTILINE,
)


def pin_workflow_actions(source):
    """Pin supported version tags without downgrading a newer release."""
    def replace(match):
        prefix, action, version = match.groups()
        pin = ACTION_PINS.get(action)
        if pin is None:
            return match.group(0)
        target, sha = pin
        requested = tuple(int(part) for part in version[1:].split("."))
        available = tuple(int(part) for part in target[1:].split("."))
        if requested > available:
            return match.group(0)
        return f"{prefix}{action}@{sha} # {target}"

    return _VERSIONED_USE.sub(replace, source)
