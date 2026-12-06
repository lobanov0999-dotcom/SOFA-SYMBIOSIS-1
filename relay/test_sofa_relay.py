import datetime as dt
import unittest

from relay.sofa_relay import validate_request


class RelayRequestValidationTests(unittest.TestCase):
    def setUp(self):
        self.now = dt.datetime(2026, 12, 6, 12, 1, tzinfo=dt.timezone.utc)
        self.envelope = {
            "protocol": "SOFA-LINK/1.0",
            "messageId": "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
            "conversationId": "d4e7c5c8-9f41-4f3a-9e2a-1a1f3b5c7d90",
            "correlationId": None,
            "from": "android-local",
            "to": "cloud-runtime",
            "kind": "CHAT_REQUEST",
            "createdAt": "2026-12-06T12:00:00Z",
            "expiresAt": "2026-12-06T12:10:00Z",
            "privacy": "CLOUD_ALLOWED",
            "approvalRef": "single-use:8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
            "payload": {"content_type": "text/plain", "text": "hello"},
        }

    def test_accepts_valid_scoped_chat_request(self):
        result = validate_request(self.envelope, self.now)
        self.assertEqual(result["text"], "hello")
        self.assertEqual(result["message_id"], self.envelope["messageId"])

    def test_rejects_local_only_content(self):
        request = dict(self.envelope, privacy="LOCAL_ONLY")
        with self.assertRaises(ValueError):
            validate_request(request, self.now)

    def test_rejects_wrong_route(self):
        request = dict(self.envelope, to="another-peer")
        with self.assertRaises(ValueError):
            validate_request(request, self.now)

    def test_rejects_missing_scoped_approval(self):
        request = dict(self.envelope, approvalRef=None)
        with self.assertRaises(ValueError):
            validate_request(request, self.now)

    def test_rejects_malformed_approval_uuid(self):
        request = dict(self.envelope, approvalRef="single-use:not-a-uuid")
        with self.assertRaises(ValueError):
            validate_request(request, self.now)

    def test_rejects_expired_request(self):
        request = dict(self.envelope, expiresAt="2026-12-06T12:00:30Z")
        with self.assertRaises(ValueError):
            validate_request(request, self.now)

    def test_rejects_expiry_window_over_ten_minutes(self):
        request = dict(self.envelope, expiresAt="2026-12-06T12:11:00Z")
        with self.assertRaises(ValueError):
            validate_request(request, self.now)

    def test_rejects_timezone_free_timestamp(self):
        request = dict(self.envelope, createdAt="2026-12-06T12:00:00")
        with self.assertRaises(ValueError):
            validate_request(request, self.now)

    def test_rejects_oversized_text(self):
        request = dict(self.envelope, payload={"content_type": "text/plain", "text": "x" * 60_001})
        with self.assertRaises(ValueError):
            validate_request(request, self.now)


if __name__ == "__main__":
    unittest.main()
