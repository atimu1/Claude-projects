"""Builds the watch's offline dictionary from CC-CEDICT (cedict-json) + jieba word frequencies.

Output: one line per entry, sorted most common first:
    simplified \t pinyin with tone marks \t english senses joined by " / " \t frequency
CC-CEDICT is CC BY-SA 4.0 (MDBG); jieba's dict.txt is MIT.
Usage: python3 build_dict.py cedict.json jieba_dict.txt out.tsv
"""
import json, re, sys, unicodedata

MARKS = {1: '\u0304', 2: '\u0301', 3: '\u030c', 4: '\u0300'}

def mark(syl):
    m = re.fullmatch(r"([A-Za-zü:]+)([1-5])", syl)
    if not m:
        return syl.replace('u:', 'ü')
    base, tone = m.group(1).replace('u:', 'ü').replace('U:', 'Ü'), int(m.group(2))
    if tone == 5:
        return base
    low = base.lower()
    i = -1
    for v in 'ae':
        if v in low:
            i = low.index(v); break
    if i < 0 and 'ou' in low:
        i = low.index('o')
    if i < 0:
        vs = [k for k, c in enumerate(low) if c in 'iouü']
        i = vs[-1] if vs else -1
    if i < 0:
        return base
    return unicodedata.normalize('NFC', base[:i + 1] + MARKS[tone] + base[i + 1:])

def pinyin(p):
    return ' '.join(mark(s) for s in p.split())

def main(src, freqf, out):
    freq = {}
    for line in open(freqf, encoding='utf-8'):
        parts = line.split()
        if len(parts) >= 2 and parts[1].isdigit():
            freq[parts[0]] = int(parts[1])
    rows = []
    for e in json.load(open(src, encoding='utf-8')):
        s, eng = e['simplified'], [x.replace('\t', ' ') for x in e['english']]
        rows.append((freq.get(s, 0), s, pinyin(e['pinyin']), ' / '.join(eng)))
    rows.sort(key=lambda r: -r[0])
    with open(out, 'w', encoding='utf-8') as f:
        for fr, s, p, d in rows:
            f.write(f"{s}\t{p}\t{d}\t{fr}\n")
    print(len(rows), 'entries')

main(*sys.argv[1:4])
