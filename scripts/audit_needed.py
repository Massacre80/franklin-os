#!/usr/bin/env python3
"""Static audit: every ELF under vendor/ and odm/ in the built franklin image must have all DT_NEEDED libraries
resolvable by the vendor linker namespace: /odm/lib, /vendor/lib (+ hw, egl subdirs for dlopen'd modules
are not search paths, but NEEDED from them still resolve via vendor/lib), or an LLNDK library from system.
Usage: audit_needed.py <product out dir> <readelf>"""
import os, subprocess, sys, glob

O, READELF = sys.argv[1], sys.argv[2]
# vendor default linker namespace search.paths (hw/ and egl/ included)
search = [O + d for d in ('/odm/lib/hw', '/odm/lib/egl', '/odm/lib', '/vendor/lib/hw', '/vendor/lib/egl', '/vendor/lib')]
llndk = set()
for f in glob.glob(O + '/system/etc/llndk.libraries*.txt') + glob.glob(O + '/apex/*/etc/llndk.libraries*.txt'):
    llndk |= set(l.strip() for l in open(f) if l.strip())
if not llndk:
    # fall back to the soong-generated list
    for f in glob.glob(os.path.dirname(O.rstrip('/')) + '/../../soong/**/llndk.libraries.txt', recursive=True):
        llndk |= set(l.strip() for l in open(f) if l.strip())
# libraries the vendor namespace gets from runtime APEX / system regardless of the list file location
llndk |= {'libc.so', 'libm.so', 'libdl.so', 'libdl_android.so', 'ld-android.so'}

def is_elf(p):
    try:
        with open(p, 'rb') as fh:
            return fh.read(4) == b'\x7fELF'
    except OSError:
        return False

roots = [O + '/vendor', O + '/odm']
problems = {}
n = 0
for r in roots:
    for dp, dn, fn in os.walk(r):
        if '/lib64' in dp or '/firmware' in dp:
            continue
        for f in fn:
            p = os.path.join(dp, f)
            if os.path.islink(p) or not is_elf(p):
                continue
            n += 1
            out = subprocess.run([READELF, '-d', p], capture_output=True, text=True).stdout
            for line in out.splitlines():
                if '(NEEDED)' in line:
                    lib = line.split('[')[1].split(']')[0]
                    if lib in llndk:
                        continue
                    if any(os.path.exists(os.path.join(s, lib)) for s in search):
                        continue
                    problems.setdefault(lib, []).append(os.path.relpath(p, O))
print('ELF files checked: %d   LLNDK entries known: %d' % (n, len(llndk)))
print('unresolved NEEDED libraries: %d' % len(problems))
for lib, users in sorted(problems.items()):
    print('  %-45s <- %s%s' % (lib, ', '.join(users[:4]), ' (+%d)' % (len(users) - 4) if len(users) > 4 else ''))
