#!/usr/bin/env python3
"""Local FTP server for testing FtpClient (pyftpdlib)."""
import os
import sys
import tempfile

sys.path.insert(0, "/tmp/pylibs")
from pyftpdlib.authorizers import DummyAuthorizer
from pyftpdlib.handlers import FTPHandler
from pyftpdlib.servers import FTPServer

root = tempfile.mkdtemp(prefix="laci-ftp-root-")
with open(os.path.join(root, "hello.txt"), "w") as f:
    f.write("hello laci\n")

authorizer = DummyAuthorizer()
authorizer.add_user("testuser", "testpass123", root, perm="elradfmwMT")
authorizer.add_anonymous(root, perm="elr")

handler = FTPHandler
handler.authorizer = authorizer
handler.passive_ports = range(40000, 40100)

port = int(sys.argv[1]) if len(sys.argv) > 1 else 2121
server = FTPServer(("127.0.0.1", port), handler)
print("FTP root:", root, "port:", port, flush=True)
server.serve_forever()
