#!/usr/bin/env python3
import importlib.util
import unittest

spec = importlib.util.spec_from_file_location('release_version', 'tools/release-version.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

class ReleaseVersionTest(unittest.TestCase):
    props = {'versionName': '1.43.82', 'versionCode': '2026110506'}

    def test_matching_tag_publishes(self):
        self.assertEqual(module.validate(self.props, 'push', 'refs/tags/v1.43.82', ['v1.0.66', 'v1.43.81']), ('v1.43.82', True))

    def test_mismatched_or_old_tag_fails(self):
        for ref, tags in [('refs/tags/v1.0.67', []), ('refs/tags/v1.43.82', ['v1.43.83'])]:
            with self.assertRaises(ValueError):
                module.validate(self.props, 'push', ref, tags)

    def test_main_version_push_publishes(self):
        self.assertEqual(module.validate(self.props, 'push', 'refs/heads/main', ['v1.43.81']), ('v1.43.82', True))
        with self.assertRaises(ValueError):
            module.validate(self.props, 'push', 'refs/heads/topic', [])

    def test_dispatch_requires_main_or_matching_tag(self):
        for ref in ('refs/heads/topic', 'refs/heads/main-other', 'refs/tags/v1.43.81', 'v1.43.81'):
            with self.assertRaises(ValueError):
                module.validate(self.props, 'workflow_dispatch', ref, [])
        for ref in ('refs/heads/main', 'main', 'refs/tags/v1.43.82', 'v1.43.82'):
            self.assertTrue(module.validate(self.props, 'workflow_dispatch', ref, [])[1])

    def test_pr_never_publishes(self):
        self.assertFalse(module.validate(self.props, 'pull_request', 'refs/pull/1/merge', [])[1])

    def test_same_commit_published_release_is_allowed(self):
        self.assertEqual(
            module.validate(self.props, 'push', 'refs/tags/v1.43.82', ['v1.43.81', 'v1.43.82']),
            ('v1.43.82', True),
        )

    def test_bad_version_or_code_fails(self):
        for props in [dict(self.props, versionName='1.2'), dict(self.props, versionCode='0')]:
            with self.assertRaises(ValueError):
                module.validate(props, 'pull_request', '', [])

    def test_existing_tag_on_different_commit_fails_instead_of_retagging(self):
        with self.assertRaises(ValueError):
            module.check_tag_target('v1.46.92', ['v1.46.91', 'v1.46.92'], '10b24c9b9', 'bd319c7d8')
        module.check_tag_target('v1.46.92', ['v1.46.91', 'v1.46.92'], 'bd319c7d8', 'bd319c7d8')
        module.check_tag_target('v1.46.94', ['v1.46.92', 'v1.46.93'], '473c009f1', None)

    def test_host_tags_do_not_change_android_version_ordering(self):
        tags = ['v1.43.81', 'desktop-v2.0.200-' + 'a' * 40, 'linux-de-v2.0.300-' + 'b' * 40]
        self.assertEqual(module.release_versions(tags), [(1, 43, 81)])
        self.assertEqual(module.validate(self.props, 'push', 'refs/tags/v1.43.82', tags), ('v1.43.82', True))

    def test_is_version_ahead_of_tags(self):
        self.assertTrue(module.is_version_ahead_of_tags('1.46.94', ['v1.46.92', 'v1.46.93', 'sip-libs']))
        self.assertFalse(module.is_version_ahead_of_tags('1.46.93', ['v1.46.92', 'v1.46.93']))
        self.assertFalse(module.is_version_ahead_of_tags('1.46.92', ['v1.46.92', 'v1.46.93']))
        self.assertFalse(module.is_version_ahead_of_tags('1.46.94', []))


if __name__ == '__main__':
    unittest.main()
