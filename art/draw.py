#!/usr/bin/env python3
"""The add-on's line drawings, from points to paths.

    python3 art/draw.py [folder]     writes Shapes.kt for the app, and a page to look at them into the folder

Our own drawing of the inner side of a right-hand Ergopower lever, its outline drawn after a photo,
of the handlebar as the rider sees it, and of the derailleurs of the Super Record 13 and the rear one
of the Super Record X from the drive side, their outlines drawn after the photos on campagnolo.com. The left lever is the right one
mirrored. Units: the lever and the derailleurs about as in their photos, the lever's nose to the
left; the handlebar in pixels of a Karoo screen, 480 wide.

A drawing is a list of layers, painted in this order: which part it is, a plain shape or a tube or
its tape, the names of the line's and the fill's colour (Tone in Look.kt), the line's width, the path.
"""
import math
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


# ------------------------------------------------------------- the rear derailleur, drive side, front of the bike to the right
def jockey(x, y, tip, root, z, turn, first, last):
    """A jockey wheel with its long, narrow teeth; only those from the angle [first] to [last] can be seen."""
    out = []
    step = 2 * math.pi / z
    for i in range(z):
        deg = (turn + i * 360 / z + 180) % 360 - 180

        def at(r, q):
            a = math.radians(deg) + q
            return "%s,%s" % (num(x + r * math.cos(a)), num(y + r * math.sin(a)))
        tooth = "L%sL%s" % (at(tip, -.05), at(tip, .05)) if first <= deg <= last else ""
        out.append("%s%s%sL%sQ%s %s" % ("L" if out else "M", at(root + 4, -.135), tooth, at(root + 4, .135), at(root - 13, step / 2), at(root + 4, step - .135)))
    return "".join(out) + "Z"


RD_INNER = [(610, 585), (560, 622), (500, 662), (478, 690), (486, 722), (520, 742), (600, 690), (640, 650), (640, 600)]
RD_CAGE = [(690, 418), (740, 425), (768, 428), (792, 439), (812, 456), (830, 484), (841, 520), (843, 562), (834, 603), (815, 650), (796, 688), (784, 700),
           (766, 703), (735, 692), (700, 698), (655, 714), (600, 735), (540, 757), (505, 770), (505, 796, C), (470, 808), (446, 815), (430, 826), (418, 846),
           (405, 876), (393, 900), (384, 910, C), (332, 911, C), (300, 883), (270, 850), (240, 815), (224, 789), (198, 748, C), (224, 690, C), (270, 694),
           (330, 703), (385, 715), (437, 730), (456, 732), (477, 740), (497, 744), (520, 740), (560, 723), (600, 707), (640, 696), (660, 684), (671, 664),
           (668, 640), (655, 605)]
RD_HOLES = [[(742, 477), (760, 481), (778, 492), (793, 508), (806, 528), (812, 550), (806, 574), (792, 580), (766, 560), (752, 520)],
            [(730, 643, C), (772, 643, C), (762, 686), (745, 697), (735, 686)],
            [(250, 716, C), (292, 722), (340, 732), (378, 741, C), (330, 757), (262, 776, C), (233, 742, C)],
            [(303, 791, C), (345, 779, C), (367, 806, C), (340, 804)], [(419, 761, C), (446, 753), (480, 760), (504, 773, C), (448, 792, C)]]
RD_TAIL = [(279, 814, C), (330, 825), (393, 837, C), (367, 885, C), (341, 884, C), (305, 846)]
RD_STRUT = [(228, 788), (290, 771), (360, 753), (437, 731)]
RD_BATTERY = [(380, 460), (398, 454), (428, 466), (470, 487), (520, 506), (575, 522), (610, 535), (618, 546), (606, 570), (594, 591), (582, 595), (540, 581),
              (490, 560), (440, 536), (400, 516), (378, 500, C)]
RD_BLOCK = [(289, 350), (306, 343, C), (330, 378), (390, 392), (506, 394, C), (505, 440), (480, 462), (457, 480), (436, 474), (412, 460), (394, 456), (380, 468),
            (378, 500), (362, 498), (347, 488), (341, 474), (326, 461), (308, 459), (294, 446), (287, 424), (291, 408), (281, 394), (274, 374), (279, 358)]
RD_HOLLOW = [(394, 350, C), (404, 328), (424, 309), (500, 291), (545, 286), (575, 298), (626, 312), (660, 330, C), (600, 352, C)]
RD_KNOB = [(394, 134, C), (402, 117), (420, 108), (438, 102), (450, 109), (454, 122), (452, 134, C)]
RD_HOUSING = [(425, 127), (455, 133), (500, 146), (555, 163), (608, 179), (634, 193), (650, 214), (654, 234), (646, 254), (630, 269), (606, 278), (560, 283),
              (500, 291), (450, 302), (420, 311), (405, 327), (396, 348, C), (374, 350), (345, 334), (318, 318), (280, 311), (263, 284), (256, 252),
              (285, 198, C), (310, 187), (345, 160), (374, 142), (397, 132)]
RD_WINDOW = [(432, 176), (434, 163), (446, 155), (463, 156), (500, 167), (538, 178), (549, 187), (548, 210), (541, 247), (531, 255), (485, 258), (468, 256),
             (458, 242), (446, 210)]
RD_EDGES = [[(310, 188), (309, 204), (318, 238), (334, 264), (352, 277), (356, 300), (360, 334)], [(352, 277), (420, 273), (500, 271), (560, 267)]]
RD_KNUCKLE = [(603, 372, C), (640, 353), (667, 338, C), (684, 350), (695, 370), (706, 420), (722, 474), (740, 526), (755, 578), (755, 594), (738, 606), (690, 617),
              (666, 613), (648, 600), (637, 580), (628, 552), (614, 533), (592, 521), (562, 512), (543, 498), (516, 471), (508, 455), (511, 441), (524, 432),
              (575, 408, C)]
RD_FACETS = [[(640, 396), (646, 438), (640, 451), (606, 456), (568, 460)], [(690, 414), (702, 480), (726, 574), (716, 587), (684, 592)]]
RD_ARM = [(304, 350), (306, 336), (314, 325), (327, 318), (340, 320), (352, 332), (366, 348), (390, 355), (440, 354), (500, 352), (550, 350), (584, 342), (614, 329),
          (640, 322), (670, 326), (694, 340), (709, 358), (710, 374), (701, 386, C), (693, 364), (680, 348), (666, 338), (640, 350), (603, 372, C), (620, 386),
          (629, 404), (624, 422), (610, 434), (594, 431), (582, 418), (572, 404), (552, 396), (500, 393), (430, 394), (380, 393), (350, 391), (330, 381), (312, 368)]
REAR = [
    ("INNER", "SHAPE", "INK", "SHADE", 8, smooth(RD_INNER, True)),
    ("WHEELS", "SHAPE", "INK", "PART", 8, jockey(721.7, 529, 146, 112, 14, -74.8, -90, 60) + jockey(396, 785, 141, 107, 14, -106.5, -140, 85)),
    ("RIM", "SHAPE", "FINE", "SHADE", 5.6, circle(396, 785, 88)),
    ("HUB", "SHAPE", "INK", "PART", 6.4, circle(396, 785, 40)),
    ("CAGE", "SHAPE", "INK", "BODY", 8.8, smooth(RD_CAGE, True) + "".join(smooth(h, True) for h in RD_HOLES)),
    ("TAIL", "SHAPE", "INK", "SHADE", 8.8, smooth(RD_TAIL, True)),
    ("STRUT", "SHAPE", "INK", None, 5.6, smooth(RD_STRUT)),
    ("BOLT", "SHAPE", "INK", "PART", 6.4, circle(396, 786, 19)),
    ("BATTERY", "SHAPE", "INK", "PART", 8.8, smooth(RD_BATTERY, True)),
    ("BLOCK", "SHAPE", "INK", "BODY", 8, smooth(RD_BLOCK, True)),
    ("EYES", "SHAPE", "INK", "SHADE", 5.6, circle(290, 377, 10) + circle(303, 436, 10) + circle(440, 454, 13)),
    ("HOLLOW", "SHAPE", "INK", "SHADE", 7.2, smooth(RD_HOLLOW, True)),
    ("KNOB", "SHAPE", "INK", "PART", 7.2, smooth(RD_KNOB, True)),
    ("HOUSING", "SHAPE", "INK", "BODY", 9.6, smooth(RD_HOUSING, True) + smooth(RD_WINDOW, True)),
    ("WEB", "SHAPE", "INK", None, 4.8, "M541,213L503,253"),
    ("EDGES", "SHAPE", "FINE", None, 5.2, "".join(smooth(e) for e in RD_EDGES) + "M324,192L360,266M340,178L377,264M357,166L394,263M374,154L411,262"),
    ("RING", "SHAPE", "INK", "PART", 7.2, circle(592, 229, 36)),
    ("HEX", "SHAPE", "INK", "SHADE", 5.6, circle(592, 229, 15)),
    ("KNUCKLE", "SHAPE", "INK", "BODY", 9.6, smooth(RD_KNUCKLE, True)),
    ("FACETS", "SHAPE", "FINE", None, 5.2, "".join(smooth(f) for f in RD_FACETS) + "M556,421Q568,429 572,445M571,413Q583,421 587,437"),
    ("PIN", "SHAPE", "INK", "PART", 5.6, circle(524, 455, 11)),
    ("ARM", "SHAPE", "INK", "PART", 8.8, smooth(RD_ARM, True)),
    ("PIVOTS", "SHAPE", "INK", "SHADE", 5.6, circle(321, 349, 11) + circle(599, 410, 12)),
]

# ------------------------------------------------------------- the rear derailleur of the Super Record X, for gravel, from the same side
X_CAGE = [(712, 458), (728, 432), (739, 412), (744, 393), (754, 379), (769, 370), (786, 367), (806, 372), (827, 386), (844, 410), (855, 445), (861, 480), (866, 530),
          (869, 580), (864, 622), (854, 646), (835, 660), (790, 681), (740, 702), (690, 722), (640, 742), (590, 763), (540, 785), (505, 800), (480, 810), (440, 830),
          (415, 844), (398, 860), (380, 881), (360, 909), (341, 929, C), (297, 923, C), (280, 903), (240, 855), (210, 818), (181, 767, C), (203, 697, C), (240, 696),
          (300, 701), (370, 712), (425, 721), (470, 728), (500, 736), (525, 735), (547, 727), (617, 695), (670, 672), (712, 655), (735, 638), (730, 560)]
X_HOLES = [[(757, 413), (765, 402), (775, 395), (787, 398), (801, 409), (816, 427), (826, 451), (831, 474), (828, 487), (815, 486), (799, 480), (787, 473), (777, 455), (765, 435)],
           [(228, 728, C), (300, 734), (364, 742, C), (338, 757), (290, 778), (238, 799, C), (214, 762, C)],
           [(302, 805, C), (330, 793), (356, 782, C), (372, 798), (397, 822, C), (350, 817), (302, 811, C)],
           [(420, 757, C), (438, 750), (470, 755), (506, 763), (513, 771), (507, 779), (485, 787), (460, 795, C)]]
X_TAIL = [(265, 836, C), (310, 839), (364, 849, C), (350, 872), (327, 896, C), (310, 894, C), (290, 868)]
X_INSIDE = [(470, 478), (560, 488), (614, 497), (622, 530), (655, 536), (655, 556), (640, 582), (600, 592), (575, 580), (500, 525), (462, 500)]
X_STRUTS = [[(207, 813), (240, 800), (282, 782), (332, 761), (380, 738), (425, 721)], [(215, 830), (262, 836), (310, 840), (360, 848), (398, 850), (415, 844)]]
X_BATTERY = [(496, 624, C), (512, 620), (530, 632), (552, 636), (578, 626), (600, 618), (631, 618, C), (623, 655), (617, 686, C), (584, 704), (548, 703), (530, 692),
             (513, 674), (499, 650)]
X_BATTERY_EDGE = [(504, 634), (544, 658), (615, 685)]
X_BLOCK = [(401, 490), (405, 474), (415, 462), (432, 457), (450, 462), (462, 482), (464, 504), (500, 519), (530, 534), (560, 547), (572, 572), (591, 590), (587, 604),
           (579, 621), (560, 632), (541, 635), (526, 626), (512, 618), (494, 622), (440, 622), (427, 613), (419, 594), (410, 572), (398, 552), (394, 534), (398, 520),
           (406, 512), (402, 502)]
X_BLOCK_EDGES = [[(464, 506), (478, 540), (491, 570), (505, 595), (514, 613)], [(430, 590), (455, 598), (480, 596), (497, 589)]]
X_HOLLOW = [(500, 447), (540, 436), (560, 405), (562, 375), (590, 355), (640, 385), (672, 416), (678, 432), (664, 462), (640, 476), (600, 478), (540, 470), (505, 460)]
X_KNOB = [(396, 200, C), (401, 189), (412, 184), (424, 188), (430, 198, C)]
X_HOUSING = [(426, 198, C), (470, 186), (520, 171), (576, 154), (594, 143), (614, 140), (634, 146), (649, 162), (656, 186), (652, 212), (640, 229), (615, 250), (588, 271),
             (560, 297), (530, 325), (511, 343), (503, 360), (504, 384, C), (538, 367), (553, 361), (560, 385), (558, 410), (546, 432), (522, 447), (500, 447), (470, 440),
             (430, 436), (404, 446), (390, 453), (374, 449), (352, 437), (335, 420), (328, 400), (326, 350), (329, 332), (345, 306), (362, 274), (378, 240), (384, 216),
             (396, 200)]
X_WINDOW = [(437, 232), (440, 220), (450, 212), (465, 207), (500, 199), (535, 187), (544, 187), (550, 196), (560, 222), (569, 245), (566, 254), (545, 268), (530, 280),
            (516, 286), (503, 286), (490, 279), (465, 262), (443, 248)]
X_BEVEL = [(349, 302), (351, 320), (364, 336), (390, 350), (415, 357), (440, 354), (470, 341), (500, 322), (530, 303), (560, 280), (600, 248), (616, 232)]
X_STUD = [(543, 352), (556, 332), (572, 318), (584, 314), (596, 321), (599, 335), (594, 346), (583, 360), (573, 371), (561, 372), (549, 364)]
X_KNUCKLE = [(684, 446, C), (702, 452), (725, 468), (760, 498), (795, 528), (822, 549), (840, 573), (855, 602), (850, 626), (838, 649), (815, 655), (782, 652), (757, 647),
             (740, 636), (728, 619), (712, 611), (680, 614), (640, 620), (608, 613), (592, 602), (602, 588), (640, 578), (655, 556), (657, 528), (655, 500), (664, 476)]
X_KNUCKLE_EDGE = [(662, 487), (700, 498), (745, 522), (780, 546)]
X_ARM = [(423, 437), (425, 418), (434, 405), (450, 399), (467, 401), (480, 412), (484, 432), (482, 446), (505, 458), (545, 469), (590, 476), (625, 475), (648, 467),
         (662, 448), (671, 425), (664, 402), (640, 383), (612, 364), (590, 352, C), (601, 346), (630, 362), (660, 384), (684, 410), (699, 446, C), (684, 446), (670, 462),
         (659, 480), (654, 500), (657, 520), (648, 534), (632, 536), (618, 526), (613, 508), (617, 496), (590, 492), (550, 489), (515, 482), (480, 472), (455, 467), (434, 457)]
REAR_X = [
    ("WHEELS", "SHAPE", "INK", "PART", 8, jockey(740, 470, 127, 98, 12, -96, -140, 5) + jockey(406, 787, 160, 130, 16, -96, -150, 112)),
    ("RIMS", "SHAPE", "FINE", "SHADE", 5.6, circle(740, 470, 78) + circle(406, 787, 104)),
    ("HUB", "SHAPE", "INK", "PART", 6.4, circle(406, 787, 44)),
    ("CAGE", "SHAPE", "INK", "BODY", 8.8, smooth(X_CAGE, True) + "".join(smooth(h, True) for h in X_HOLES)),
    ("TAIL", "SHAPE", "INK", "SHADE", 8.8, smooth(X_TAIL, True)),
    ("STRUTS", "SHAPE", "INK", None, 5.6, "".join(smooth(t) for t in X_STRUTS)),
    ("BOLTS", "SHAPE", "INK", "PART", 6.4, circle(406, 787, 18) + circle(740, 470, 15)),
    ("BATTERY", "SHAPE", "INK", "PART", 8.8, smooth(X_BATTERY, True)),
    ("BATTERY_EDGE", "SHAPE", "FINE", None, 5.2, smooth(X_BATTERY_EDGE)),
    ("INSIDE", "SHAPE", "FINE", "SHADE", 5.2, smooth(X_INSIDE, True)),
    ("BLOCK", "SHAPE", "INK", "BODY", 8, smooth(X_BLOCK, True)),
    ("BLOCK_EDGES", "SHAPE", "FINE", None, 5.2, "".join(smooth(e) for e in X_BLOCK_EDGES)),
    ("EYES", "SHAPE", "INK", "SHADE", 5.6, circle(430, 493, 13) + circle(418, 538, 12)),
    ("HOLLOW", "SHAPE", "INK", "SHADE", 7.2, smooth(X_HOLLOW, True)),
    ("KNUCKLE", "SHAPE", "INK", "BODY", 9.6, smooth(X_KNUCKLE, True)),
    ("KNUCKLE_EDGE", "SHAPE", "FINE", None, 5.2, smooth(X_KNUCKLE_EDGE)),
    ("CLUTCH", "SHAPE", "INK", "PART", 7.2, circle(778, 597, 41)),
    ("CLUTCH_PIN", "SHAPE", "FINE", "SHADE", 5.6, circle(778, 597, 9)),
    ("KNOB", "SHAPE", "INK", "PART", 7.2, smooth(X_KNOB, True)),
    ("HOUSING", "SHAPE", "INK", "BODY", 9.6, smooth(X_HOUSING, True) + smooth(X_WINDOW, True)),
    ("BEHIND", "SHAPE", "INK", "SHADE", 4.8, "M478,204L544,188L549,210L541,256L478,214Z"),
    ("EDGES", "SHAPE", "FINE", None, 5.2, smooth(X_BEVEL) + "M405,252L500,308M372,255L472,314M363,275L444,323M354,294L412,328"),
    ("RING", "SHAPE", "INK", "PART", 7.2, circle(609, 187, 36)),
    ("RING_HOLE", "SHAPE", "INK", "SHADE", 5.6, circle(609, 187, 19)),
    ("STUD", "SHAPE", "INK", "PART", 6.4, smooth(X_STUD, True)),
    ("ARM", "SHAPE", "INK", "PART", 8.8, smooth(X_ARM, True)),
    ("PIVOTS", "SHAPE", "INK", "SHADE", 5.6, circle(441, 438, 11) + circle(633, 518, 11)),
]

# ------------------------------------------------------------- the front derailleur, from the same side
FD_BRACKET = [(463, 581, C), (500, 578), (506, 552), (522, 531), (548, 530, C), (580, 560, C), (572, 604), (520, 632), (463, 650, C)]
FD_STEEL = [(292, 800, C), (360, 772), (430, 744), (500, 720), (580, 704), (650, 693), (690, 664), (712, 638), (722, 610, C), (748, 634), (778, 655), (803, 671, C),
            (799, 692), (784, 717), (758, 739), (720, 752), (650, 757), (580, 770), (500, 801), (420, 838), (372, 859), (340, 863), (290, 856, C)]
FD_SLOTS = [[(497, 726), (516, 716), (588, 715), (594, 727), (574, 744), (532, 762), (517, 757)], [(393, 793), (468, 761), (481, 768), (474, 782), (412, 808), (395, 805)]]
FD_PLATE = [(147, 818, C), (180, 787), (240, 750), (330, 706), (420, 668), (500, 636), (552, 612), (576, 588), (580, 536, C), (700, 540), (725, 556, C), (724, 602),
            (712, 638), (690, 664), (650, 690), (580, 702), (500, 714), (430, 733), (360, 762), (306, 794), (292, 812), (292, 838), (280, 862), (255, 873),
            (232, 864), (198, 850, C)]
FD_POCKET = [[(606, 606), (618, 590), (640, 588), (718, 612)], [(606, 612), (640, 632), (704, 650)]]
FD_LINK = [(604, 372, C), (672, 372, C), (674, 440), (684, 486), (684, 536, C), (552, 536, C), (552, 498), (606, 452), (610, 420)]
FD_MOTOR = [(533, 177, C), (500, 178), (470, 186), (450, 201), (440, 224), (436, 280), (433, 390), (438, 427), (451, 449), (472, 463), (499, 468, C), (512, 330)]
FD_BATTERY = [(718, 184, C), (880, 190, C), (888, 240), (892, 300), (885, 390), (882, 500), (868, 516), (770, 518, C), (748, 440), (768, 262, C)]
FD_BATTERY_EDGE = [(772, 264), (840, 278), (860, 292), (848, 340), (830, 438), (800, 474), (780, 504)]
FD_MOUNT = [(533, 177, C), (718, 180, C), (722, 214), (734, 242), (768, 262, C), (766, 310), (752, 410), (748, 448), (760, 490), (778, 524), (774, 546), (750, 548),
            (732, 538), (712, 500), (692, 448), (688, 410), (698, 340), (702, 296), (688, 283), (606, 284), (590, 300), (586, 350), (590, 400), (582, 438),
            (556, 467, C), (500, 468, C), (512, 330)]
FD_LATCH = [(640, 157, C), (770, 155), (882, 175, C), (879, 191, C), (770, 184), (640, 173, C)]
FRONT = [
    ("BRACKET", "SHAPE", "INK", "PART", 10.4, smooth(FD_BRACKET, True)),
    ("STEEL", "SHAPE", "INK", "PART", 11.4, smooth(FD_STEEL, True) + "".join(smooth(h, True) for h in FD_SLOTS)),
    ("PLATE", "SHAPE", "INK", "BODY", 12.4, smooth(FD_PLATE, True)),
    ("SCREW", "SHAPE", "INK", "SHADE", 8.6, circle(258, 838, 19)),
    ("POCKET", "SHAPE", "FINE", None, 8.6, "".join(smooth(p) for p in FD_POCKET)),
    ("LINK", "SHAPE", "INK", "PART", 10.4, smooth(FD_LINK, True)),
    ("MOTOR", "SHAPE", "INK", "SHADE", 11.4, smooth(FD_MOTOR, True)),
    ("BATTERY", "SHAPE", "INK", "PART", 11.4, smooth(FD_BATTERY, True)),
    ("BATTERY_EDGE", "SHAPE", "FINE", None, 7.6, smooth(FD_BATTERY_EDGE)),
    ("MOUNT", "SHAPE", "INK", "BODY", 12.4, smooth(FD_MOUNT, True)),
    ("STRIPES", "SHAPE", "FINE", None, 6.6, "M532,246H700M528,274H588M524,302H580M519,330H578M515,358H578M510,386H580M712,274H760M712,302H758M710,330H754M706,358H750M704,386H746"),
    ("LATCH", "SHAPE", "INK", "PART", 10.4, smooth(FD_LATCH, True)),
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


def part_svg(look, layers, view, w):
    return "<svg xmlns='http://www.w3.org/2000/svg' width='%d' height='%d' viewBox='%d %d %d %d' style='background:%s'>%s</svg>" % (w, w * view[3] / view[2], *view, look["PAGE"], svg_layers(layers, look))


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
    out += layers("REAR", "The rear derailleur from the drive side. From 198,102 to 870,932.", REAR)
    out += layers("REAR_X", "The rear derailleur of the Super Record X, for gravel. From 181,140 to 870,947.", REAR_X)
    out += layers("FRONT", "The front derailleur from the drive side. From 147,155 to 892,875.", FRONT)
    return "\n".join(out[:-1] + ["}", ""])


def main():
    open(KOTLIN, "w").write(kotlin())
    if len(sys.argv) > 1:                          # the handlebar and the levers, by day and by night
        page = "<!doctype html><meta charset=utf-8><title>art</title><body style='margin:0;background:#888'><div style='display:flex;flex-wrap:wrap;gap:6px'>"
        for look in LOOKS.values():
            page += bar_svg(look, 590) + lever_svg(look, 290, True) + lever_svg(look, 290)
            page += part_svg(look, REAR, (180, 85, 710, 860), 290) + part_svg(look, REAR_X, (165, 115, 720, 850), 290) + part_svg(look, FRONT, (130, 140, 780, 750), 290)
        open(os.path.join(sys.argv[1], "index.html"), "w").write(page + "</div>")


if __name__ == "__main__":
    main()
