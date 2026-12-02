"""Generates the launcher icon (Android vector drawables + SVG/PNG preview)."""
import math, os
OUT = "app/src/main/res"
K = 0.5523  # bezier circle constant
INK, TOPC, LEFTC, RIGHTC = "#0F1116", "#D93A48", "#E8333F", "#B01D2A"
STUD_TOP, STUD_SIDE = "#FF7B83", "#E5505B"
BELL, BELL_D = "#FFC928", "#E0A400"

def f(v): return f"{v:.1f}".rstrip("0").rstrip(".")
def P(pts): return " ".join(f"{f(x)},{f(y)}" for x, y in pts)

def poly(pts): return "M" + " L".join(f"{f(x)},{f(y)}" for x, y in pts) + " Z"

def ellipse(cx, cy, rx, ry):
    kx, ky = rx * K, ry * K
    return (f"M{f(cx-rx)},{f(cy)} C{f(cx-rx)},{f(cy-ky)} {f(cx-kx)},{f(cy-ry)} {f(cx)},{f(cy-ry)} "
            f"C{f(cx+kx)},{f(cy-ry)} {f(cx+rx)},{f(cy-ky)} {f(cx+rx)},{f(cy)} "
            f"C{f(cx+rx)},{f(cy+ky)} {f(cx+kx)},{f(cy+ry)} {f(cx)},{f(cy+ry)} "
            f"C{f(cx-kx)},{f(cy+ry)} {f(cx-rx)},{f(cy+ky)} {f(cx-rx)},{f(cy)} Z")

# cube corners
T, L, C, R = (256, 127), (157, 185), (256, 243), (355, 185)
LB, CB, RB = (157, 294), (256, 352), (355, 294)

def left(u, v):  return (157 + 99 * u, 185 + 58 * u + 107 * v)
def right(u, v): return (256 + 99 * u, 243 - 58 * u + 109 * v)

def mapped_path(cmds, face):
    """cmds: list of ('M'|'L'|'C', [(a,b)...]) in local coords; affine-mapped onto a face."""
    out = []
    for c, pts in cmds:
        mp = [face(0.5 + 0.3 * a, 0.5 + 0.28 * b) for a, b in pts]
        out.append(c + " ".join(f"{f(x)},{f(y)}" for x, y in mp))
    return " ".join(out) + " Z"

def mapped_ellipse(face, cu, cv, ru, rv):
    pts = []
    for i in range(4):
        a0, a1 = i * math.pi / 2, (i + 1) * math.pi / 2
        def pt(t): return (cu + ru * math.cos(t), cv + rv * math.sin(t))
        k = 4 / 3 * math.tan((a1 - a0) / 4)
        p0, p3 = pt(a0), pt(a1)
        p1 = (p0[0] - k * ru * math.sin(a0), p0[1] + k * rv * math.cos(a0))
        p2 = (p3[0] + k * ru * math.sin(a1), p3[1] - k * rv * math.cos(a1))
        pts.append((p0, p1, p2, p3))
    s = "M" + P([face(*pts[0][0])])
    for p0, p1, p2, p3 in pts:
        s += " C" + P([face(*p1), face(*p2), face(*p3)])
    return s + " Z"

shapes = []  # (pathData, fill, stroke, strokeWidth)
def add(d, fill, stroke=None, w=0): shapes.append((d, fill, stroke, w))

# faces
add(poly([L, C, CB, LB]), LEFTC, INK, 9)
add(poly([C, R, RB, CB]), RIGHTC, INK, 9)
add(poly([T, R, C, L]), TOPC, INK, 9)
# studs (cylinders)
for cx, cy in [(206.5, 183), (256, 154), (256, 212), (305.5, 183)]:
    add(poly([(cx - 25, cy + 2), (cx - 25, cy + 11), (cx + 25, cy + 11), (cx + 25, cy + 2)]) + " " + ellipse(cx, cy + 11, 25, 14), STUD_SIDE, INK, 5)
    add(ellipse(cx, cy + 1, 25, 14), STUD_TOP, INK, 5)

# bell on left face
bell = [("M", [(-0.78, 0.6)]), ("C", [(-0.78, 0.4), (-0.66, 0.2), (-0.56, -0.1)]),
        ("C", [(-0.42, -0.58), (-0.26, -0.72), (0, -0.72)]), ("C", [(0.26, -0.72), (0.42, -0.58), (0.56, -0.1)]),
        ("C", [(0.66, 0.2), (0.78, 0.4), (0.78, 0.6)])]
add(mapped_path(bell, left), BELL, INK, 6)
add(mapped_ellipse(left, 0.5, 0.5 + 0.28 * 0.88, 0.07, 0.05), BELL, INK, 5)
add(mapped_ellipse(left, 0.5, 0.5 - 0.28 * 0.86, 0.045, 0.04), BELL, INK, 5)

# clock on right face
add(mapped_ellipse(right, 0.5, 0.5, 0.36, 0.34), "#FFFFFF", INK, 7)
hands = [(0.5, 0.5, 0.5, 0.27), (0.5, 0.5, 0.66, 0.56)]
hand_d = ""
for a, b, c, d in hands:
    x1, y1 = right(a, b); x2, y2 = right(c, d)
    hand_d += f"M{f(x1)},{f(y1)} L{f(x2)},{f(y2)} "

def vec_path(d, fill, stroke, w):
    s = f'    <path android:pathData="{d}"\n'
    s += f'        android:fillColor="{fill}"' if fill else ''
    if stroke:
        s += f'\n        android:strokeColor="{stroke}" android:strokeWidth="{w}" android:strokeLineJoin="round" android:strokeLineCap="round"'
    return s + " />\n"

GROUP = '<group android:pivotX="256" android:pivotY="239" android:scaleX="1.35" android:scaleY="1.35" android:translateY="17">\n'
fg = ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="108dp" android:height="108dp"\n'
      '    android:viewportWidth="512" android:viewportHeight="512">\n  ' + GROUP)
for d, fl, st, w in shapes: fg += vec_path(d, fl, st, w)
fg += vec_path(hand_d, None, INK, 8)
fg += "  </group>\n</vector>\n"
open(f"{OUT}/drawable/ic_launcher_foreground.xml", "w").write(fg)

# background: dark navy with a faint grid (echoes the original artwork)
grid = "".join(f"M{x},0 L{x},512 M0,{x} L512,{x} " for x in range(0, 513, 64))
bg = ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="108dp" android:height="108dp"\n'
      '    android:viewportWidth="512" android:viewportHeight="512">\n'
      '    <path android:fillColor="#1A1D25" android:pathData="M0,0H512V512H0Z" />\n'
      f'    <path android:strokeColor="#262B37" android:strokeWidth="3" android:pathData="{grid}" />\n</vector>\n')
open(f"{OUT}/drawable/ic_launcher_background.xml", "w").write(bg)

# monochrome (Android 13 themed icons): cube silhouette + bell/clock cut-outs kept simple
mono = ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="108dp" android:height="108dp"\n'
        '    android:viewportWidth="512" android:viewportHeight="512">\n  ' + GROUP +
        f'    <path android:fillColor="#FF000000" android:pathData="{poly([T, R, RB, CB, LB, L])}" />\n'
        f'    <path android:fillColor="#00000000" android:strokeColor="#FFFFFFFF" android:strokeWidth="10" android:pathData="M{f(L[0])},{f(L[1])} L{f(C[0])},{f(C[1])} L{f(R[0])},{f(R[1])} M{f(C[0])},{f(C[1])} L{f(CB[0])},{f(CB[1])}" />\n'
        "  </group>\n</vector>\n")
open(f"{OUT}/drawable/ic_launcher_monochrome.xml", "w").write(mono)

open(f"{OUT}/mipmap-anydpi-v26/ic_launcher.xml", "w").write(
    '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
    '    <background android:drawable="@drawable/ic_launcher_background" />\n'
    '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
    '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')

# SVG preview (same geometry)
svg = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">',
       '<rect width="512" height="512" fill="#1A1D25"/>',
       f'<path d="{grid}" stroke="#262B37" stroke-width="3" fill="none"/>',
       '<g transform="translate(0,17) translate(256,239) scale(1.35) translate(-256,-239)" stroke-linejoin="round" stroke-linecap="round">']
for d, fl, st, w in shapes:
    svg.append(f'<path d="{d}" fill="{fl}"' + (f' stroke="{st}" stroke-width="{w}"' if st else '') + '/>')
svg.append(f'<path d="{hand_d}" stroke="{INK}" stroke-width="8" fill="none"/></g></svg>')
open("tools/icon_preview.svg", "w").write("\n".join(svg))
