"""Check the public gateway defaults without reading or writing user credentials."""
import os
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "gateway"))
import config


class GatewaySettingsTests(unittest.TestCase):
    def enabled(self, env, settings):
        with patch.dict(os.environ, env, clear=True), patch.object(
            config, "load_app_settings", return_value=settings
        ):
            return config.lan_no_auth()

    def test_requires_token_by_default(self):
        self.assertFalse(self.enabled({}, {}))
        self.assertFalse(self.enabled({"GW_LAN_NO_AUTH": "invalid"}, {}))

    def test_explicit_opt_in(self):
        self.assertTrue(self.enabled({"GW_LAN_NO_AUTH": "1"}, {}))
        self.assertFalse(self.enabled({"GW_LAN_NO_AUTH": "0"}, {}))

    def test_saved_settings_take_priority(self):
        self.assertFalse(self.enabled({"GW_LAN_NO_AUTH": "1"}, {"lan_no_auth": False}))
        self.assertTrue(self.enabled({"GW_LAN_NO_AUTH": "0"}, {"lan_no_auth": True}))


if __name__ == "__main__":
    unittest.main()
