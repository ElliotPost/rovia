#!/usr/bin/env python3
"""Draws the skins worn by computer characters. Needs Pillow."""
import os
import random
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/rovia/textures/entity/skin")

TONES = [(244, 208, 177), (224, 172, 132), (188, 132, 92), (141, 94, 62), (98, 66, 46)]
HAIR = [(30, 24, 22), (82, 52, 32), (150, 92, 44), (222, 184, 108), (170, 60, 40), (190, 190, 196)]
WHITE = (245, 245, 245)
BLACK = (24, 24, 28)


def shade(colour, amount):
    return tuple(max(0, min(255, c + amount)) for c in colour)


class Skin:
    def __init__(self, seed):
        self.img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        self.random = random.Random(seed)

    def rect(self, x, y, w, h, colour, grain=6):
        for i in range(x, x + w):
            for j in range(y, y + h):
                self.img.putpixel((i, j), shade(colour, self.random.randint(-grain, grain)) + (255,))

    def faces(self, u, v, w, h, d):
        return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
                "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h),
                "back": (u + 2 * d + w, v + d, w, h)}

    def part(self, u, v, w, h, d, colour):
        for name, (x, y, fw, fh) in self.faces(u, v, w, h, d).items():
            self.rect(x, y, fw, fh, shade(colour, {"top": 10, "bottom": -18, "front": 0}.get(name, -8)))

    def band(self, u, v, w, h, d, top, rows, colour):
        """A stripe right round a limb or the body."""
        for name, (x, y, fw, fh) in self.faces(u, v, w, h, d).items():
            if name not in ("top", "bottom"):
                self.rect(x, y + top, fw, rows, colour)

    def save(self, name):
        self.img.save(os.path.join(OUT, name + ".png"))


HEAD = (0, 0, 8, 8, 8)
BODY = (16, 16, 8, 12, 4)
ARMS = [(40, 16, 4, 12, 4), (32, 48, 4, 12, 4)]
LEGS = [(0, 16, 4, 12, 4), (16, 48, 4, 12, 4)]


def person(name, tone, hair, shirt, pants, style="short", eyes=(52, 70, 120), shoes=(46, 38, 34), sleeves=12):
    s = Skin(name)
    s.part(*HEAD, tone)
    s.part(*BODY, shirt)
    for arm in ARMS:
        s.part(*arm, tone)
        s.band(*arm, 0, sleeves, shirt)
        s.band(*arm, 10, 2, tone)
    for leg in LEGS:
        s.part(*leg, pants)
        s.band(*leg, 9, 3, shoes)
    # Face: eyes, brows and a mouth on the front of the head, which starts at (8, 8).
    for x in (9, 13):
        s.rect(x, 12, 1, 1, WHITE, 0)
    for x in (10, 14):
        s.rect(x, 12, 1, 1, eyes, 0)
    s.rect(11, 13, 2, 1, shade(tone, -20), 2)
    s.rect(11, 14, 2, 1, shade(tone, -55), 2)
    # Hair.
    if style != "bald":
        s.rect(8, 0, 8, 8, hair)
        depth = {"short": 2, "long": 7, "bob": 5, "mop": 3}[style]
        s.rect(0, 8, 8, depth, shade(hair, -8))
        s.rect(16, 8, 8, depth, shade(hair, -8))
        s.rect(24, 8, 8, max(depth, 4), shade(hair, -14))
        s.rect(8, 8, 8, 2 if style != "mop" else 3, hair)
        s.rect(8, 10, 1, 2 if style in ("long", "bob") else 1, hair)
        s.rect(15, 10, 1, 2 if style in ("long", "bob") else 1, hair)
    return s


def belt(s, colour=BLACK, buckle=(212, 176, 70)):
    s.band(*BODY, 10, 2, colour)
    s.rect(23, 30, 2, 2, buckle, 2)


def hood(s, colour):
    for name, (x, y, w, h) in s.faces(*HEAD).items():
        if name == "front":
            s.rect(x, y, w, 2, colour)
            s.rect(x, y, 1, h, colour)
            s.rect(x + w - 1, y, 1, h, colour)
        else:
            s.rect(x, y, w, h, shade(colour, -6))


def main():
    os.makedirs(OUT, exist_ok=True)
    r = random.Random(7)

    # Ricochet: bright sports kit with a contrasting stripe.
    kits = {"volt": ((250, 214, 48), BLACK), "nim": ((48, 196, 220), WHITE), "sable": ((46, 40, 66), (214, 92, 240)),
            "juno": ((236, 88, 150), WHITE), "rook": ((200, 60, 52), BLACK), "pix": ((96, 210, 110), (30, 60, 40)),
            "ash": ((120, 126, 140), (240, 140, 40))}
    styles = ["short", "bob", "long", "mop"]
    for i, (name, (main_colour, stripe)) in enumerate(kits.items()):
        s = person(name, TONES[i % 5], HAIR[(i + 1) % 6], main_colour, shade(main_colour, -70), styles[i % 4],
                   shoes=WHITE, sleeves=4)
        s.band(*BODY, 3, 2, stripe)
        for leg in LEGS:
            s.rect(leg[0], leg[1] + 4, 4, 9, stripe)
        s.save(name)

    # Midnight Manor guests: evening wear, each their own colour.
    guests = {"briar": (120, 40, 60), "coral": (220, 100, 90), "dune": (170, 140, 90), "ember": (190, 80, 30),
              "fern": (60, 110, 70), "glen": (50, 70, 110), "hazel": (120, 90, 60)}
    for i, (name, coat) in enumerate(guests.items()):
        s = person(name, TONES[(i * 2) % 5], HAIR[i % 6], coat, shade(coat, -50), styles[(i + 2) % 4])
        s.rect(22, 20, 4, 5, WHITE)
        s.rect(23, 20, 2, 7, shade(coat, 60))
        s.save(name)

    # Blackout Lab: staff in coats over their own clothes, and the Warden.
    for i, (name, under) in enumerate({"mika": (52, 150, 170), "tobin": (180, 120, 50), "wren": (140, 80, 170),
                                       "cass": (180, 60, 70), "olu": (70, 140, 80)}.items()):
        s = person(name, TONES[(i + 1) % 5], HAIR[(i * 5) % 6], (232, 236, 240), (60, 66, 82), styles[i % 4])
        s.rect(22, 20, 4, 12, under)
        s.rect(21, 23, 1, 3, (200, 204, 212))
        s.save(name)
    s = person("the_warden", (150, 158, 170), BLACK, (34, 36, 46), (24, 26, 34), "bald", eyes=(255, 50, 40))
    hood(s, (20, 20, 28))
    for x in (9, 10, 13, 14):
        s.rect(x, 12, 1, 1, (255, 50, 40), 0)
    s.rect(8, 14, 8, 2, (70, 74, 84))
    s.band(*BODY, 4, 1, (180, 40, 40))
    for arm in ARMS:
        s.band(*arm, 8, 4, (120, 126, 140))
    s.save("the_warden")

    # Ironbar Yard.
    for i, name in enumerate(["dutch", "marlow", "pim", "ruiz", "gage", "hollis"]):
        s = person(name, TONES[i % 5], HAIR[(i * 3) % 6], (236, 124, 34), (222, 110, 28),
                   "bald" if i % 3 == 0 else styles[i % 4], sleeves=5)
        s.rect(21, 22, 3, 2, WHITE)
        s.rect(21, 23, 3, 1, BLACK)
        s.rect(23, 20, 2, 10, shade((236, 124, 34), -35))
        s.save(name)
    for i, name in enumerate(["officer_bram", "officer_lise", "officer_kato"]):
        s = person(name, TONES[(i * 2 + 1) % 5], HAIR[(i * 2) % 6], (44, 74, 140), (28, 34, 54),
                   ["short", "bob", "short"][i], shoes=BLACK, sleeves=6)
        belt(s)
        s.rect(21, 22, 2, 2, (235, 200, 80), 2)
        s.rect(23, 20, 2, 6, BLACK)
        # A peaked cap.
        s.rect(8, 0, 8, 8, (28, 40, 86))
        for x in (0, 8, 16, 24):
            s.rect(x, 8, 8, 2, (28, 40, 86))
        s.rect(8, 10, 8, 1, BLACK)
        s.rect(11, 8, 2, 1, (235, 200, 80), 2)
        s.save(name)

    # Emberwood: the lost children, the raiders and the Hollow.
    for i, (name, top) in enumerate({"poppy": (214, 60, 60), "arlo": (64, 130, 200), "june": (240, 190, 60),
                                     "felix": (80, 160, 90)}.items()):
        s = person(name, TONES[(i * 3) % 5], HAIR[(i + 2) % 6], top, (74, 90, 140),
                   ["long", "mop", "bob", "short"][i], eyes=(40, 40, 46))
        s.band(*BODY, 5, 2, WHITE)
        s.rect(9, 13, 1, 1, shade(TONES[(i * 3) % 5], 20), 0)
        s.rect(14, 13, 1, 1, shade(TONES[(i * 3) % 5], 20), 0)
        s.save(name)
    s = person("cultist", (196, 170, 150), BLACK, (92, 38, 110), (58, 24, 72), "bald", eyes=(250, 220, 80))
    hood(s, (80, 30, 98))
    s.rect(9, 13, 6, 3, (50, 18, 60))
    belt(s, (200, 170, 90), (120, 30, 30))
    s.save("cultist")
    s = Skin("the_hollow")
    for part in [HEAD, BODY] + ARMS + LEGS:
        s.part(*part, (18, 16, 22))
    for x, y in [(9, 11), (10, 11), (9, 12), (10, 12), (13, 11), (14, 11), (13, 12), (14, 12)]:
        s.rect(x, y, 1, 1, (245, 250, 255), 0)
    for x in range(9, 15):
        s.rect(x, 14 + x % 2, 1, 1, (210, 205, 195), 0)
    for i in range(4):
        s.rect(21, 22 + i * 2, 6, 1, (120, 112, 104))
    s.rect(23, 20, 2, 11, (130, 122, 112))
    for arm in ARMS:
        s.band(*arm, 10, 2, (150, 30, 30))
    s.save("the_hollow")

    # Last Line: husks, sun dried in what is left of their clothes.
    for i, shirt in enumerate([(120, 96, 66), (110, 52, 44), (66, 82, 96)]):
        skin = (150, 138, 92)
        s = person("husk%d" % i, skin, (60, 48, 34), shirt, (78, 62, 46), "bald", eyes=(20, 10, 6))
        for x in (9, 10, 13, 14):
            s.rect(x, 12, 1, 1, (26, 16, 8), 0)
        s.rect(10, 14, 4, 2, (62, 44, 30))
        s.rect(11, 14, 1, 1, (220, 210, 180), 0)
        for _ in range(26):
            s.rect(r.randint(16, 38), r.randint(22, 31), r.randint(1, 2), 1, shade(skin, -20))
        for arm in ARMS:
            s.band(*arm, r.randint(4, 6), 12 - 6, skin)
        s.save("husk%d" % i)


if __name__ == "__main__":
    main()
