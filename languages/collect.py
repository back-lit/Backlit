#!/usr/bin/env python3
"""Collects the texts of the app for translating.

    python3 languages/collect.py          writes backlit.pot and brings every language up to date
    python3 languages/collect.py xx       the same, and starts a new language, such as de or pt_BR
    python3 languages/collect.py --check  changes nothing, and fails if a file is out of date or a translation is wrong
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
CODE = ROOT / "app/src/main/java"
CALL = re.compile(r"(?<![\w.])(tr|trn|mark)\(")
PLACE = re.compile(r"\{(?:n|\d+)\}")
# How each language counts, as gettext writes it. Others can be added from https://www.gnu.org/software/gettext/manual/html_node/Plural-forms.html
TWO = "nplurals=2; plural=(n != 1);"
SLAVIC = "nplurals=3; plural=(n%10==1 && n%100!=11 ? 0 : n%10>=2 && n%10<=4 && (n%100<12 || n%100>14) ? 1 : 2);"
PLURALS = {
    "fr": "nplurals=2; plural=(n > 1);", "pt_BR": "nplurals=2; plural=(n > 1);", "tr": TWO,
    "pl": "nplurals=3; plural=(n==1 ? 0 : n%10>=2 && n%10<=4 && (n%100<12 || n%100>14) ? 1 : 2);",
    "cs": "nplurals=3; plural=(n==1 ? 0 : n>=2 && n<=4 ? 1 : 2);", "sk": "nplurals=3; plural=(n==1 ? 0 : n>=2 && n<=4 ? 1 : 2);",
    "ro": "nplurals=3; plural=(n==1 ? 0 : n==0 || (n%100>0 && n%100<20) ? 1 : 2);",
    "ru": SLAVIC, "uk": SLAVIC, "sr": SLAVIC, "hr": SLAVIC,
    "ar": "nplurals=6; plural=(n==0 ? 0 : n==1 ? 1 : n==2 ? 2 : n%100>=3 && n%100<=10 ? 3 : n%100>=11 ? 4 : 5);",
    **{one: "nplurals=1; plural=0;" for one in ("ja", "ko", "zh_CN", "zh_TW", "zh", "vi", "th", "in", "id")},
}


def parts_of(code, start):
    """The arguments of the call whose first one starts at [start]."""
    found, at, deep, i = [], start, 0, start
    while True:
        c = code[i]
        if c == '"':
            i = end_of(code, i)
            continue
        if c == "'":
            i += re.match(r"'(\\u[0-9a-fA-F]{4}|\\.|[^'\\])'", code[i:]).end()
            continue
        if c in "([{":
            deep += 1
        elif c in ")]}":
            if deep == 0:
                found.append(code[at:i].strip())
                return [one for one in found if one]
            deep -= 1
        elif c == "," and deep == 0:
            found.append(code[at:i].strip())
            at = i + 1
        i += 1


def end_of(code, i):
    """Where the text that starts at [i] ends, with any code that stands in it."""
    i += 1
    while code[i] != '"':
        if code[i] == "\\":
            i += 2
        elif code.startswith("${", i):
            i, deep = i + 2, 0
            while code[i] != "}" or deep:
                if code[i] == '"':
                    i = end_of(code, i)
                    continue
                deep += {"{": 1, "}": -1}.get(code[i], 0)
                i += 1
            i += 1
        else:
            i += 1
    return i + 1


def plain(literal):
    text = re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m[1], 16)), literal[1:-1])
    return re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m[1], m[1]), text)


def collect():
    """Every text with where it stands and what goes in its places: {(one, many or None): (places, meanings)}."""
    texts = {}

    def add(one, many, where, means=()):
        places, meanings = texts.setdefault((one, many), ([], []))
        if where not in places:
            places.append(where)
        for name, code in enumerate(means, 1):
            line = f"{{{name}}} is {' '.join(code.split())}"
            if len(line) < 120 and line not in meanings and len(meanings) < 6:
                meanings.append(line)

    for file in sorted(CODE.rglob("*.kt")):
        if file.name == "Language.kt":
            continue
        code = file.read_text()
        for call in CALL.finditer(code):
            found = parts_of(code, call.end())
            texted = found[1:] if call[1] == "trn" else found
            if not texted or not re.fullmatch(r'"(?:[^"\\$]|\\.|\$(?![{A-Za-z_]))*"', texted[0]):
                if '"' in "".join(texted[:1]) and call[1] != "trn":
                    sys.exit(f"{file.name}:{code.count(chr(10), 0, call.start()) + 1}: the text of {call[1]}() has to stand alone")
                continue  # Looked up by a name that is marked elsewhere.
            many = plain(texted[1]) if call[1] == "trn" else None
            add(plain(texted[0]), many, file.name, texted[2 if many is not None else 1:])
    for text in ET.parse(ROOT / "app/src/main/res/values/strings.xml").getroot():
        if text.get("translatable") != "false":
            add(text.text.replace("\\'", "'"), None, "strings.xml")
    newest = (ROOT / "CHANGELOG.md").read_text().split("\n## ")[1]
    for line in newest.split("\n\n")[1:]:
        if line.strip():
            add(" ".join(line.split()), None, "CHANGELOG.md")
    return texts


def quoted(name, text):
    safe = text.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n")
    return f'{name} "{safe}"'


def entry(key, about, said=None, unsure=False, count=2):
    one, many = key
    places, meanings = about
    lines = [f"#. {line}" for line in meanings] + ["#: " + " ".join(places[:4])]
    if unsure:
        lines.append("#, fuzzy")
    if many is not None:
        # Tools for translators refuse the same msgid twice, and "Skip" stands alone in another place.
        lines.append(quoted("msgctxt", f"With: {many}"))
    lines.append(quoted("msgid", one))
    if many is None:
        lines.append(quoted("msgstr", said[0] if said else ""))
    else:
        lines.append(quoted("msgid_plural", many))
        lines += [quoted(f"msgstr[{i}]", said[i] if said and i < len(said) else "") for i in range(count)]
    return "\n".join(lines)


def read(file):
    """What a language file says: {(one, many): (translations, unsure)}, and its first block as it stands."""
    known, head = {}, ""
    for block in re.split(r"\n\s*\n", file.read_text().strip()):
        ids, said, into = {}, [], None
        for line in block.splitlines():
            if line.startswith("#") or not line.strip():
                continue
            name = re.match(r"(msgctxt|msgid_plural|msgid|msgstr)(?:\[\d+\])?\s", line)
            if name:
                into = name[1]
                if into == "msgstr":
                    said.append("")
                else:
                    ids[into] = ""
            text = re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m[1], m[1]), line[line.index('"') + 1:line.rindex('"')])
            if into == "msgstr":
                said[-1] += text
            else:
                ids[into] += text
        if ids.get("msgid") == "":
            head = block
        elif ids:
            known[(ids["msgid"], ids.get("msgid_plural"))] = (said, bool(re.search(r"(?m)^#,.*fuzzy", block)))
    return known, head


def heading(language):
    return "\n".join([
        f"# The texts of Backlit{'' if language else ', for starting a new language'}.", 'msgid ""', 'msgstr ""', '"Project-Id-Version: Backlit\\n"',
        *([f'"Language: {language}\\n"'] if language else []), '"MIME-Version: 1.0\\n"', '"Content-Type: text/plain; charset=UTF-8\\n"', '"Content-Transfer-Encoding: 8bit\\n"',
        f'"Plural-Forms: {PLURALS.get(language, PLURALS.get(language.split("_")[0], TWO)) if language else "nplurals=2; plural=(n != 1);"}\\n"',
    ])


def wrong(key, said):
    """What is wrong with a translation, if anything."""
    if not any(said):
        return None
    if not all(said):
        return "has only some of its forms"
    one_of, all_of = set(PLACE.findall(key[0])), set(PLACE.findall(key[1] or key[0]))
    for i, one in enumerate(said):
        has = set(PLACE.findall(one))
        if has - one_of - all_of:
            return f"has a place that the English does not have: {one!r}"
        # The form for one may leave out what the English one leaves out.
        misses = (one_of & all_of if i == 0 and len(said) > 1 else all_of) - has - {"{n}"}
        if misses:
            return f"misses {', '.join(sorted(misses))}: {one!r}"
    return None


def main():
    wants = [one for one in sys.argv[1:] if not one.startswith("--")]
    check = "--check" in sys.argv
    texts = collect()
    files = {HERE / "backlit.pot": "\n\n".join([heading("")] + [entry(*one) for one in texts.items()]) + "\n"}
    trouble = []
    for name in sorted({file.stem for file in HERE.glob("*.po")} | set(wants)):
        if not re.fullmatch(r"[a-z]{2,3}(_[A-Z]{2})?", name):
            sys.exit(f"{name} is not the short name of a language, such as de or pt_BR")
        file = HERE / f"{name}.po"
        known, head = read(file) if file.exists() else ({}, heading(name))
        count = int(re.search(r"nplurals=(\d)", head)[1])
        done = 0
        blocks = [head]
        for key, about in texts.items():
            said, unsure = known.get(key, (None, False))
            if said and any(said) and not unsure:
                bad = wrong(key, said)
                if bad:
                    trouble.append(f"{file.name}: {key[0]!r} {bad}")
                else:
                    done += 1
            blocks.append(entry(key, about, said, unsure, count))
        files[file] = "\n\n".join(blocks) + "\n"
        print(f"{file.name}: {done} of {len(texts)} translated")
    print(f"backlit.pot: {len(texts)} texts")
    for file, text in files.items():
        if check:
            if not file.exists() or file.read_text() != text:
                trouble.append(f"{file.name} is out of date. Run python3 languages/collect.py")
        else:
            file.write_text(text)
    if trouble:
        sys.exit("\n".join(trouble))


if __name__ == "__main__":
    main()
