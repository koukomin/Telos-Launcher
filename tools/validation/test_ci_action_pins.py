import unittest

from ci_action_pins import ACTION_PINS, pin_workflow_actions


class CIActionPinTests(unittest.TestCase):
    def test_legacy_setup_node_uses_verified_node_24_pin(self):
        tag, sha = ACTION_PINS["actions/setup-node"]
        self.assertEqual(
            pin_workflow_actions("      - uses: actions/setup-node@v4 # old\n"),
            f"      - uses: actions/setup-node@{sha} # {tag}\n",
        )

    def test_newer_major_and_patch_releases_are_preserved(self):
        for tag in ("v100", "v7.99.0"):
            workflow = f"  - uses: actions/setup-node@{tag}\n"
            self.assertEqual(pin_workflow_actions(workflow), workflow)

    def test_existing_commit_pin_and_unsupported_action_are_preserved(self):
        _, sha = ACTION_PINS["actions/setup-node"]
        workflow = f"  - uses: actions/setup-node@{sha}\n  - uses: example/action@v1\n"
        self.assertEqual(pin_workflow_actions(workflow), workflow)
