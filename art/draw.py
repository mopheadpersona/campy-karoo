#!/usr/bin/env python3
"""The add-on's line drawings, from points to paths.

    python3 art/draw.py [folder]     writes Shapes.kt for the app, and a page to look at them into the folder

Our own drawing of the inner side of a right-hand Ergopower lever, its outline drawn after a photo,
and of the handlebar as the rider sees it. The left lever is the right one mirrored. Units: the
lever about as in the photo, nose to the left; the handlebar in pixels of a Karoo screen, 480 wide.

A drawing is a list of layers, painted in this order: which part it is, a plain shape or a tube or
its tape, the names of the line's and the fill's colour (Tone in Look.kt), the line's width, the path.
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
KOTLIN = os.path.join(HERE, "../extension/app/src/main/kotlin/local/karoo/campy/Shapes.kt")


def num(v):
    s = "%.1f" % v
    return s[:-2] if s.endswith(".0") else s


def smooth(points, closed=False):
    """A curve through the points (Catmull-Rom as Beziers). A point with a third value "c" is a corner."""
    pts = [(p[0], p[1]) for p in points]
    corner = [len(p) > 2 for p in points]
    n = len(pts)
    out = ["M%s,%s" % (num(pts[0][0]), num(pts[0][1]))]
    for i in range(n if closed else n - 1):
        p1, p2 = pts[i], pts[(i + 1) % n]
        p0 = pts[(i - 1) % n] if (closed or i > 0) else p1
        p3 = pts[(i + 2) % n] if (closed or i + 2 < n) else p2
        if corner[i]:
            p0 = p1
        if corner[(i + 1) % n]:
            p3 = p2
        c1 = (p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6)
        c2 = (p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6)
        out.append("C%s,%s %s,%s %s,%s" % tuple(num(v) for v in (*c1, *c2, *p2)))
    return "".join(out) + ("Z" if closed else "")


def circle(x, y, r):
    return "M%s,%sa%s,%s 0 1,0 %s,0a%s,%s 0 1,0 %s,0Z" % tuple(num(v) for v in (x - r, y, r, r, 2 * r, r, r, -2 * r))


def box(l, t, r, b, c):
    return "M%s,%sH%sa%s,%s 0 0,1 %s,%sV%sa%s,%s 0 0,1 %s,%sH%sa%s,%s 0 0,1 %s,%sV%sa%s,%s 0 0,1 %s,%sZ" % tuple(num(v) for v in (
        l + c, t, r - c, c, c, c, c, b - c, c, c, -c, c, l + c, c, c, -c, -c, t + c, c, c, c, -c))


def flip(points, about=240):
    return [(2 * about - p[0], *p[1:]) for p in points]


# ------------------------------------------------------------- the lever, inner side, nose left
C = "c"
HOOD = [(229, 200), (231, 178), (240, 148), (262, 122), (290, 108), (318, 107), (345, 116), (371, 141), (395, 170), (420, 190),
        (447, 200), (480, 202), (520, 199), (560, 193), (600, 185), (650, 174), (690, 168), (734, 164, C),
        (728, 200), (717, 233), (706, 262), (690, 310), (683, 335), (668, 354), (645, 367),
        (600, 370), (509, 369), (430, 369), (385, 367), (350, 361), (328, 350), (311, 333), (299, 311, C),
        (290, 304), (277, 306, C), (264, 286), (251, 262), (238, 232)]
COVER = [(251, 262), (300, 268), (350, 281), (400, 300), (440, 319), (475, 343), (509, 369)]
PIVOT = [(277, 306, C), (290, 304), (299, 311, C), (303, 325, C), (290, 321, C), (283, 316)]
BLADE_FRONT = [(290, 318, C), (293, 334), (304, 358), (316, 388), (327, 424), (350, 465), (395, 520), (440, 578), (470, 630), (489, 684, C)]
BLADE_BREAK = [(489, 684, C), (499, 690), (510, 684), (521, 679), (532, 685, C)]
BLADE_REAR = [(532, 685, C), (525, 650), (518, 615), (505, 580), (490, 545), (470, 515), (445, 480), (427, 442), (424, 412), (429, 386), (430, 364, C)]
BEVEL = [(299, 314), (308, 332), (322, 352), (334, 376), (337, 398), (341, 424), (362, 464), (406, 519), (450, 577), (480, 630), (497, 686)]
PADDLE = [(495, 552), (494, 535), (499, 526), (507, 522), (518, 524), (530, 530), (540, 538), (549, 549), (558, 565), (566, 585), (571, 603),
          (570, 619), (563, 632), (550, 642), (537, 647), (524, 646, C), (518, 615), (505, 580)]
PADDLE_HOLE = [(512, 553), (513, 548), (517, 546), (523, 548), (531, 555), (539, 567), (547, 588), (552, 604), (552, 617), (546, 625),
               (538, 628), (531, 622), (524, 600), (517, 573)]
WELL = [(541, 270), (544, 261), (552, 256), (570, 259), (595, 264), (620, 269), (638, 274), (649, 283), (654, 294), (652, 303), (640, 318),
        (628, 333), (620, 343), (612, 348), (598, 344), (575, 336), (556, 330), (549, 324), (546, 305)]
THUMB = [(549, 272), (551, 265), (558, 264), (585, 268), (612, 274), (634, 280), (643, 286), (646, 293), (643, 301), (639, 308), (650, 316),
         (661, 327), (667, 338), (667, 346), (662, 350), (655, 346), (649, 337), (640, 332), (626, 326), (610, 318), (597, 314), (580, 315),
         (564, 315), (557, 311), (553, 298)]
THUMB_CREASE = [(584, 269), (590, 285), (600, 301), (614, 310), (636, 318), (655, 331)]
GRIP = [[(281, 152), (300, 141), (328, 133), (356, 131)], [(284, 171), (310, 158), (336, 149), (359, 146)], [(298, 181), (322, 169), (350, 161), (377, 158)]]
BUTTON = (333, 229, 15)          # the Smart Button
MODE = (529, 308, 10)
LED = (517, 268, 7)
SCREW = (375, 325, 11)

blade = smooth(BLADE_FRONT) + smooth(BLADE_BREAK)[len("M489,684"):] + smooth(BLADE_REAR)[len("M532,685"):]
LEVER = [
    ("PADDLE", "SHAPE", "INK", "PART", 5, smooth(PADDLE, True) + smooth(PADDLE_HOLE, True)),
    ("BLADE", "SHAPE", "INK", "BODY", 5, blade),
    ("BEVEL", "SHAPE", "FINE", None, 2.5, smooth(BEVEL)),
    ("PIVOT", "SHAPE", "INK", "PART", 4, smooth(PIVOT, True)),
    ("HOOD", "SHAPE", "INK", "BODY", 6, smooth(HOOD, True)),
    ("COVER", "SHAPE", "INK", None, 3.5, smooth(COVER)),
    ("GRIP", "SHAPE", "FINE", None, 3, "".join(smooth(g) for g in GRIP)),
    ("WELL", "SHAPE", "INK", "SHADE", 3.5, smooth(WELL, True)),
    ("THUMB", "SHAPE", "INK", "PART", 5, smooth(THUMB, True)),
    ("CREASE", "SHAPE", "FINE", None, 2.5, smooth(THUMB_CREASE)),
    ("SMALL", "SHAPE", "FINE", None, 3, circle(*MODE) + circle(*LED) + circle(*SCREW) + circle(SCREW[0], SCREW[1], 4)),
]

# ------------------------------------------------------------- the handlebar, as the rider sees it
# A one-piece bar and stem, drawn after a photo from above (in its pixels, the left half). The photo
# is turned by 1.65 degrees around the middle of the tops, so the points are turned back; the right
# half is the left one mirrored. The stem is drawn shorter than it is.
MIDDLE = (782, 1065)
TURN = 0.0288
SCALE = 0.29
CENTRE_Y = 190                                     # where the middle of the tops lies on the screen


def seen(points):
    """From the photo to the screen."""
    out = []
    for x, y, *corner in points:
        dx, dy = x - MIDDLE[0], y - MIDDLE[1]
        out.append((240 + (dx - dy * TURN) * SCALE, CENTRE_Y + (dy + dx * TURN) * SCALE, *corner))
    return out


def both(points, closed=False):
    """The left half and its mirror image."""
    left = seen(points)
    return smooth(left, closed) + smooth(flip(left), closed)


def across(half):
    """A shape around the middle line, from the half widths at each distance behind the tops' middle."""
    return [(240 - w * SCALE, CENTRE_Y + y * SCALE, *c) for w, y, *c in half] + [(240 + w * SCALE, CENTRE_Y + y * SCALE, *c) for w, y, *c in reversed(half) if w]


HOODS = [(144, 441), (161, 446), (179, 457), (194, 471), (206, 489), (213, 507), (213, 524), (206, 543), (197, 560), (189, 577), (184, 596),
         (181, 616), (178, 645), (177, 680), (178, 712), (176, 745), (174, 780), (174, 812), (174, 836), (169, 858, C),
         (141, 863), (100, 857), (62, 853), (46, 845), (36, 829), (35, 806), (38, 770), (42, 725), (48, 690), (53, 645), (61, 600), (72, 558),
         (85, 520), (99, 481), (113, 456), (127, 444)]
THUMBS = [(174, 716, C), (182, 723), (190, 738), (193, 751), (188, 768), (181, 784), (173, 798, C)]
GRIPS = [[(92, 541), (120, 552), (158, 552), (196, 537)], [(82, 572), (115, 582), (150, 580), (180, 566)], [(74, 604), (108, 612), (142, 610), (168, 600)],
         [(64, 680), (92, 690), (120, 696)], [(58, 735), (88, 747), (119, 755)], [(54, 790), (86, 804), (119, 814)]]
TAPE = [(37, 838, C), (36, 870), (33, 905), (33, 942), (36, 980), (45, 1013), (60, 1044), (80, 1075), (105, 1103), (135, 1126), (165, 1143), (200, 1150),
        (232, 1155), (256, 1156, C), (253, 1100), (251, 1050), (253, 994, C), (234, 991), (214, 989), (198, 982), (186, 970), (181, 935), (175, 890), (170, 850, C)]
WRAPS = [[(38, 893), (95, 885), (172, 889)], [(36, 928), (85, 914), (130, 909), (178, 914)], [(36, 962), (72, 945), (118, 929), (180, 928)],
         [(50, 1020), (80, 995), (112, 965), (150, 945), (183, 946)], [(82, 1076), (106, 1040), (130, 998), (166, 960)],
         [(134, 1125), (146, 1090), (160, 1040), (200, 985)], [(196, 1149), (200, 1110), (206, 1060), (212, 990)]]
RING = [(253, 994, C), (251, 1050), (253, 1100), (256, 1156, C), (305, 1152, C), (303, 1060), (304, 997, C)]
DROPS = [(106, 1100, C), (108, 1135), (111, 1158), (119, 1171), (150, 1180), (182, 1170), (192, 1158), (196, 1140, C)]
DROPS_CAP = [(112, 1158), (150, 1163), (192, 1157)]
# Half widths of the stem, and how far behind the middle of the tops; from 235 on it is 120 shorter than on the bike.
STEM = [(480, -80, C), (480, 68, C), (142, 68), (116, 70), (101, 76), (90, 87), (84, 106), (79, 135), (74, 175), (71, 215), (66, 255), (62, 280), (54, 305),
        (40, 324), (21, 336), (0, 339)]
CAP_Y = CENTRE_Y + 230 * SCALE
PANEL = [(240 + x * SCALE, CENTRE_Y + y * SCALE, C) for x, y in ((145, -74), (474, -74), (474, 62), (145, 62))]
R_BUTTON = flip(seen([(207, 520)]))[0]


def straight(points):
    return "M" + "L".join("%s,%s" % (num(x), num(y)) for x, y, *_ in points) + "Z"


KAROO_L, KAROO_T, KAROO_R, KAROO_B = 210, 34, 270, 132

BAR = [
    ("DROPS", "SHAPE", "INK", "PART", 4, both(DROPS, True)),
    ("DROPS_CAP", "SHAPE", "FINE", None, 2.5, both(DROPS_CAP)),
    ("ARM", "SHAPE", "INK", "PART", 4, "M232,120V174H248V120Z"),
    ("TAPE", "SHAPE", "INK", "PART", 4.5, both(TAPE, True)),
    ("WRAPS", "SHAPE", "FINE", None, 2.5, "".join(both(w) for w in WRAPS)),
    ("STEM", "SHAPE", "INK", "BODY", 4.5, smooth(across(STEM), True)),
    ("PANEL", "SHAPE", "FINE", "TRIM", 2, straight(PANEL)),
    ("RINGS", "SHAPE", "INK", "SHADE", 4, both(RING, True)),
    ("CAP", "SHAPE", "INK", "PART", 4, circle(240, CAP_Y, 52 * SCALE)),
    ("CAP_BOLT", "SHAPE", "FINE", None, 3, circle(240, CAP_Y, 18 * SCALE) + "M240,%sV%s" % (num(CAP_Y + 54 * SCALE), num(CENTRE_Y + 337 * SCALE))),
    ("KAROO_KEYS", "SHAPE", "INK", "PART", 3, "".join(box(x, y, x + 8, y + 22, 3) for x in (KAROO_L - 4, KAROO_R - 4) for y in (KAROO_T + 16, KAROO_T + 60))),
    ("KAROO", "SHAPE", "INK", "PART", 4.5, box(KAROO_L, KAROO_T, KAROO_R, KAROO_B, 12)),
    ("KAROO_SCREEN", "SHAPE", "FINE", "GLASS", 2.5, box(KAROO_L + 7, KAROO_T + 10, KAROO_R - 7, KAROO_B - 15, 4)),
    ("THUMBS", "SHAPE", "INK", "SHADE", 4, both(THUMBS, True)),
    ("HOODS", "SHAPE", "INK", "BODY", 5, both(HOODS, True)),
    ("GRIPS", "SHAPE", "FINE", None, 2.5, "".join(both(g) for g in GRIPS)),
]


# ------------------------------------------------------------- out
# The app's own colours are in Look.kt; these are for the pictures here.
LOOKS = {
    "day": dict(PAGE="#eceff2", INK="#14181c", FINE="#8b98a3", BODY="#ffffff", PART="#dfe5ea", SHADE="#c3ccd4", GLASS="#cfe3f7", TRIM="#b7c8c5", ACCENT="#1473e6", OK="#1faa59"),
    "night": dict(PAGE="#000000", INK="#ffffff", FINE="#77838d", BODY="#22282e", PART="#363f47", SHADE="#11161a", GLASS="#17324d", TRIM="#4d615e", ACCENT="#4aa3ff", OK="#37d67a"),
}
WALL = 4                      # how thick a tube's outline is


def svg_layers(layers, look):
    out = []
    for name, kind, line, fill, width, d in layers:
        if kind == "TUBE":
            out.append("<path d='%s' fill='none' stroke='%s' stroke-width='%s' stroke-linecap='round'/>" % (d, look[line], width))
            out.append("<path d='%s' fill='none' stroke='%s' stroke-width='%s' stroke-linecap='round'/>" % (d, look[fill], width - 2 * WALL))
        elif kind == "TAPE":
            out.append("<path d='%s' fill='none' stroke='%s' stroke-width='%s' stroke-dasharray='2 11'/>" % (d, look[line], width))
        else:
            out.append("<path d='%s' fill='%s' fill-rule='evenodd' stroke='%s' stroke-width='%s' stroke-linejoin='round' stroke-linecap='round'/>" % (d, look[fill] if fill else "none", look[line], width))
    return "\n".join(out)


def lever_svg(look, w, mirrored=False):
    x, y, vw, vh = 205, 85, 550, 625
    bx, by, br = BUTTON
    inner = svg_layers(LEVER, look)
    inner += "<circle cx='%d' cy='%d' r='34' fill='%s' opacity='.25'/><circle cx='%d' cy='%d' r='%d' fill='%s' stroke='%s' stroke-width='5'/>" % (bx, by, look["ACCENT"], bx, by, br + 2, look["ACCENT"], look["INK"])
    if mirrored:
        inner = "<g transform='translate(%d 0) scale(-1 1)'>%s</g>" % (2 * x + vw, inner)
    return "<svg xmlns='http://www.w3.org/2000/svg' width='%d' height='%d' viewBox='%d %d %d %d' style='background:%s'>%s</svg>" % (w, w * vh / vw, x, y, vw, vh, look["PAGE"], inner)


def bar_svg(look, w):
    dots = "".join("<circle cx='%s' cy='%s' r='7.5' fill='%s' stroke='%s' stroke-width='3'/>" % (x, R_BUTTON[1], look["ACCENT"], look["INK"]) for x in (480 - R_BUTTON[0], R_BUTTON[0]))
    return "<svg xmlns='http://www.w3.org/2000/svg' width='%d' height='%d' viewBox='0 0 480 290' style='background:%s'>%s%s</svg>" % (w, w * 290 / 480, look["PAGE"], svg_layers(BAR, look), dots)


def kotlin():
    def layers(name, about, items):
        out = ["    /** %s */" % about, "    val %s = listOf(" % name]
        for part, kind, line, fill, width, d in items:
            pieces = [d[i:i + 130] for i in range(0, len(d), 130)]
            text = " +\n            ".join('"%s"' % p for p in pieces)
            out.append("        Layer(\"%s\", Kind.%s, Tone.%s, %s, %sf,\n            %s)," % (part, kind, line, "Tone." + fill if fill else "null", num(width), text))
        return out + ["    )", ""]
    out = ["package local.karoo.campy", "", "/** The add-on's line drawings. Written by art/draw.py: change the points there, not here. */", "object Shapes {",
           "    /** A plain shape, a tube (a wide line with a narrower one on it) or the stripes of its tape. */",
           "    enum class Kind { SHAPE, TUBE, TAPE }", "",
           "    class Layer(val part: String, val kind: Kind, val line: Tone, val fill: Tone?, val width: Float, val path: String)", "",
           "    /** The Smart Button on [LEVER]. */",
           "    const val BUTTON_X = %sf" % num(BUTTON[0]), "    const val BUTTON_Y = %sf" % num(BUTTON[1]), "    const val BUTTON_R = %sf" % num(BUTTON[2]), "",
           "    /** The right Smart Button on [BAR]; the left one is as far from the other edge of its [BAR_WIDTH]. */",
           "    const val BAR_BUTTON_X = %sf" % num(R_BUTTON[0]), "    const val BAR_BUTTON_Y = %sf" % num(R_BUTTON[1]), "    const val BAR_WIDTH = 480f", "    const val BAR_HEIGHT = 290f", "",
           "    /** The middle of the Karoo's screen on [BAR]. */",
           "    const val SCREEN_X = 240f", "    const val SCREEN_Y = %sf" % num((KAROO_T + 10 + KAROO_B - 15) / 2), "",
           "    /** How thick a tube's outline is. */", "    const val WALL = %sf" % num(WALL), ""]
    out += layers("LEVER", "The right lever from the inside, nose to the left; mirrored it is the left one. From 229,107 to 734,700.", LEVER)
    out += layers("BAR", "The handlebar as the rider sees it, 480 wide and 290 high.", BAR)
    return "\n".join(out[:-1] + ["}", ""])


def main():
    open(KOTLIN, "w").write(kotlin())
    if len(sys.argv) > 1:                          # the handlebar and the levers, by day and by night
        page = "<!doctype html><meta charset=utf-8><title>art</title><body style='margin:0;background:#888'><div style='display:flex;flex-wrap:wrap;gap:6px'>"
        for look in LOOKS.values():
            page += bar_svg(look, 590) + lever_svg(look, 290, True) + lever_svg(look, 290)
        open(os.path.join(sys.argv[1], "index.html"), "w").write(page + "</div>")


if __name__ == "__main__":
    main()
