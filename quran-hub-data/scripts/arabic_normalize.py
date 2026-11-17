"""Arabic normalisation for Quran search. The apps implement the same rules
(iOS: ArabicNormalizer.swift, Android: ArabicNormalizer.kt); all three are
checked against tests/normalize_vectors.json.

Rules, applied per character:
- drop harakat, Quranic annotation marks, small letters and tatweel
  (U+0610-061A, U+064B-065F, U+0670, U+06D6-06ED, U+08D3-08FF, U+0640)
- drop digits (Arabic-Indic, Persian, Western) and punctuation
- alef forms آ أ إ ٱ ٲ ٳ ٵ -> ا ; ى -> ي ; ة -> ه ; ؤ -> و ; ئ -> ي ; ء dropped
- anything else that is not an Arabic letter becomes a space; spaces collapse

search_key() then drops every alef: the Uthmani script often omits alefs that
everyday spelling writes (ٱلْعَـٰلَمِينَ = العلمين vs العالمين), so both the index
and queries compare alef-less word skeletons.
"""
from __future__ import annotations

ALEFS = set("آأإٱٲٳٵ")
MAP = {"ى": "ي", "ة": "ه", "ؤ": "و", "ئ": "ي", "ی": "ي", "ک": "ك"}


def _dropped(cp: int) -> bool:
    return (0x0610 <= cp <= 0x061A or 0x064B <= cp <= 0x065F or cp == 0x0670
            or 0x06D6 <= cp <= 0x06ED or 0x08D3 <= cp <= 0x08FF or cp == 0x0640 or cp == 0x0621)


def _letter(cp: int) -> bool:
    return 0x0620 <= cp <= 0x064A or 0x066E <= cp <= 0x06D3 or cp == 0x06D5


def normalize(text: str) -> str:
    out = []
    for ch in text:
        cp = ord(ch)
        if _dropped(cp):
            continue
        if ch in ALEFS:
            out.append("ا")
        elif ch in MAP:
            out.append(MAP[ch])
        elif _letter(cp):
            out.append(ch)
        else:
            out.append(" ")
    return " ".join("".join(out).split())


def search_key(text: str) -> str:
    """Alef-less skeleton of normalize(text); what the FTS index stores and queries use."""
    return " ".join(w for w in (word.replace("ا", "") for word in normalize(text).split(" ")) if w)
