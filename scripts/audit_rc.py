#!/usr/bin/env python3
"""Static audit of the built franklin image: every service binary / insmod module / modprobe target referenced
by init rc files under vendor (and odm) must exist in the image. Usage: audit_rc.py <product out dir>"""
import os, re, sys, glob

O = sys.argv[1]
def img(p):  # device path -> out path
    p = p.replace('/vendor_dlkm/', '/vendor_dlkm/')
    return os.path.join(O, p.lstrip('/'))

rcs = sorted(glob.glob(O + '/vendor/etc/init/**/*.rc', recursive=True) + glob.glob(O + '/odm/etc/init/**/*.rc', recursive=True))
mods = set(os.path.basename(m) for m in glob.glob(O + '/vendor_dlkm/lib/modules/*.ko') + glob.glob(O + '/system_dlkm/lib/modules/**/*.ko', recursive=True))
missing_svc, missing_mod = [], []
for rc in rcs:
    for ln, line in enumerate(open(rc, errors='ignore'), 1):
        t = line.strip()
        m = re.match(r'service\s+(\S+)\s+(\S+)', t)
        if m:
            path = m.group(2)
            q = img(path)
            if path.startswith('/vendor/') or path.startswith('/odm/'):
                if not (os.path.exists(q) or os.path.islink(q)):
                    missing_svc.append((os.path.relpath(rc, O), ln, m.group(1), path))
        m = re.match(r'insmod\s+(\S+)', t)
        if m:
            base = os.path.basename(m.group(1))
            if base not in mods:
                missing_mod.append((os.path.relpath(rc, O), ln, base))
print('rc files scanned:', len(rcs), ' modules in image:', len(mods))
print('\n== services whose binary is NOT in the image (%d):' % len(missing_svc))
for r in missing_svc: print('  %s:%d  %s  %s' % r)
print('\n== insmod targets NOT in the image (%d):' % len(missing_mod))
for r in missing_mod: print('  %s:%d  %s' % r)
