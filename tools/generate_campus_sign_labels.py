"""Generate lossless bilingual campus name lines from the active, local language resources.

The ASCII advances below were measured from Minecraft 1.20.1's default bitmap providers;
CJK/non-ASCII glyphs conservatively use nine pixels. No translation is invented. A name
which cannot fit the requested line count is retained in full and reported as an error.
Use --check after changing the catalog, dependency language files, or project translations.
"""
from __future__ import annotations

import argparse
from functools import lru_cache
import json
from pathlib import Path
import re
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "src/main/resources/data/gtl_enhancedcore/worldgen/planned_campus_machines.json"
OUTPUT = ROOT / "src/main/resources/data/gtl_enhancedcore/worldgen/campus_sign_labels.json"
LANGUAGES = ("zh_cn", "en_us")
DEFAULT_INSTANCE = Path("C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced")
# ASCII width is six unless explicitly listed. Includes glyph advance, not its painted bounding box.
NARROW = {" ": 4, "!": 2, '"': 4, "'": 2, "(": 4, ")": 4, "*": 4, ",": 2,
          ".": 2, ":": 2, ";": 2, "<": 5, ">": 5, "@": 7, "I": 4, "[": 4,
          "]": 4, "`": 3, "f": 5, "i": 2, "k": 5, "l": 3, "t": 4,
          "{": 4, "|": 2, "}": 4, "~": 7}
STYLE = re.compile(r"\u00a7[0-9a-fk-orx]", re.I)


def plain(text: str) -> str:
    return " ".join(STYLE.sub("", text).split())


def pixel_width(text: str) -> int:
    return sum(NARROW.get(char, 6 if 32 <= ord(char) < 127 else 9) for char in text)


def translation_key(machine_id: str, line: int) -> str:
    """Stable key for the integrating build's zh_cn/en_us language injection; line is zero based."""
    return "gtl_enhancedcore.campus.sign.machine." + machine_id.replace(":", ".") + f".{line}"


def internal_word_breaks(lines: list[str], name: str) -> int:
    text, cursor, breaks = plain(name), 0, 0
    for line in lines[:-1]:
        while cursor < len(text) and text[cursor] == " ":
            cursor += 1
        cursor += len(line)
        if cursor < len(text) and text[cursor - 1].isascii() and text[cursor].isascii() \
                and text[cursor - 1].isalnum() and text[cursor].isalnum():
            breaks += 1
    return breaks


def split_name(name: str, maximum: int = 90, max_lines: int = 3) -> list[str]:
    """Prefer word boundaries and balanced lines; split a long word instead of losing text."""
    text = plain(name)
    if pixel_width(text) <= maximum:
        return [text]
    prefix = [0]
    for char in text:
        prefix.append(prefix[-1] + pixel_width(char))

    @lru_cache(None)
    def fit(start: int, remaining: int, limit: int):
        while start < len(text) and text[start] == " ":
            start += 1
        if start == len(text):
            return (0, ())
        if remaining == 0:
            return None
        best = None
        for end in range(start + 1, len(text) + 1):
            shown = text[start:end].rstrip()
            width = pixel_width(shown)
            if width > limit:
                break
            if not shown:
                continue
            rest = fit(end, remaining - 1, limit)
            if rest is None:
                continue
            # Spaces, punctuation, and CJK boundaries are natural breaks. A word may span lines
            # only when the complete original name otherwise cannot fit the available sign.
            word_break = end < len(text) and text[end - 1].isascii() and text[end].isascii() \
                and text[end - 1].isalnum() and text[end].isalnum()
            score = rest[0] + (25000 if word_break else 0) + (limit - width) ** 2
            candidate = (score, (shown,) + rest[1])
            if best is None or candidate[0] < best[0]:
                best = candidate
        return best

    # A tiny overflow remains lossless and is explicitly rejected by --check. It must never
    # become an ellipsis, an untranslated registry id, or an invisible fourth line.
    limit = maximum
    result = fit(0, max_lines, limit)
    while result is None:
        limit += 1
        result = fit(0, max_lines, limit)
    lines = list(result[1])
    assert "".join("".join(lines).split()) == "".join(text.split()), name
    return lines


def read_language_archive(path: Path, languages: dict[str, dict[str, str]], sources: dict, namespaces: set[str]):
    try:
        with zipfile.ZipFile(path) as archive:
            for entry in sorted(archive.namelist()):
                if len(entry.split("/")) < 3 or entry.split("/")[1] not in namespaces:
                    continue
                for locale in LANGUAGES:
                    if re.fullmatch(r"assets/[^/]+/lang/" + locale + r"\.json", entry):
                        translations = json.loads(archive.read(entry).decode("utf-8-sig"))
                        for key, value in translations.items():
                            if isinstance(value, str):
                                languages[locale][key] = value
                                sources[locale][key] = str(path) + "!" + entry
    except (zipfile.BadZipFile, UnicodeError, json.JSONDecodeError) as error:
        raise RuntimeError(f"Cannot read local language archive {path}: {error}") from error


def load_languages(instance: Path | None, namespaces: set[str]):
    languages = {locale: {} for locale in LANGUAGES}
    sources = {locale: {} for locale in LANGUAGES}
    # Instance-only dependencies supply names absent from the development manifest.
    if instance and (instance / "mods").is_dir():
        for jar in sorted((instance / "mods").glob("*.jar")):
            if "gtl-enhancedcore" not in jar.name.lower() and "gtl_enhancedcore" not in jar.name.lower():
                read_language_archive(jar, languages, sources, namespaces)
    manifest = json.loads((ROOT / "gradle/local-dependencies.json").read_text(encoding="utf-8"))
    names = list(dict.fromkeys(name for group in manifest.values() for name in group))
    for name in names:
        jar = ROOT / "libs" / name
        if jar.is_file():
            read_language_archive(jar, languages, sources, namespaces)
    # Source translations are the final authority for this build, including changed block names.
    for locale in LANGUAGES:
        for path in sorted((ROOT / "src/main/resources/assets").glob("*/lang/" + locale + ".json")):
            translations = json.loads(path.read_text(encoding="utf-8-sig"))
            for key, value in translations.items():
                if isinstance(value, str):
                    languages[locale][key] = value
                    sources[locale][key] = str(path)
    return languages, sources


def build_labels(catalog: Path, instance: Path | None, max_lines: int):
    machines = json.loads(catalog.read_text(encoding="utf-8"))["machines"]
    languages, sources = load_languages(instance, {machine["id"].split(":")[0] for machine in machines})
    labels, unknown, overflow = {}, [], []
    for machine in machines:
        machine_id = machine["id"]
        key = "block." + machine_id.replace(":", ".")
        translated = {}
        for locale in LANGUAGES:
            name = languages[locale].get(key)
            if not name or name == key or name == machine_id:
                unknown.append({"id": machine_id, "locale": locale, "translationKey": key})
                continue
            lines = split_name(name, max_lines=3)
            if max_lines == 4:
                four = split_name(name, max_lines=4)
                if max(map(pixel_width, lines)) > 90 or internal_word_breaks(four, name) < internal_word_breaks(lines, name):
                    lines = four
            if len(lines) < 4 and max_lines == 4:
                lines = lines + [""] * (3 - len(lines)) + ["主方块 · 朝北" if locale == "zh_cn" else "Controller: North"]
            translated[locale] = lines
            widths = [pixel_width(line) for line in lines]
            if max(widths) > 90:
                overflow.append({"id": machine_id, "locale": locale, "name": plain(name), "lines": lines,
                                 "widths": widths, "source": sources[locale][key]})
        if len(translated) == len(LANGUAGES):
            labels[machine_id] = translated
    return labels, unknown, overflow


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Check exact generated resource and reject unknown/oversize names")
    parser.add_argument("--catalog", type=Path, default=CATALOG)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    parser.add_argument("--instance", type=Path, default=DEFAULT_INSTANCE)
    parser.add_argument("--max-lines", type=int, choices=(3, 4), default=4,
                        help="A four-line name sign must put dimensions on a separate sign")
    parser.add_argument("--export-lang", type=Path, help="Also write {zh_cn:{key:text},en_us:{key:text}} for language injection")
    args = parser.parse_args()
    labels, unknown, overflow = build_labels(args.catalog, args.instance, args.max_lines)
    encoded = json.dumps(labels, ensure_ascii=False, indent=2) + "\n"
    mismatch = False
    if args.check:
        mismatch = not args.output.is_file() or args.output.read_text(encoding="utf-8") != encoded
    elif not unknown:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(encoded, encoding="utf-8", newline="\n")
    if args.export_lang and not unknown:
        export = {locale: {translation_key(machine_id, index): text for machine_id, translated in labels.items()
                           for index, text in enumerate(translated[locale])} for locale in LANGUAGES}
        args.export_lang.parent.mkdir(parents=True, exist_ok=True)
        args.export_lang.write_text(json.dumps(export, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    summary = {"machines": len(labels), "maxLines": args.max_lines, "unknown": unknown,
               "overflows": overflow, "resourceMatches": not mismatch}
    print(json.dumps(summary, ensure_ascii=True, indent=2))
    return 1 if mismatch or unknown or overflow else 0


if __name__ == "__main__":
    raise SystemExit(main())
