"""Merging two people's changes to the same note.

Each save says which version it started from. When someone else saved in between,
the two sets of changes are put together line by line (a three-way merge): changes
to different lines both stay. Where both changed the same lines, both versions of
those lines are kept, theirs first, so nothing anyone wrote is lost.
"""

from difflib import SequenceMatcher

Hunk = tuple[int, int, list[str]]  # replace base[i1:i2] with these lines


def _hunks(base: list[str], other: list[str]) -> list[Hunk]:
    sm = SequenceMatcher(None, base, other, autojunk=False)
    return [(i1, i2, other[j1:j2]) for tag, i1, i2, j1, j2 in sm.get_opcodes() if tag != "equal"]


def _apply(base: list[str], hunks: list[Hunk], start: int, end: int) -> list[str]:
    """base[start:end] with the hunks (all inside that range) applied."""
    out: list[str] = []
    at = start
    for i1, i2, lines in hunks:
        out += base[at:i1]
        out += lines
        at = i2
    out += base[at:end]
    return out


def _overlap(a: Hunk, b: Hunk) -> bool:
    # Two insertions at the same place clash too; touching ranges don't.
    if a[0] == a[1] and b[0] == b[1]:
        return a[0] == b[0]
    return a[0] < b[1] and b[0] < a[1] or a[0] == b[0]


def _lines(text: str) -> list[str]:
    lines = text.splitlines(keepends=True)
    # Make the last line end like the others, so a change there compares cleanly.
    if lines and not lines[-1].endswith("\n"):
        lines[-1] += "\n"
    return lines


def merge3(base: str, theirs: str, mine: str) -> tuple[str, bool]:
    """Merge `theirs` and `mine`, both edited from `base`. Returns (text, clashed)."""
    if theirs == mine or mine == base:
        return theirs, False
    if theirs == base:
        return mine, False
    ends_open = not (mine.endswith("\n") or theirs.endswith("\n"))
    b = _lines(base)
    tagged = [(h, 0) for h in _hunks(b, _lines(theirs))] + [(h, 1) for h in _hunks(b, _lines(mine))]
    tagged.sort(key=lambda x: (x[0][0], x[0][1], x[1]))

    out: list[str] = []
    at = 0
    clashed = False
    i = 0
    while i < len(tagged):
        # A group of changes that overlap one another.
        group = [tagged[i]]
        lo, hi = tagged[i][0][0], tagged[i][0][1]
        i += 1
        while i < len(tagged) and any(_overlap(tagged[i][0], g[0]) for g in group):
            group.append(tagged[i])
            lo, hi = min(lo, tagged[i][0][0]), max(hi, tagged[i][0][1])
            i += 1
        out += b[at:lo]
        sides = {s for _, s in group}
        if len(sides) == 1:
            out += _apply(b, [h for h, _ in group], lo, hi)
        else:
            t = _apply(b, [h for h, s in group if s == 0], lo, hi)
            m = _apply(b, [h for h, s in group if s == 1], lo, hi)
            if t == m:
                out += t
            else:
                clashed = True
                out += t + [line for line in m if line not in t]
        at = hi
    out += b[at:]
    text = "".join(out)
    if ends_open and text.endswith("\n"):
        text = text[:-1]
    return text, clashed
