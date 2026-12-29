#!/usr/bin/env python3
"""Every APK and APEX in signed target files: is it signed, and by whom?

Usage: check_signatures.py <signed-target_files.zip> <aosp tree> <certs dir> [<unsigned target_files.zip>]
Fails if one is unsigned, or signed with a key whose private half is in the AOSP tree (public test keys).
With the unsigned zip it also fails if signing broke who-matches-whom: apps that shared a certificate must
still share one, and each app must keep its SELinux seinfo (mac_permissions.xml), or it can't start.
"""
import collections, concurrent.futures, glob, hashlib, os, re, ssl, subprocess, sys, tempfile, zipfile

tf, tree, certs = sys.argv[1:4]   # the unsigned zip lists the test keys the build used
def digest(pem):
    text = open(pem, errors="ignore").read()
    m = re.search(r"-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----", text, re.S)
    return hashlib.sha256(ssl.PEM_cert_to_DER_cert(m.group(0))).hexdigest() if m else None

ours = {digest(p): os.path.relpath(p, certs)[:-9] for p in glob.glob(certs + "/**/*.x509.pem", recursive=True)}
# Every certificate the build itself used, plus the standard AOSP ones: all of them are public.
z = zipfile.ZipFile(tf)
used = glob.glob(f"{tree}/build/make/target/product/security/*.x509.pem")
for src in [z] + ([zipfile.ZipFile(sys.argv[4])] if len(sys.argv) > 4 else []):
    for meta in ("META/apkcerts.txt", "META/apexkeys.txt"):
        if meta in src.namelist():
            used += [f"{tree}/{c}" for c in set(re.findall(r'certificate="([^"]+\.x509\.pem)"', src.read(meta).decode()))]
test = {digest(p): os.path.relpath(p, tree) for p in used if os.path.isfile(p)}
print(f"known: {len(ours)} release certificates, {len(test)} public test certificates")

names = [n for n in z.namelist() if re.search(r"\.(apk|apex|capex)$", n) and not n.startswith(("DATA/", "IMAGES/", "RADIO/"))]
jar = f"{tree}/prebuilts/sdk/tools/linux/lib/apksigner.jar"
def check(n, tf=tf):
    """[(name, exit code, certificate digest, message)] for the file, and for the apps inside an APEX."""
    out = []
    with tempfile.TemporaryDirectory() as d:
        f = d + "/x" + os.path.splitext(n)[1]
        open(f, "wb").write(zipfile.ZipFile(tf).read(n))
        out.append((n, *verify(f)))
        if not n.endswith(".apk"):
            a = f
            if n.endswith(".capex"):
                a = d + "/original.apex"; open(a, "wb").write(zipfile.ZipFile(f).read("original_apex"))
            bin = f"{tree}/out/host/linux-x86/bin"
            tools = ["--debugfs_path", f"{bin}/debugfs_static", "--fsckerofs_path", f"{bin}/fsck.erofs"]
            e = subprocess.run([f"{bin}/deapexer", *tools, "extract", a, d + "/in"], capture_output=True, text=True)
            if e.returncode: out.append((n + " (contents)", 1, None, e.stderr[-200:]))
            for p in glob.glob(d + "/in/**/*.apk", recursive=True):
                out.append((n + "!" + os.path.relpath(p, d + "/in"), *verify(p)))
    return out

def verify(path):
    r = subprocess.run(["java", "-Xmx512m", "-jar", jar, "verify", "--min-sdk-version", "35", "--print-certs", path], capture_output=True, text=True)
    d = re.search(r"certificate SHA-256 digest: ([0-9a-f]{64})", r.stdout)
    return r.returncode, d and d.group(1), (r.stderr or r.stdout).strip()[:200]

bad, who = [], collections.Counter()
with concurrent.futures.ThreadPoolExecutor(8) as ex:
    results = [x for group in ex.map(check, names) for x in group]
    for n, rc, d, msg in results:
        if rc or not d: bad.append(f"NOT VERIFIED  {n}: {msg}")
        # An empty CTS placeholder, prebuilt by AOSP: apexd only accepts it exactly as it is.
        elif d in test and n.startswith("SYSTEM/apex/com.android.apex.cts.shim.apex"): who["AOSP CTS placeholder (as intended)"] += 1
        elif d in test: bad.append(f"TEST KEY      {n}: {test[d]}")
        elif d in ours: who["release:" + (ours[d].split("/")[0])] += 1
        else: who["maker's own signature"] += 1; print(f"  own signature  {n}  {d[:16]}")
        if "Franklin" in n: print(f"  {n}: {ours.get(d, d)}")
def seinfo(zf):
    """certificate digest -> seinfo, from every mac_permissions.xml"""
    m = {}
    for n in zf.namelist():
        if n.endswith("mac_permissions.xml"):
            for sig, body in re.findall(r'<signer signature="([0-9a-fA-F]+)"\s*>(.*?)</signer>', zf.read(n).decode(), re.S):
                m[hashlib.sha256(bytes.fromhex(sig)).hexdigest()] = re.search(r'seinfo value="([^"]+)"', body).group(1)
    return m

if len(sys.argv) > 4:
    uz = zipfile.ZipFile(sys.argv[4]); have = set(uz.namelist())
    with concurrent.futures.ThreadPoolExecutor(8) as ex:
        before = {x[0]: x[2] for g in ex.map(lambda n: check(n, sys.argv[4]), [n for n in names if n in have]) for x in g}
    old_se, new_se, moved, labelled = seinfo(uz), seinfo(z), {}, 0
    for n, rc, d, msg in results:
        o = before.get(n)
        if not o or not d: bad.append(f"NOT COMPARED  {n}"); continue
        if n.endswith(".apk") and "com.android.apex.cts.shim.apex" not in n:   # keeps its test key on purpose
            if old_se.get(o) != new_se.get(d): bad.append(f"SEINFO        {n}: was {old_se.get(o)}, now {new_se.get(d)}")
            labelled += o in old_se
            if moved.setdefault(o, (d, n))[0] != d: bad.append(f"SPLIT KEY     {n}: shared a certificate with {moved[o][1]}, no longer does")
    print(f"compared with the unsigned build: {len(before)} files, {labelled} apps with their own seinfo")
for k, v in sorted(who.items()): print(f"{v:4}  {k}")
print("\n".join(bad)); print(f"{len(results)} files, {len(bad)} problems")
sys.exit(1 if bad else 0)
