#!/usr/bin/env python3
"""Local dev server for resource packs: static files with HTTP Range (resumable
downloads), ETag / Last-Modified (so clients can validate a resume), HEAD and
basic access logging. Serves ./public by default.

DEV ONLY - the packs contain unlicensed Quran data; it binds to localhost by default.

    /usr/bin/python3 dev_server.py                 # 127.0.0.1:8080
    /usr/bin/python3 dev_server.py --port 9000 --dir public
    /usr/bin/python3 dev_server.py --throttle 2    # simulate a slow link (MB/s)
"""
from __future__ import annotations

import argparse
import email.utils
import hashlib
import mimetypes
import os
import re
import sys
import time
from functools import partial
from http import HTTPStatus
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

CHUNK = 64 * 1024


class RangeHandler(SimpleHTTPRequestHandler):
    throttle_bps = 0  # bytes per second, 0 = unlimited

    def log_request(self, code="-", size="-"):
        rng = self.headers.get("Range")
        self.log_message('"%s" %s %s%s', self.requestline, str(code), str(size), f" range={rng}" if rng else "")

    def end_headers(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Accept-Ranges", "bytes")
        super().end_headers()

    def _etag(self, st: os.stat_result) -> str:
        return '"' + hashlib.sha1(f"{st.st_size}-{st.st_mtime_ns}".encode()).hexdigest()[:16] + '"'

    def send_head(self):  # noqa: C901 - mirrors SimpleHTTPRequestHandler.send_head
        path = self.translate_path(self.path)
        if os.path.isdir(path):
            return super().send_head()
        try:
            f = open(path, "rb")
        except OSError:
            self.send_error(HTTPStatus.NOT_FOUND, "File not found")
            return None
        st = os.fstat(f.fileno())
        size = st.st_size
        etag = self._etag(st)
        last_modified = email.utils.formatdate(st.st_mtime, usegmt=True)
        ctype = "application/json" if path.endswith(".json") else (mimetypes.guess_type(path)[0] or "application/octet-stream")

        if self.headers.get("If-None-Match") == etag:
            f.close()
            self.send_response(HTTPStatus.NOT_MODIFIED)
            self.send_header("ETag", etag)
            self.end_headers()
            return None

        start, end = 0, size - 1
        partial_ok = False
        range_header = self.headers.get("Range")
        if_range = self.headers.get("If-Range")
        if range_header and (not if_range or if_range in (etag, last_modified)):
            m = re.fullmatch(r"bytes=(\d*)-(\d*)", range_header.strip())
            if m and (m.group(1) or m.group(2)):
                if m.group(1):
                    start = int(m.group(1))
                    end = int(m.group(2)) if m.group(2) else size - 1
                else:  # suffix range: last N bytes
                    start = max(size - int(m.group(2)), 0)
                end = min(end, size - 1)
                if start > end or start >= size:
                    f.close()
                    self.send_response(HTTPStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    self.send_header("Content-Range", f"bytes */{size}")
                    self.end_headers()
                    return None
                partial_ok = True

        self.send_response(HTTPStatus.PARTIAL_CONTENT if partial_ok else HTTPStatus.OK)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(end - start + 1))
        if partial_ok:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.send_header("ETag", etag)
        self.send_header("Last-Modified", last_modified)
        # The manifest must be revalidated; packs are immutable (version in the name).
        self.send_header("Cache-Control", "no-cache" if path.endswith(".json") else "public, max-age=31536000, immutable")
        self.end_headers()
        f.seek(start)
        self._remaining = end - start + 1
        return f

    def copyfile(self, source, outputfile):
        remaining = getattr(self, "_remaining", None)
        while remaining is None or remaining > 0:
            buf = source.read(CHUNK if remaining is None else min(CHUNK, remaining))
            if not buf:
                break
            outputfile.write(buf)
            if remaining is not None:
                remaining -= len(buf)
            if self.throttle_bps:
                time.sleep(len(buf) / self.throttle_bps)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    # Localhost by default: the packs hold unlicensed data. Use --host 0.0.0.0 only on a trusted LAN.
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=8080)
    ap.add_argument("--dir", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "public"))
    ap.add_argument("--throttle", type=float, default=0, help="limit to N MB/s per download")
    args = ap.parse_args()
    RangeHandler.throttle_bps = int(args.throttle * 1_000_000)
    server = ThreadingHTTPServer((args.host, args.port), partial(RangeHandler, directory=args.dir))
    print(f"serving {args.dir} on http://{args.host}:{args.port} (Range enabled)", file=sys.stderr)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
