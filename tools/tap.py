"""Finds an element by its visible text or description and prints the tap point.

An exact match wins over a partial one, so "WhatsApp" does not pick "com.whatsapp".
"""
import re
import sys

want = sys.argv[1].strip().lower()
try:
    xml = open(sys.argv[2], encoding="utf-8", errors="ignore").read()
except Exception:
    raise SystemExit(0)

exact = None
partial = None
for m in re.finditer(r"<node[^>]*>", xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    c = re.search(r'content-desc="([^"]*)"', node)
    r = re.search(r'resource-id="([^"]*)"', node)
    label = ((t.group(1) if t else "") or (c.group(1) if c else "") or (r.group(1) if r else "")).strip()
    if not label:
        continue
    low = label.lower()
    hit = None
    if low == want:
        hit = "exact"
    elif want and want in low:
        hit = "partial"
    if not hit:
        continue
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b:
        continue
    point = "%d %d" % ((int(b.group(1)) + int(b.group(3))) // 2,
                       (int(b.group(2)) + int(b.group(4))) // 2)
    if hit == "exact" and exact is None:
        exact = point
    if hit == "partial" and partial is None:
        partial = point
if exact or partial:
    print(exact or partial)
