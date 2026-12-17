"""Extract registered route names from Kotlin Navigation 3 hosts."""

import re


def route_names(source: str) -> set[str]:
    return {entry.rsplit('.', 1)[-1] for entry in re.findall(r'entry<([\w.]+)>', source)}
