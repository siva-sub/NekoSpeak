"""Offline regression checks: python3 -m unittest discover -s tools/models -p 'test_*.py'."""
import hashlib
from http.client import HTTPMessage
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

from tools.models.fetch_models import fetch, valid


class Response(BytesIO):
    def __init__(self, data, status=200, content_range=None):
        super().__init__(data)
        self.status = status
        self.headers = {"Content-Range": content_range} if content_range else {}


class FetchModelsTest(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.target = Path(self.temp.name) / "bundle" / "config.json"
        self.partial = self.target.with_name("config.json.part")
        self.data = b'{"model":"test"}'
        self.artifact = {
            "url": "https://example.invalid/config.json",
            "size": len(self.data),
            "sha256": hashlib.sha256(self.data).hexdigest(),
        }

    def stage_partial(self, data):
        self.partial.parent.mkdir(parents=True, exist_ok=True)
        self.partial.write_bytes(data)

    def assert_promoted(self):
        self.assertTrue(valid(self.target, self.artifact))
        self.assertFalse(self.partial.exists())

    def test_small_file_is_valid_and_verified_file_is_not_downloaded_again(self):
        with patch("tools.models.fetch_models.urlopen", return_value=Response(self.data)) as request:
            fetch(self.artifact, self.target)
            fetch(self.artifact, self.target)
            request.assert_called_once()
        self.assert_promoted()

    def test_truncated_download_resumes_exact_range(self):
        cut = 5
        responses = [Response(self.data[:cut]), Response(self.data[cut:], 206, f"bytes {cut}-{len(self.data)-1}/{len(self.data)}")]
        with patch("tools.models.fetch_models.urlopen", side_effect=responses) as request:
            fetch(self.artifact, self.target)
        self.assertEqual(request.call_args_list[1].args[0].get_header("Range"), "bytes=5-")
        self.assert_promoted()

    def test_server_ignoring_range_replaces_partial_instead_of_appending(self):
        self.stage_partial(b"wrong")
        with patch("tools.models.fetch_models.urlopen", return_value=Response(self.data)):
            fetch(self.artifact, self.target)
        self.assert_promoted()

    def test_completed_partial_promotes_without_network(self):
        self.stage_partial(self.data)
        with patch("tools.models.fetch_models.urlopen") as request:
            fetch(self.artifact, self.target)
            request.assert_not_called()
        self.assert_promoted()

    def test_wrong_hash_is_never_promoted(self):
        with patch("tools.models.fetch_models.urlopen", side_effect=[Response(b"x" * len(self.data)) for _ in range(3)]):
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                fetch(self.artifact, self.target)
        self.assertFalse(self.target.exists())
        self.assertFalse(self.partial.exists())

    def test_oversize_response_is_never_promoted(self):
        with patch("tools.models.fetch_models.urlopen", side_effect=[Response(self.data + b"x") for _ in range(3)]):
            with self.assertRaisesRegex(ValueError, "exceeds pinned size"):
                fetch(self.artifact, self.target)
        self.assertFalse(self.target.exists())

    def test_invalid_content_range_is_never_appended_or_promoted(self):
        self.stage_partial(self.data[:5])
        with patch("tools.models.fetch_models.urlopen", side_effect=[Response(self.data[5:], 206, "bytes 0-9/99") for _ in range(3)]):
            with self.assertRaisesRegex(ValueError, "Content-Range"):
                fetch(self.artifact, self.target)
        self.assertEqual(self.partial.read_bytes(), self.data[:5])
        self.assertFalse(self.target.exists())

    def test_range_not_satisfiable_restarts_from_zero(self):
        self.stage_partial(self.data[:5])
        error = HTTPError(self.artifact["url"], 416, "Range", HTTPMessage(), None)
        with patch("tools.models.fetch_models.urlopen", side_effect=[error, Response(self.data)]) as request:
            fetch(self.artifact, self.target)
        self.assertIsNone(request.call_args_list[1].args[0].get_header("Range"))
        self.assert_promoted()

    def test_not_found_is_not_retried(self):
        error = HTTPError(self.artifact["url"], 404, "Not found", HTTPMessage(), None)
        with patch("tools.models.fetch_models.urlopen", side_effect=error) as request:
            with self.assertRaises(HTTPError):
                fetch(self.artifact, self.target)
            request.assert_called_once()
        self.assertFalse(self.target.exists())

    def test_interruption_preserves_partial_and_is_not_swallowed(self):
        class InterruptedResponse(Response):
            def read(inner, size: int | None = -1, /) -> bytes:
                if inner.tell():
                    raise KeyboardInterrupt()
                return super().read(5)
        with patch("tools.models.fetch_models.urlopen", return_value=InterruptedResponse(self.data)):
            with self.assertRaises(KeyboardInterrupt):
                fetch(self.artifact, self.target)
        self.assertEqual(self.partial.read_bytes(), self.data[:5])
        self.assertFalse(self.target.exists())

    def test_corrupt_existing_file_is_replaced_only_after_verification(self):
        self.target.parent.mkdir(parents=True)
        self.target.write_bytes(b"corrupt")
        with patch("tools.models.fetch_models.urlopen", return_value=Response(self.data)):
            fetch(self.artifact, self.target)
        self.assert_promoted()


if __name__ == "__main__":
    unittest.main()
