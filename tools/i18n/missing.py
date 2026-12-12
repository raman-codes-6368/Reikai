#!/usr/bin/env python3
"""List the on-screen English strings that a language's dictionary does not translate yet.

    python3 tools/i18n/missing.py            # coverage for every language
    python3 tools/i18n/missing.py es         # print Spanish's missing strings (paste into a translator, fill them in)
"""
import glob, json, os, re, sys

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main")
I18N = os.path.join(ROOT, "assets", "i18n")

def ui_strings():
    found = set()
    for f in glob.glob(os.path.join(ROOT, "java", "**", "*.kt"), recursive=True):
        for m in re.finditer(r'"((?:[^"\\$\n]|\\.)*)"', open(f, encoding="utf-8").read()):
            t = m.group(1)
            # user-visible English: starts with a capital, readable characters only, not a constant or an icon path
            if re.match(r"^[A-Z][A-Za-z0-9’',.!?&:()\-–— /·…+%]*$", t) and 2 <= len(t) <= 160 \
                    and not re.match(r"^[A-Z0-9_]+$", t) and not re.match(r"^[MLCQZHVAmlcqzhva][-0-9., ]+", t):
                found.add(t)
    return found

def main():
    strings = ui_strings()
    langs = {os.path.basename(p)[:-5]: json.load(open(p, encoding="utf-8")) for p in glob.glob(os.path.join(I18N, "*.json"))}
    if len(sys.argv) > 1:
        have = langs.get(sys.argv[1], {})
        for s in sorted(strings - set(have)):
            print(s)
        return
    print(f"{len(strings)} UI strings found in the source")
    for tag, d in sorted(langs.items()):
        done = len(strings & set(d))
        print(f"  {tag:6} {done:4} translated  ({100 * done // max(1, len(strings))}%)")

if __name__ == "__main__":
    main()
