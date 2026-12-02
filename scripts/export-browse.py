#!/usr/bin/env python3
"""Export the symbol finder's data from a checkout of the macOS project.

Usage: scripts/export-browse.py <UnicodeSymbolsInput checkout> <output dir>

For each set in the checkout's Sets/catalog.json, writes <output dir>/<set id>.json:
every symbol once, with all the commands that type it and its Unicode name (or emoji
description and tags), grouped into the categories of the macOS cheat sheets. The
grouping is not reimplemented here: this calls the macOS project's
scripts/make-cheatsheet.py (prover_entries / emoji_entries), so both apps agree.

Output, kept compact because it ships in the APK:
  {"set": "lean4", "class": "prover",
   "headings": [{"name": "Logic and sets",
                 "groups": [{"name": "Logic",
                             "entries": [{"s": "∀", "c": ["all", "forall"], "n": "for all", "l": "for all"}]}]}]}
"""
import importlib.util
import json
import pathlib
import sys


def load_cheatsheet(checkout: pathlib.Path):
    path = checkout / "scripts" / "make-cheatsheet.py"
    spec = importlib.util.spec_from_file_location("make_cheatsheet", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def main(argv):
    if len(argv) != 2:
        sys.exit(__doc__.strip().splitlines()[2])
    checkout, out = pathlib.Path(argv[0]).resolve(), pathlib.Path(argv[1])
    sets_dir = checkout / "Sets"
    cheatsheet = load_cheatsheet(checkout)
    out.mkdir(parents=True, exist_ok=True)

    catalog = json.loads((sets_dir / "catalog.json").read_text(encoding="utf-8"))
    for cls in catalog["classes"]:
        for s in cls["sets"]:
            table = json.loads((sets_dir / s["file"]).read_text(encoding="utf-8"))
            cats_src = s.get("categories")
            cats = json.loads((sets_dir / cats_src["file"]).read_text(encoding="utf-8")) if cats_src else None
            build = cheatsheet.emoji_entries if cls["id"] == "emoji" else cheatsheet.prover_entries
            layout = build(table, cats)
            data = {
                "set": s["id"],
                "class": cls["id"],
                "headings": [
                    {"name": heading,
                     "groups": [{"name": group,
                                 "entries": [{"s": e["symbol"], "c": e["commands"], "n": e["name"],
                                              "l": e["label"]} for e in entries]}
                                for group, entries in groups]}
                    for heading, groups in layout
                ],
            }
            path = out / f"{s['id']}.json"
            path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
            n = sum(len(g["entries"]) for h in data["headings"] for g in h["groups"])
            print(f"{s['id']}: {n} symbols, {len(data['headings'])} headings -> {path}")


if __name__ == "__main__":
    main(sys.argv[1:])
