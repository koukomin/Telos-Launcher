"""Shared rules for Android translation resources."""

FORMAT_TOKEN_PATTERN = r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]|\{(?:name|ext|total|n(?::\d+)?)\}"


def locale_folder(locale: str, *, appops: bool) -> str:
    if appops:
        if locale == "zh-rCN":
            return "values-b+zh+Hans"
        if locale == "zh-rTW":
            return "values-b+zh+Hant"
    return "values-" + locale
