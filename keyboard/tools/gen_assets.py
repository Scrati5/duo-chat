#!/usr/bin/env python3
"""Regenerates app/src/main/assets/{words,emoji}.tsv.

Inputs (pass paths):
  en_50k.txt            hermitdave/FrequencyWords content/2018/en/en_50k.txt ("word count" per line)
  data-by-group.json    npm unicode-emoji-json
  emoji-en-US.json      npm emojilib dist/emoji-en-US.json (keywords)
Usage: gen_assets.py en_50k.txt data-by-group.json emoji-en-US.json OUT_DIR
"""
import json, math, re, sys

freq_path, groups_path, kw_path, out = sys.argv[1:5]

# ---------- words ----------
counts = {}
for line in open(freq_path, encoding="utf-8"):
    parts = line.split()
    if len(parts) != 2:
        continue
    w, c = parts[0], int(parts[1])
    if not re.fullmatch(r"[a-z]+", w):
        continue
    counts[w] = counts.get(w, 0) + c

FRAGMENTS = set("ll re ve didn doesn isn wasn don couldn wouldn shouldn haven hasn aren weren hadn ain mustn needn th".split())
for f in FRAGMENTS:
    counts.pop(f, None)
for k in list(counts):
    if len(k) == 1 and k not in ("a", "i"):
        del counts[k]

# contraction -> share of the stripped form's count that belongs to it (1.0 = stripped form is not a word)
CONTRACTIONS = {
    "don't": 1, "can't": 1, "won't": 1, "isn't": 1, "aren't": 1, "wasn't": 1, "weren't": 1, "doesn't": 1,
    "didn't": 1, "hasn't": 1, "haven't": 1, "hadn't": 1, "shouldn't": 1, "wouldn't": 1, "couldn't": 1,
    "mustn't": 1, "needn't": 1, "ain't": 1, "i'm": 1, "i've": 1, "you're": 1, "you've": 1, "you'll": 1,
    "you'd": 1, "they're": 1, "they've": 1, "they'll": 1, "they'd": 1, "that's": 1, "what's": 1,
    "there's": 1, "here's": 1, "he's": 1, "she's": 1, "who's": 1, "y'all": 1, "it'll": 1, "that'll": 1,
    "who'll": 1, "we've": 1, "should've": 1, "would've": 1, "could've": 1, "how's": 1, "where's": 1,
    "when's": 1, "why's": 1, "let's": 0.6, "it's": 0.6, "we're": 0.3, "we'll": 0.2, "i'll": 0.7,
    "i'd": 0.6, "he'll": 0.15, "she'll": 0.1, "we'd": 0.4, "he'd": 0.5, "she'd": 0.5,
}
# The source split "don't" into "don" + "t", so n't forms take the fragment's count; pronoun
# contractions get hand-set log10 scores (roughly subtitle frequency).
NT_FRAG = {"don't": "don", "didn't": "didn", "doesn't": "doesn", "isn't": "isn", "wasn't": "wasn",
           "wouldn't": "wouldn", "haven't": "haven", "couldn't": "couldn", "aren't": "aren",
           "weren't": "weren", "hasn't": "hasn", "hadn't": "hadn", "shouldn't": "shouldn",
           "mustn't": "mustn", "ain't": "ain", "needn't": "needn"}
raw = {}
for line in open(freq_path, encoding="utf-8"):
    p = line.split()
    if len(p) == 2:
        raw[p[0]] = int(p[1])
FIXED = {"i'm": 6.3, "it's": 6.2, "that's": 5.9, "you're": 5.7, "i'll": 5.6, "let's": 5.4, "what's": 5.4,
         "there's": 5.2, "he's": 5.3, "she's": 5.0, "we're": 5.4, "i've": 5.3, "i'd": 5.1, "they're": 5.1,
         "we'll": 5.0, "you've": 4.9, "you'll": 5.0, "here's": 4.8, "who's": 4.7, "can't": 5.8, "won't": 5.3,
         "you'd": 4.7, "they've": 4.4, "they'll": 4.5, "they'd": 4.3, "y'all": 4.0, "it'll": 4.5,
         "that'll": 4.2, "who'll": 3.5, "we've": 4.8, "should've": 4.2, "would've": 4.3, "could've": 4.2,
         "how's": 4.3, "where's": 4.6, "when's": 3.6, "why's": 3.3, "he'll": 4.6, "she'll": 4.2,
         "we'd": 4.4, "he'd": 4.5, "she'd": 4.2}
out_words = {}
for c, share in CONTRACTIONS.items():
    stripped = c.replace("'", "")
    if c in NT_FRAG and raw.get(NT_FRAG[c]):
        n = raw[NT_FRAG[c]] + raw.get(stripped, 0)
    else:
        n = 10 ** FIXED.get(c, 3.5)
    disp = c[0].upper() + c[1:] if c.startswith("i'") else c
    out_words[disp] = n
    if share >= 1:
        counts.pop(stripped, None)
    elif stripped in counts:
        counts[stripped] = counts[stripped] * (1 - share)

ranked = sorted(counts.items(), key=lambda kv: -kv[1])[:40000]
for w, n in ranked:
    disp = "I" if w == "i" else w
    out_words[disp] = max(out_words.get(disp, 0), n)

with open(f"{out}/words.tsv", "w", encoding="utf-8") as f:
    for w, n in sorted(out_words.items(), key=lambda kv: -kv[1]):
        f.write(f"{w}\t{math.log10(max(n, 1)):.2f}\n")

# ---------- emoji ----------
groups = json.load(open(groups_path, encoding="utf-8"))
kws = json.load(open(kw_path, encoding="utf-8"))
CAT = {
    "Smileys & Emotion": "smileys", "People & Body": "smileys", "Animals & Nature": "animals",
    "Food & Drink": "food", "Activities": "activities", "Travel & Places": "travel",
    "Objects": "objects", "Symbols": "symbols", "Flags": "flags",
}
with open(f"{out}/emoji.tsv", "w", encoding="utf-8") as f:
    for g in groups:
        cat = CAT.get(g["name"])
        if not cat:
            continue
        for e in g["emojis"]:
            words = [e["name"]] + [k.replace("_", " ") for k in kws.get(e["emoji"], [])]
            seen, uniq = set(), []
            for w in words:
                w = w.lower().replace("\t", " ").strip()
                if w and w not in seen:
                    seen.add(w); uniq.append(w)
            f.write(f"{cat}\t{e['emoji']}\t{1 if e['skin_tone_support'] else 0}\t{';'.join(uniq)}\n")
