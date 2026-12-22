"""Python twin of speech/SpokenText.kt. Both must give the results in app/src/test/resources/speech/tidy_vectors.tsv."""
import re

SMALL = {w: i for i, w in enumerate("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split())}
TENS = {w: (i + 2) * 10 for i, w in enumerate("twenty thirty forty fifty sixty seventy eighty ninety".split())}
UNITS = set("second seconds minute minutes hour hours day days week weeks percent am pm oclock people kilometers kilometres km miles kg kilos shillings dollars".split())
BEFORE = {"split", "between", "volume", "plus", "minus", "times", "calculate"}
AFTER = {"plus", "minus", "times", "divided", "multiplied"}
TIME_WORDS = {"today", "tomorrow", "tonight", "to"}
APPS = [("what's up", "whatsapp"), ("whats app", "whatsapp"), ("what's app", "whatsapp"), ("you tube", "youtube"), ("g mail", "gmail"), ("face book", "facebook"), ("tick tock", "tiktok")]


def at(w, i):
    return w[i] if 0 <= i < len(w) else None


def under100(w, i):
    word = at(w, i)
    if word in TENS:
        u = SMALL.get(at(w, i + 1))
        return (TENS[word] + u, i + 2) if u is not None and 1 <= u <= 9 else (TENS[word], i + 1)
    return (SMALL[word], i + 1) if word in SMALL else None


def under1000(w, i):
    a = under100(w, i)
    if a is None:
        if at(w, i) in ("a", "an") and at(w, i + 1) in ("hundred", "thousand"):
            a = (1, i + 1)
        else:
            return None
    if at(w, a[1]) != "hundred":
        return a
    value, nxt = a[0] * 100, a[1] + 1
    b = under100(w, nxt + 1 if at(w, nxt) == "and" else nxt)
    if b:
        value, nxt = value + b[0], b[1]
    return value, nxt


def number(w, i):
    a = under1000(w, i)
    if a is None:
        return None
    value, nxt = a
    if at(w, nxt) == "thousand":
        value, nxt = value * 1000, nxt + 1
        b = under1000(w, nxt + 1 if at(w, nxt) == "and" else nxt)
        if b:
            value, nxt = value + b[0], b[1]
    out = str(value)
    if at(w, nxt) == "point":
        j, digits = nxt + 1, ""
        while SMALL.get(at(w, j), 99) <= 9:
            digits, j = digits + str(SMALL[w[j]]), j + 1
        if digits:
            out, nxt = out + "." + digits, j
    return out, nxt


def tokens(w):
    out, i = [], 0
    while i < len(w):
        past = at(w, i + 1)
        if w[i] in ("half", "quarter") and (past == "past" or (w[i] == "quarter" and past == "to")):
            h = under100(w, i + 2)
            if h and 1 <= h[0] <= 12:
                t = f"{12 if h[0] == 1 else h[0] - 1}:45" if past == "to" else f"{h[0]}:{'30' if w[i] == 'half' else '15'}"
                out.append((" ".join(w[i:h[1]]), t))
                i = h[1]
                continue
        n = number(w, i)
        if n is None:
            out.append((w[i], None))
            i += 1
        else:
            out.append((" ".join(w[i:n[1]]), n[0]))
            i = n[1]
    return out


def as_int(v):
    return int(v) if v is not None and v.isdigit() else None


def merge_times(t):
    out, i = [], 0
    while i < len(t):
        h = as_int(t[i][1])
        m = as_int(t[i + 1][1]) if i + 1 < len(t) else None
        m = m if m is not None and 10 <= m <= 59 else None
        used = 2
        if i + 1 < len(t) and t[i + 1][0] == "oh":
            m = as_int(t[i + 2][1]) if i + 2 < len(t) else None
            m = m if m is not None and 1 <= m <= 9 else None
            used = 3
        if h is not None and 0 <= h <= 23 and m is not None:
            prev = out[-1][0] if out else None
            nxt = t[i + used][0] if i + used < len(t) else None
            if prev in ("at", "alarm") or (prev == "for" and len(out) > 1 and out[-2][0] == "alarm") or nxt in ("am", "pm"):
                out.append((" ".join(x[0] for x in t[i:i + used]), f"{h}:{m:02d}"))
                i += used
                continue
        out.append(t[i])
        i += 1
    return out


def quantity(t, i):
    value = t[i][1]
    if value is None:
        return False
    p = t[i - 1][0] if i > 0 else None
    p2 = t[i - 2][0] if i > 1 else None
    n = t[i + 1][0] if i + 1 < len(t) else None
    if ":" in value or (n is not None and (n in UNITS or n in AFTER)):
        return True
    if p is None:
        return False
    if p in BEFORE or (p == "to" and p2 == "volume") or (p == "by" and p2 in ("divided", "multiplied")) or (p == "off" and p2 == "percent"):
        return True
    v = as_int(value)
    return p == "at" and (n is None or n in TIME_WORDS) and (99 if v is None else v) <= 23


def split(text):
    w = text.lower().replace("o'clock", "oclock").replace("o clock", "oclock").split()
    out, i = [], 0
    while i < len(w):
        prev = out[-1] if out else None
        if w[i] in ("a", "p") and at(w, i + 1) == "m" and prev is not None and (prev in SMALL or prev in TENS or prev == "oclock" or all(c.isdigit() or c == ":" for c in prev)):
            out.append(w[i] + "m")
            i += 2
        else:
            out.append(w[i])
            i += 1
    return out


def tidy(text):
    t = merge_times(tokens(split(text)))
    s = " ".join(t[i][1] if quantity(t, i) else t[i][0] for i in range(len(t)))
    if s.startswith("what's "):
        s = "what is " + s[7:]
    s = re.sub(r"(\d) percent\b", r"\1%", s)
    s = re.sub(r"(\d) oclock\b", r"\1", s)
    if s.startswith(("calculate ", "what is ")):
        for word, sign in (("plus", "+"), ("minus", "-"), ("times", "*"), ("multiplied by", "*"), ("divided by", "/")):
            s = re.sub(rf"(?<=[\d%]) {word} (?=\d)", f" {sign} ", s)
    if s.startswith(("open ", "launch ", "start ")):
        for heard, name in APPS:
            s = s.replace(heard, name)
    return s
