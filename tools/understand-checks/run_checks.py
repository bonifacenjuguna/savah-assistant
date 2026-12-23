#!/usr/bin/env python3
"""The offline meaning rules (understand.rules) turn every sentence in vectors.tsv into the expected command."""
import pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
RULES = ROOT / "app/src/main/resources/savah/understand.rules"
VECTORS = ROOT / "app/src/test/resources/understand/vectors.tsv"


def load():
    macros, polite, times, meanings = {}, [], [], []

    def expand(p):
        for name, body in macros.items():
            p = p.replace("{" + name + "}", body)
        return re.compile(p.replace("(?<", "(?P<").replace("(?P<=", "(?<=").replace("(?P<!", "(?<!"), re.I)

    for line in RULES.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        kind, rest = line[0], line[2:]
        if kind == "F":
            polite.append(expand(rest))
            continue
        left, right = rest.split(" => ", 1)
        if kind == "D":
            macros[left] = expand(right).pattern.replace("(?P<", "(?<")
        elif kind == "T":
            times.append((expand(left), right))
        else:
            meanings.append((kind, expand(left), right))
    return polite, times, meanings


def fill(template, m):
    return re.sub(r"\$\{(\w+)\}", lambda g: m.group(int(g[1]) if g[1].isdigit() else g[1]) or "", template)


def rewrite(text, rules):
    polite, times, meanings = rules
    s = re.sub(r"\s+", " ", text.replace("\u2019", "'")).strip().rstrip(".!? ,")
    changed = True
    while changed:
        changed = False
        for p in polite:
            t = p.sub("", s, count=1).strip()
            if t and t != s:
                s, changed = t, True
    timed = s
    for p, out in times:
        timed = p.sub(lambda m: fill(out, m), timed)
    for kind, p, out in meanings:
        m = p.fullmatch(timed if kind in "Mm" else s)
        if m:
            return fill(out, m).strip()
    return s


def main():
    rules, wrong, total = load(), [], 0
    for line in VECTORS.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        said, want, _ = line.split(" => ")
        total += 1
        got = rewrite(said, rules)
        if got.lower() != want.lower():
            wrong.append(f"{said!r} -> {got!r}, wanted {want!r}")
    for w in wrong:
        print("FAIL", w)
    print(f"{'FAIL' if wrong else 'PASS'} understanding: {total - len(wrong)}/{total} sentences")
    return 1 if wrong else 0


if __name__ == "__main__":
    sys.exit(main())
