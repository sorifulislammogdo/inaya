#!/usr/bin/env python3
"""Inaya — builds launcher icons and the in-app logo from inaya_avatar.svg.

Copyright 2026 Soriful Islam Mogdo (Mogdo Studio) — Apache-2.0.

Usage (developer machine, needs `pip install resvg-py`):
    python3 tools/make_icons.py

Outputs:
    design/icon_master.svg                      (master artwork, cropped to face/bust)
    app/src/main/res/mipmap-*/ic_launcher.png   (legacy launcher icons)
    app/src/main/res/mipmap-*/ic_launcher_round.png
    app/src/main/res/drawable/ic_launcher_foreground.xml  (adaptive icon foreground)
    app/src/main/res/drawable/ic_launcher_background.xml  (adaptive icon background)
    app/src/main/res/drawable/ic_inaya_logo.xml           (in-app brand mark)
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AVATAR = os.path.join(ROOT, "app/src/main/assets/avatar/inaya_avatar.svg")
RES = os.path.join(ROOT, "app/src/main/res")
DESIGN = os.path.join(ROOT, "design")

# Crop window (avatar user units) used for the icon: face + bust.
ICON_VIEWBOX = (120, 74, 360, 360)


def read_avatar():
    with open(AVATAR, "r", encoding="utf-8") as fh:
        return fh.read()


def inner_svg(svg):
    start = svg.index(">", svg.index("<svg")) + 1
    end = svg.rindex("</svg>")
    return svg[start:end]


def icon_svg(avatar_svg, shape):
    x, y, w, h = ICON_VIEWBOX
    inner = inner_svg(avatar_svg)
    if shape == "circle":
        clip = '<clipPath id="iconClip"><circle cx="%d" cy="%d" r="%d"/></clipPath>' % (x + w / 2, y + h / 2, w / 2)
    elif shape == "rounded":
        clip = '<clipPath id="iconClip"><rect x="%d" y="%d" width="%d" height="%d" rx="%d"/></clipPath>' % (x, y, w, h, w * 0.22)
    else:  # full bleed (master art)
        clip = '<clipPath id="iconClip"><rect x="%d" y="%d" width="%d" height="%d"/></clipPath>' % (x, y, w, h)
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="{x} {y} {w} {h}" width="512" height="512">'
        '<defs>'
        '<linearGradient id="iconBg" x1="0" y1="0" x2="0.6" y2="1">'
        '<stop offset="0" stop-color="#FFD3A6"/><stop offset="0.42" stop-color="#E7A06C"/>'
        '<stop offset="0.78" stop-color="#8A4F45"/><stop offset="1" stop-color="#3A2329"/>'
        '</linearGradient>'
        '<radialGradient id="iconGlow" cx="0.5" cy="0.3" r="0.6">'
        '<stop offset="0" stop-color="#FFF1DD" stop-opacity="0.85"/>'
        '<stop offset="1" stop-color="#FFF1DD" stop-opacity="0"/>'
        '</radialGradient>'
        '{clip}'
        '</defs>'
        '<g clip-path="url(#iconClip)">'
        '<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="url(#iconBg)"/>'
        '<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="url(#iconGlow)"/>'
        '{inner}'
        '</g>'
        '</svg>'
    ).format(x=x, y=y, w=w, h=h, clip=clip, inner=inner)


def render_png(svg_text, path, size):
    import resvg_py  # type: ignore

    data = resvg_py.svg_to_bytes(svg_string=svg_text, width=size, height=size)
    with open(path, "wb") as fh:
        fh.write(bytes(data))


# ---------------------------------------------------------------------------
# Vector drawables (adaptive icon foreground + in-app logo)
# ---------------------------------------------------------------------------
NUM = re.compile(r"-?\d+(?:\.\d+)?")


def map_path(d, s, ox, oy):
    """Scale an absolute-coordinate path (M/L/C/Q/Z) around the face centre."""
    tokens = re.findall(r"[MLCQZmlcqz]|-?\d+(?:\.\d+)?", d)
    out = []
    is_x = True
    for tok in tokens:
        if tok in "MLCQZmlcqz":
            out.append(tok)
            is_x = True
        else:
            v = float(tok)
            if is_x:
                out.append(("%.2f" % (ox + (v - 300.0) * s)).rstrip("0").rstrip("."))
            else:
                out.append(("%.2f" % (oy + (v - 250.0) * s)).rstrip("0").rstrip("."))
            is_x = not is_x
    return " ".join(out)


def mirror_path(d):
    """Mirror an absolute path around x = 300."""
    tokens = re.findall(r"[MLCQZmlcqz]|-?\d+(?:\.\d+)?", d)
    out = []
    is_x = True
    for tok in tokens:
        if tok in "MLCQZmlcqz":
            out.append(tok)
            is_x = True
        else:
            v = float(tok)
            out.append(("%.2f" % ((600.0 - v) if is_x else v)).rstrip("0").rstrip("."))
            is_x = not is_x
    return " ".join(out)


def circle_path(cx, cy, rx, ry=None):
    ry = rx if ry is None else ry
    return (
        "M %.2f %.2f a %.2f %.2f 0 1 0 %.2f 0 a %.2f %.2f 0 1 0 %.2f 0 Z"
        % (cx - rx, cy, rx, ry, rx * 2, rx, ry, -rx * 2)
    )


def vector_body(s, ox, oy):
    """Build the <path> elements of the brand mark at scale s around (ox, oy)."""
    def P(d, fill=None, stroke=None, sw=None, opacity=None, cap=True):
        attrs = ['android:pathData="%s"' % map_path(d, s, ox, oy)]
        if fill:
            attrs.append('android:fillColor="%s"' % fill)
        if stroke:
            attrs.append('android:strokeColor="%s"' % stroke)
            attrs.append('android:strokeWidth="%.2f"' % (sw * s))
            if cap:
                attrs.append('android:strokeLineCap="round"')
                attrs.append('android:strokeLineJoin="round"')
        if opacity is not None:
            attrs.append('android:fillAlpha="%s"' % opacity)
        return "    <path " + " ".join(attrs) + " />"

    parts = []
    SKIN, SKIN_D, HAIR, HAIR_F, CLOTH, LINE = "#F8D5BE", "#E8B095", "#4A2B1C", "#5E3A26", "#6C8D79", "#3D2418"
    # back hair
    parts.append(P("M 300 84 C 404 84 474 158 476 262 C 478 342 492 424 518 522 C 536 592 534 664 506 726 L 420 726 C 438 664 432 592 418 522 L 182 522 C 168 592 162 664 180 726 L 94 726 C 66 664 64 592 82 522 C 108 424 122 342 124 262 C 126 158 196 84 300 84 Z", fill=HAIR))
    # torso + neckline
    parts.append(P("M 300 468 C 248 468 198 478 150 505 C 104 531 82 592 72 800 L 528 800 C 518 592 496 531 450 505 C 402 478 352 468 300 468 Z", fill=CLOTH))
    parts.append(P("M 254 474 C 266 512 334 512 346 474 L 346 464 L 254 464 Z", fill=SKIN))
    parts.append(P("M 250 470 C 264 518 336 518 350 470", stroke="#D9CDB9", sw=7))
    parts.append(P("M 300 516 L 300 800", stroke="#45614F", sw=3, cap=False))
    # neck
    parts.append(P("M 268 368 L 268 448 C 268 468 260 480 246 490 L 354 490 C 340 480 332 468 332 448 L 332 368 Z", fill=SKIN_D))
    # ears + face
    parts.append(P(circle_path(190, 284, 15, 25), fill=SKIN))
    parts.append(P(circle_path(410, 284, 15, 25), fill=SKIN))
    parts.append(P("M 300 148 C 366 148 408 196 408 264 C 408 320 380 362 340 386 C 322 397 310 402 300 402 C 290 402 278 397 260 386 C 220 362 192 320 192 264 C 192 196 234 148 300 148 Z", fill=SKIN))
    # brows
    parts.append(P("M 228 244 Q 252 231 281 239", stroke=LINE, sw=6.5))
    parts.append(P("M 372 244 Q 348 231 319 239", stroke=LINE, sw=6.5))
    # eyes
    for cx in (256, 344):
        lash = "M 227 279 C 234 258 252 245 272 250 C 280 252 286 258 288 266 C 280 259 268 256 256 259 C 243 262 234 270 229 283 Z"
        lash_x = lash if cx == 256 else mirror_path(lash)
        parts.append(P(circle_path(cx, 282, 25, 21.5), fill="#FFF7F1"))
        parts.append(P(circle_path(cx, 284, 18), fill="#C98A45"))
        parts.append(P(circle_path(cx, 285, 7.5, 9), fill="#24130C"))
        parts.append(P(circle_path(cx + 7.5 if cx == 256 else cx - 7.5, 272.5, 5.5), fill="#FFFFFF"))
        parts.append(P(lash_x, fill="#2C1911"))
    # blush
    parts.append(P(circle_path(226, 326, 26, 11), fill="#F48080", opacity="0.38"))
    parts.append(P(circle_path(374, 326, 26, 11), fill="#F48080", opacity="0.38"))
    # mouth
    parts.append(P("M 276 349 Q 288 344 300 348 Q 312 344 324 349", stroke="#A6504D", sw=3))
    parts.append(P("M 287 358 Q 300 365 313 358", stroke="#F3A39B", sw=3))
    # front hair locks
    parts.append(P("M 296 104 C 216 106 152 166 146 266 C 143 336 136 402 120 470 C 108 522 102 574 116 626 C 134 582 154 534 164 486 C 170 452 172 420 176 388 C 182 330 186 280 204 238 C 222 196 252 158 296 132 Z", fill=HAIR_F))
    parts.append(P("M 304 104 C 384 106 448 166 454 266 C 457 336 464 402 480 470 C 492 522 498 574 484 626 C 466 582 446 534 436 486 C 430 452 428 420 424 388 C 418 330 414 280 396 238 C 378 196 348 158 304 132 Z", fill=HAIR_F))
    # bangs
    parts.append(P("M 184 256 C 186 168 238 108 300 106 C 362 108 414 168 416 256 C 406 228 392 204 376 190 C 378 218 370 242 352 260 C 348 234 338 212 324 196 C 314 228 300 252 280 270 C 282 240 278 212 268 192 C 250 214 232 238 224 264 C 218 240 208 222 196 210 C 192 224 188 240 184 256 Z", fill=HAIR_F))
    parts.append(P("M 222 160 C 258 134 342 134 378 160", stroke="#9A6A48", sw=7))
    return "\n".join(parts)


def vector_drawable(viewport, width_dp, height_dp, body, extra_defs=""):
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<!-- Generated by tools/make_icons.py from inaya_avatar.svg. Do not edit by hand. -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    xmlns:aapt="http://schemas.android.com/aapt"\n'
        '    android:width="{w}dp"\n'
        '    android:height="{h}dp"\n'
        '    android:viewportWidth="{vw}"\n'
        '    android:viewportHeight="{vh}">\n'
        '{defs}{body}\n'
        '</vector>\n'
    ).format(w=width_dp, h=height_dp, vw=viewport[0], vh=viewport[1], defs=extra_defs, body=body)


def write_text(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(text)


def main():
    avatar = read_avatar()
    os.makedirs(DESIGN, exist_ok=True)

    master = icon_svg(avatar, "full")
    write_text(os.path.join(DESIGN, "icon_master.svg"), master)

    rounded = icon_svg(avatar, "rounded")
    circle = icon_svg(avatar, "circle")
    write_text(os.path.join(DESIGN, "icon_rounded.svg"), rounded)
    write_text(os.path.join(DESIGN, "icon_circle.svg"), circle)

    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for name, size in densities.items():
        out_dir = os.path.join(RES, "mipmap-" + name)
        os.makedirs(out_dir, exist_ok=True)
        render_png(rounded, os.path.join(out_dir, "ic_launcher.png"), size)
        render_png(circle, os.path.join(out_dir, "ic_launcher_round.png"), size)
        print("rendered", name, size)

    # Adaptive icon foreground: 108x108 viewport, content in the 66x66 safe zone.
    fg = vector_drawable((108, 108), 108, 108, vector_body(0.135, 54, 45))
    write_text(os.path.join(RES, "drawable/ic_launcher_foreground.xml"), fg)

    # Adaptive icon background: warm radial gradient.
    bg = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    xmlns:aapt="http://schemas.android.com/aapt"\n'
        '    android:width="108dp" android:height="108dp"\n'
        '    android:viewportWidth="108" android:viewportHeight="108">\n'
        '    <path android:pathData="M0,0h108v108h-108z">\n'
        '        <aapt:attr name="android:fillColor">\n'
        '            <gradient android:type="radial" android:centerX="54" android:centerY="34"\n'
        '                android:gradientRadius="86" android:startColor="#FFD9B0"\n'
        '                android:centerColor="#B7684C" android:endColor="#33202A" />\n'
        '        </aapt:attr>\n'
        '    </path>\n'
        '</vector>\n'
    )
    write_text(os.path.join(RES, "drawable/ic_launcher_background.xml"), bg)

    # In-app brand mark: circular badge with the same face artwork.
    badge = ('    <path android:pathData="M 54 30 a 30 30 0 1 0 0 60 a 30 30 0 1 0 0 -60 Z" '
             'android:fillColor="#3A2620" />\n')
    logo = vector_drawable((108, 108), 96, 96, badge + vector_body(0.118, 54, 47))
    write_text(os.path.join(RES, "drawable/ic_inaya_logo.xml"), logo)

    print("icons done")


if __name__ == "__main__":
    try:
        main()
    except ImportError as exc:
        print("Missing dependency:", exc)
        sys.exit(1)
