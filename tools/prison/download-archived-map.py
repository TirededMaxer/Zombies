#!/usr/bin/env python3
"""Fetch the identified public archive file; verify MEGA MAC, SHA256 and ZIP CRC.

Requires cryptography. No account, cookies or Minecraft client is used.
"""
import base64
import hashlib
import io
import json
from pathlib import Path
import struct
import urllib.request
import zipfile
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes

ROOT = Path(__file__).resolve().parents[2]
FOLDER = 'zigm2SIb'
PUBLIC_FOLDER_KEY = 'tYUOFzpdng-PBsOx5cr85Q'
HANDLE = 'KuxGxbQD'
EXPECTED_SHA = '43bbf131933d77096cf1ba624d75455d3248c5df03d0298be1187c74e2b0eb50'


def b64(value):
    return base64.urlsafe_b64decode(value + '=' * (-len(value) % 4))


def crypt(key, data, mode, encrypt=False):
    cipher = Cipher(algorithms.AES(key), mode)
    op = cipher.encryptor() if encrypt else cipher.decryptor()
    return op.update(data) + op.finalize()


def api(action):
    request = urllib.request.Request(
        'https://g.api.mega.co.nz/cs?id=733923&n=' + FOLDER,
        data=json.dumps([action]).encode(), headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(request, timeout=60) as response:
        result = json.load(response)[0]
    if not isinstance(result, dict):
        raise ValueError('Public archive API returned ' + str(result))
    return result


nodes = api({'a': 'f', 'c': 1, 'r': 1, 'ca': 1})['f']
node = next(n for n in nodes if n['h'] == HANDLE)
file_key = crypt(b64(PUBLIC_FOLDER_KEY), b64(node['k'].split(':')[-1]), modes.ECB())
aes_key = bytes(a ^ b for a, b in zip(file_key[:16], file_key[16:]))
attributes = crypt(aes_key, b64(node['a']), modes.CBC(bytes(16))).rstrip(b'\0')
assert attributes.startswith(b'MEGA') and json.loads(attributes[4:])['n'] == 'Prison.zip'
download = api({'a': 'g', 'g': 1, 'n': HANDLE})
assert node['s'] == download['s'] == 356954
with urllib.request.urlopen(download['g'], timeout=60) as response:
    encrypted = response.read(node['s'] + 1)
assert len(encrypted) == node['s']
data = crypt(aes_key, encrypted, modes.CTR(file_key[16:24] + bytes(8)))

offset = 0
chunk_size = 131072
mac = bytes(16)
while offset < len(data):
    chunk = data[offset:offset + chunk_size]
    chunk += bytes(-len(chunk) % 16)
    chunk_mac = crypt(aes_key, chunk, modes.CBC(file_key[16:24] * 2), True)[-16:]
    mac = crypt(aes_key, bytes(a ^ b for a, b in zip(mac, chunk_mac)), modes.ECB(), True)
    offset += chunk_size
    chunk_size = min(chunk_size + 131072, 1048576)
a, b, c, d = struct.unpack('>4I', mac)
assert struct.pack('>2I', a ^ b, c ^ d) == file_key[24:32], 'MEGA integrity check failed'
assert hashlib.sha256(data).hexdigest() == EXPECTED_SHA, 'Archive version changed; inspect before adopting'
with zipfile.ZipFile(io.BytesIO(data)) as archive:
    assert archive.testzip() is None
target = ROOT / 'docs/research/prison/assets/Prison.zip'
target.parent.mkdir(parents=True, exist_ok=True)
target.write_bytes(data)
report = dict(source_url='https://mega.nz/folder/' + FOLDER + '#' + PUBLIC_FOLDER_KEY,
              file_handle=HANDLE, archive_bytes=len(data), archive_sha256=EXPECTED_SHA,
              archive_node_timestamp=node['ts'], mega_file_mac_verified=True, zip_crc_verified=True)
evidence = ROOT / 'docs/research/prison/extracted/download-integrity.json'
evidence.parent.mkdir(parents=True, exist_ok=True)
evidence.write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps(report))
