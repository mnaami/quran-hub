"""Range / ETag behaviour of dev_server.py (stdlib only)."""
import os
import tempfile
import threading
import unittest
import urllib.request
from functools import partial
from http.server import ThreadingHTTPServer

from dev_server import RangeHandler


class DevServerTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.dir = tempfile.mkdtemp()
        cls.data = os.urandom(200_000)
        with open(os.path.join(cls.dir, "pack.zip"), "wb") as f:
            f.write(cls.data)
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), partial(RangeHandler, directory=cls.dir))
        cls.base = f"http://127.0.0.1:{cls.server.server_address[1]}"
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()

    def get(self, headers=None):
        return urllib.request.urlopen(urllib.request.Request(self.base + "/pack.zip", headers=headers or {}))

    def test_full_download(self):
        r = self.get()
        self.assertEqual(r.status, 200)
        self.assertEqual(r.headers["Accept-Ranges"], "bytes")
        self.assertEqual(r.read(), self.data)

    def test_resume_from_offset(self):
        etag = self.get().headers["ETag"]
        r = self.get({"Range": "bytes=150000-", "If-Range": etag})
        self.assertEqual(r.status, 206)
        self.assertEqual(r.headers["Content-Range"], f"bytes 150000-199999/{len(self.data)}")
        self.assertEqual(r.read(), self.data[150000:])

    def test_stale_if_range_sends_whole_file(self):
        r = self.get({"Range": "bytes=150000-", "If-Range": '"stale"'})
        self.assertEqual(r.status, 200)
        self.assertEqual(len(r.read()), len(self.data))

    def test_unsatisfiable_range(self):
        with self.assertRaises(urllib.error.HTTPError) as e:
            self.get({"Range": "bytes=999999-"})
        self.assertEqual(e.exception.code, 416)


if __name__ == "__main__":
    unittest.main()
