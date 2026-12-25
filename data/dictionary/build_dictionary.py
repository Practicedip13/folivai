"""Builds src/main/assets/dictionary.dat, the dictionary that is installed with the app.

Usage: python build_dictionary.py english-wordnet-2026-json.zip english-wordnet-2026.zip

Both are editions of the Open English Wordnet, from https://github.com/globalwordnet/english-wordnet. The first has the
words, the second the irregular forms. The words it leaves out, such as "whereas", are in function-words.tsv.

DictionaryFile.kt describes the format.
"""

import collections
import json
import pathlib
import struct
import sys
import unicodedata
import zipfile
import zlib

HERE = pathlib.Path(__file__).parent
OUTPUT = HERE.parent / "src/main/assets/dictionary.dat"
BLOCK_SIZE = 48 * 1024
FIELD, PART, ITEM = "\t", "\x1f", "\x1e"
VARIETIES = [None, "GB", "US"]


def key_of(word):
    decomposed = unicodedata.normalize("NFD", word.lower().replace("\u2019", "'"))
    return "".join(c for c in decomposed if unicodedata.category(c) != "Mn")


def clean(text):
    return " ".join(text.split())


def pronunciation_of(entry):
    found = {p.get("variety"): p["value"] for p in reversed(entry.get("pronunciation", []))}
    return next((found[v] for v in VARIETIES if v in found), "")


def line(word, part_of_speech, pronunciation, meanings):
    fields = [
        PART.join([clean(definition), ITEM.join(map(clean, examples)), ITEM.join(synonyms)])
        for definition, examples, synonyms in meanings
    ]
    return FIELD.join([key_of(word), word, part_of_speech, pronunciation, *fields])


def main(words_path, forms_path):
    lines = collections.defaultdict(list)

    function_words = collections.defaultdict(list)
    for row in (HERE / "function-words.tsv").read_text("utf-8").splitlines():
        word, part_of_speech, definition, example = row.split("\t")
        word = "I" if word == "i" else word
        function_words[word, part_of_speech].append((definition, [example], []))
    for (word, part_of_speech), meanings in function_words.items():
        lines[key_of(word)].append(line(word, part_of_speech, "", meanings))

    with zipfile.ZipFile(words_path) as archive:
        files = {name: json.loads(archive.read(name)) for name in archive.namelist() if name.endswith(".json")}
    synsets = {}
    for name, content in files.items():
        if "entries-" not in name and "frames" not in name:
            synsets.update(content)
    for name, content in files.items():
        if "entries-" not in name:
            continue
        for word, parts in content.items():
            found = []
            for part_of_speech, entry in parts.items():
                meanings = []
                for sense in entry["sense"]:
                    synset = synsets[sense["synset"]]
                    examples = [e if isinstance(e, str) else e["text"] for e in synset.get("example", [])]
                    synonyms = [m for m in synset["members"] if m != word]
                    meanings.append((synset["definition"][0], examples, synonyms))
                found.append((part_of_speech[0], pronunciation_of(entry), meanings))
            # The part of speech with the most meanings is nearly always the most common one
            found.sort(key=lambda it: -len(it[2]))
            lines[key_of(word)] += [line(word, *it) for it in found]

    forms = collections.defaultdict(list)
    with zipfile.ZipFile(forms_path) as archive:
        for name in archive.namelist():
            if not name.endswith(".exc"):
                continue
            part_of_speech = {"noun": "n", "verb": "v", "adj": "a", "adv": "r"}[pathlib.PurePath(name).stem]
            for row in archive.read(name).decode("utf-8").splitlines():
                form, *bases = row.replace("_", " ").split(" ") if row.count(" ") == 1 else row.split(" ")
                for base in bases:
                    if key_of(base) != key_of(form):
                        forms[key_of(form)].append(part_of_speech + PART + base.replace("_", " "))
    for key, bases in forms.items():
        lines[key].append(FIELD.join([key, "", *dict.fromkeys(bases)]))

    # The order in which Kotlin compares strings
    keys = sorted(lines, key=lambda key: key.encode("utf-16-be"))
    blocks, current, size = [], [], 0
    for key in keys:
        text = "".join(entry + "\n" for entry in lines[key]).encode("utf-8")
        if current and size + len(text) > BLOCK_SIZE:
            blocks.append(current)
            current, size = [], 0
        current.append((key, text))
        size += len(text)
    blocks.append(current)

    index, body = b"", b""
    for block in blocks:
        deflater = zlib.compressobj(9, zlib.DEFLATED, -15)
        packed = deflater.compress(b"".join(text for _, text in block)) + deflater.flush()
        first = block[0][0].encode("utf-8")
        index += struct.pack(">H", len(first)) + first + struct.pack(">I", len(packed))
        body += packed
    OUTPUT.write_bytes(struct.pack(">II", len(blocks), len(index)) + index + body)
    print(f"{len(keys)} keys, {len(blocks)} blocks, {OUTPUT.stat().st_size} bytes")


main(*sys.argv[1:])
