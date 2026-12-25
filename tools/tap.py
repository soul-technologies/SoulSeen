"""Finds an element by its visible text or description and prints the tap point."""
import re
import sys

want = sys.argv[1].lower()
try:
    xml = open(sys.argv[2], encoding="utf-8", errors="ignore").read()
except Exception:
    raise SystemExit(0)

for m in re.finditer(r"<node[^>]*>", xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    c = re.search(r'content-desc="([^"]*)"', node)
    label = (t.group(1) if t else "") or (c.group(1) if c else "")
    if want and want in label.lower():
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if b:
            print((int(b.group(1)) + int(b.group(3))) // 2, (int(b.group(2)) + int(b.group(4))) // 2)
            break
