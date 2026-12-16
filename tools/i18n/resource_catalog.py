"""Shared location of the launcher resource catalog for manual i18n tools."""

import os

RESOURCE_ROOT = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), '..', '..', 'core', 'i18n', 'src', 'main', 'res'
)
