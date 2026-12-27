import os
import tempfile
import unittest
from ipaddress import IPv4Address
from unittest.mock import Mock, patch

import atlas_access as atlas

IP = IPv4Address("192.0.2.1")
OWNER = "JobTracker-123-1"


class AccessTest(unittest.TestCase):
    @patch("atlas_access.time.sleep")
    def test_create_wait_and_cleanup(self, sleep):
        api = Mock(side_effect=[
            {"results": [], "totalCount": 0}, {}, {"STATUS": "PENDING"},
            {"STATUS": "ACTIVE"}, {"comment": OWNER, "deleteAfterDate": "later"}, {}
        ])
        with tempfile.NamedTemporaryFile() as output, patch.dict(os.environ, GITHUB_OUTPUT=output.name):
            atlas.allow(api, IP, OWNER)
            self.assertEqual(output.read(), b"created_ip=192.0.2.1\n")
        sleep.assert_called_once_with(5)
        entry = api.call_args_list[1].args[2][0]
        self.assertIn("deleteAfterDate", entry)
        self.assertEqual(entry["comment"], OWNER)
        atlas.cleanup(api, IP, OWNER)
        api.assert_called_with("/192.0.2.1", "DELETE")

    def test_existing_network(self):
        api = Mock(side_effect=[{"results": [{"cidrBlock": "192.0.2.0/24"}]}, {"STATUS": "ACTIVE"}])
        atlas.allow(api, IP, OWNER)
        api.assert_called_with("/192.0.2.0%2F24/status")
        self.assertEqual(api.call_count, 2)

    def test_changed_rule(self):
        api = Mock(return_value={"comment": "someone else", "deleteAfterDate": "later"})
        atlas.cleanup(api, IP, OWNER)
        self.assertEqual(api.call_count, 1)

    def test_failed_activation(self):
        api = Mock(side_effect=[{"results": [{"ipAddress": str(IP)}]}, {"STATUS": "FAILED"}])
        with self.assertRaises(SystemExit):
            atlas.allow(api, IP, OWNER)
