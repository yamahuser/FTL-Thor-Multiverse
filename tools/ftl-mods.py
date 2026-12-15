#!/usr/bin/env python3
"""FTL Thor mod helper: download, check and order the mods in mods/modlist.json.

Runs on Windows, macOS and Linux with Python 3.8 or newer, no extra packages.

  python tools/ftl-mods.py list                    numbered list, with what is already in the folder
  python tools/ftl-mods.py get all                 download every mod that has a direct link
  python tools/ftl-mods.py get 9,12-14             only those numbers
  python tools/ftl-mods.py get all,-14,-16         everything except 14 and 16
  python tools/ftl-mods.py pages manual            open the pages of the mods you download by hand
  python tools/ftl-mods.py find ~/Downloads        copy mods you downloaded by hand into the folder,
                                                   recognised by their contents, whatever their names
  python tools/ftl-mods.py order all               write order.txt: these mods on, in the recommended order
  python tools/ftl-mods.py order 9,1,2 --as-given  ...or in exactly the order you type

The folder is ./FTL-mods unless you pass --dir. Copy it to the device and choose it in the app under
Mod add-ons > My mods > Import from folder. See docs/MODS.md.

Selections: "all", "auto" (has a direct link), "manual" (no direct link), "have" (already in the folder),
numbers and ranges such as 3,5-9, and "-N" to leave a number out. Combine them with commas.
"""
import argparse
import hashlib
import json
import os
import shutil
import sys
import urllib.request
import webbrowser

HERE = os.path.dirname(os.path.abspath(__file__))
MODLIST = os.path.join(HERE, "..", "mods", "modlist.json")
EXTRAS = os.path.join(HERE, "..", "mods", "extras")
CHUNK = 1 << 20


def load():
    with open(MODLIST, encoding="utf-8") as f:
        return json.load(f)["mods"]


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(CHUNK), b""):
            h.update(block)
    return h.hexdigest()


def state(folder, mod):
    path = os.path.join(folder, mod["file"])
    if not os.path.isfile(path):
        return "missing"
    if os.path.getsize(path) != mod["size"]:
        return "different"
    return "ok" if sha256(path) == mod["sha256"] else "different"


def select(mods, text, folder):
    chosen = []
    for part in [p.strip() for p in text.split(",") if p.strip()]:
        drop = part.startswith("-") and part[1:].replace("-", "").isdigit()
        if drop:
            part = part[1:]
        if part == "all":
            items = list(range(1, len(mods) + 1))
        elif part == "auto":
            items = [i for i, m in enumerate(mods, 1) if m.get("url")]
        elif part == "manual":
            items = [i for i, m in enumerate(mods, 1) if not m.get("url")]
        elif part == "have":
            items = [i for i, m in enumerate(mods, 1) if os.path.isfile(os.path.join(folder, m["file"]))]
        elif "-" in part:
            a, b = part.split("-", 1)
            items = list(range(int(a), int(b) + 1))
        elif part.isdigit():
            items = [int(part)]
        else:
            sys.exit(f"Not a selection: {part!r}. Use numbers from 'list', ranges, all, auto, manual or have.")
        for i in items:
            if not 1 <= i <= len(mods):
                sys.exit(f"There is no mod {i}; the list has {len(mods)}.")
            if drop:
                chosen = [c for c in chosen if c != i]
            elif i not in chosen:
                chosen.append(i)
    return chosen


def size_label(n):
    return f"{n / 1e6:.1f} MB" if n >= 1e6 else f"{max(1, round(n / 1e3))} kB"


def cmd_list(mods, args):
    marks = {"ok": "have", "missing": "", "different": "DIFFERENT VERSION"}
    print(f"{'#':>3}  {'mod':44} {'size':>9}  {'source':7} in {args.dir}")
    for i, m in enumerate(mods, 1):
        print(f"{i:>3}  {(m['name'] + ' ' + m['version'])[:44]:44} {size_label(m['size']):>9}  "
              f"{'link' if m.get('url') else 'page':7} {marks[state(args.dir, m)]}")
    print("\nlink: downloaded by 'get'.  page: download it from its page ('pages manual'), then run 'find'.")


def download(url, dest, expected_size):
    part = dest + ".part"
    request = urllib.request.Request(url, headers={"User-Agent": "ftl-thor-mods/1.0"})
    with urllib.request.urlopen(request, timeout=60) as response, open(part, "wb") as out:
        done = 0
        while True:
            block = response.read(CHUNK)
            if not block:
                break
            out.write(block)
            done += len(block)
            if done > expected_size:
                raise IOError("bigger than expected")
            print(f"\r    {size_label(done)} of {size_label(expected_size)}", end="", flush=True)
    print()
    return part


def cmd_get(mods, args):
    os.makedirs(args.dir, exist_ok=True)
    chosen = select(mods, args.selection, args.dir)
    manual = []
    failed = []
    for i in chosen:
        m = mods[i - 1]
        dest = os.path.join(args.dir, m["file"])
        if state(args.dir, m) == "ok":
            print(f"{i:>3}  {m['name']}: already here")
            continue
        local = os.path.join(EXTRAS, m["file"])
        if os.path.isfile(local) and sha256(local) == m["sha256"]:
            shutil.copyfile(local, dest)
            print(f"{i:>3}  {m['name']}: copied from mods/extras")
            continue
        if not m.get("url"):
            manual.append(i)
            continue
        print(f"{i:>3}  {m['name']} {m['version']}")
        try:
            part = download(m["url"], dest, m["size"])
            if sha256(part) != m["sha256"]:
                os.remove(part)
                raise IOError("the file does not match the tested version (sha256)")
            os.replace(part, dest)
        except Exception as e:  # keep going with the rest
            print(f"    failed: {e}")
            failed.append(i)
    if manual:
        print("\nThese have no direct link. Download them from their pages ('pages "
              + ",".join(map(str, manual)) + "'), then run 'find <folder you saved them in>':")
        for i in manual:
            print(f"{i:>3}  {mods[i - 1]['name']} {mods[i - 1]['version']}  {mods[i - 1]['page']}")
    if failed:
        print("\nFailed: " + ",".join(map(str, failed)) + ". Run the same command again to retry.")
        sys.exit(1)


def cmd_pages(mods, args):
    for i in select(mods, args.selection, args.dir):
        m = mods[i - 1]
        print(f"{i:>3}  {m['name']}: {m['page']}")
        if not args.no_open:
            webbrowser.open(m["page"])


def cmd_find(mods, args):
    wanted = {m["sha256"]: m for m in mods if state(args.dir, m) != "ok"}
    sizes = {m["size"] for m in wanted.values()}
    os.makedirs(args.dir, exist_ok=True)
    found = 0
    for root, _, files in os.walk(os.path.expanduser(args.source)):
        for name in files:
            path = os.path.join(root, name)
            try:
                if os.path.getsize(path) not in sizes:
                    continue
                m = wanted.get(sha256(path))
            except OSError:
                continue
            if m:
                shutil.copyfile(path, os.path.join(args.dir, m["file"]))
                print(f"  {m['name']} {m['version']}  <- {path}")
                del wanted[m["sha256"]]
                found += 1
    print(f"{found} mod(s) copied into {args.dir}. 'list' shows what is still missing.")


def cmd_order(mods, args):
    chosen = select(mods, args.selection, args.dir)
    if not args.as_given:
        chosen.sort()
    lines = ["# FTL Thor personal mods, in load order. A line starting with # is switched off.",
             "# Written by tools/ftl-mods.py from mods/modlist.json."]
    on = [mods[i - 1]["file"] for i in chosen]
    off = [m["file"] for i, m in enumerate(mods, 1) if i not in chosen]
    lines += on + ["#" + f for f in off]
    os.makedirs(args.dir, exist_ok=True)
    with open(os.path.join(args.dir, "order.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    missing = [mods[i - 1]["name"] for i in chosen if state(args.dir, mods[i - 1]) != "ok"]
    print(f"order.txt: {len(on)} on, {len(off)} off.")
    if missing:
        print("Not in the folder yet: " + ", ".join(missing))


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--dir", default="FTL-mods", help="mod folder (default: ./FTL-mods)")
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("list")
    g = sub.add_parser("get"); g.add_argument("selection", nargs="?", default="all")
    pg = sub.add_parser("pages"); pg.add_argument("selection", nargs="?", default="manual")
    pg.add_argument("--no-open", action="store_true", help="only print the links")
    f = sub.add_parser("find"); f.add_argument("source", help="folder to search, e.g. your Downloads folder")
    o = sub.add_parser("order"); o.add_argument("selection", nargs="?", default="have")
    o.add_argument("--as-given", action="store_true", help="keep the order you typed instead of the recommended one")
    args = p.parse_args()
    mods = load()
    {"list": cmd_list, "get": cmd_get, "pages": cmd_pages, "find": cmd_find, "order": cmd_order}[args.cmd](mods, args)


if __name__ == "__main__":
    main()
