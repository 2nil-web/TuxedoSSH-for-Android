#!/usr/bin/env python3
"""
Génère de vraies clés privées (sans/avec phrase secrète, formats OpenSSH, PEM classique et PKCS#8)
puis vérifie que KeyFormat.isEncrypted les classe correctement.

    python3 tools/gen_keys.py <dossier_de_sortie> <commande_java_KeyCheck...>
    ex. : python3 tools/gen_keys.py /tmp/keys java -cp out:kotlin-stdlib.jar KeyCheckKt

Nécessite le module Python « cryptography ». Les clés produites sont des clés de test jetables.
"""
import os
import subprocess
import sys

from cryptography.hazmat.primitives import serialization as s
from cryptography.hazmat.primitives.asymmetric import ec, ed25519, rsa

out = sys.argv[1]
cmd = sys.argv[2:]
os.makedirs(out, exist_ok=True)
PW = b"phrase-de-test"
enc = s.BestAvailableEncryption(PW)
none = s.NoEncryption()

keys = {
    "ed25519": ed25519.Ed25519PrivateKey.generate(),
    "rsa": rsa.generate_private_key(public_exponent=65537, key_size=2048),
    "ecdsa": ec.generate_private_key(ec.SECP256R1()),
}
Fmt = s.PrivateFormat
cases = []  # (nom, format, chiffrement, attendu)
for name in keys:
    cases.append((f"{name}_openssh_clair", Fmt.OpenSSH, none, False))
    cases.append((f"{name}_openssh_chiffree", Fmt.OpenSSH, enc, True))
    cases.append((f"{name}_pkcs8_clair", Fmt.PKCS8, none, False))
    cases.append((f"{name}_pkcs8_chiffree", Fmt.PKCS8, enc, True))
for name in ("rsa", "ecdsa"):
    cases.append((f"{name}_pem_clair", Fmt.TraditionalOpenSSL, none, False))
    cases.append((f"{name}_pem_chiffree", Fmt.TraditionalOpenSSL, enc, True))

expected = {}
for name, fmt, e, want in cases:
    key = keys[name.split("_")[0]]
    path = os.path.join(out, name)
    with open(path, "wb") as f:
        f.write(key.private_bytes(s.Encoding.PEM, fmt, e))
    expected[path] = want

res = subprocess.run(cmd + list(expected), capture_output=True, text=True)
if res.returncode != 0:
    print(res.stderr)
    sys.exit(2)
bad = 0
for line in res.stdout.splitlines():
    path, got = line.split("\t")
    ok = (got == "true") == expected[path]
    bad += not ok
    first = open(path).readline().strip()
    print(f"{'OK   ' if ok else 'ÉCHEC'} {os.path.basename(path):28} attendu={expected[path]!s:5} obtenu={got:5} {first}")
print(f"{len(expected)} clés, {bad} échec(s)")
sys.exit(1 if bad else 0)
