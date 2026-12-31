"""Draws the Rovia menu theme: every texture here is generated from scratch."""
import json
import os
from PIL import Image, ImageDraw

ROOT = "src/main/resources/assets/minecraft/textures/gui"
BG, PANEL, RAISED, LINE = (18, 19, 26, 255), (27, 29, 39, 255), (42, 45, 60, 255), (62, 66, 87, 255)
ACCENT, ACCENT_SOFT, TEXT, MUTED = (124, 92, 255, 255), (158, 133, 255, 255), (236, 237, 245, 255), (98, 102, 122, 255)
CLEAR = (0, 0, 0, 0)


def rounded(w, h, fill, edge=None, radius=3, bar=None):
    """A flat rounded box with an optional one pixel edge and bottom accent bar."""
    image = Image.new("RGBA", (w, h), CLEAR)
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((0, 0, w - 1, h - 1), radius, fill=fill, outline=edge)
    if bar:
        draw.line((radius, h - 2, w - 1 - radius, h - 2), fill=bar)
    return image


def save(name, image, border=None):
    path = os.path.join(ROOT, name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path)
    if border is not None:
        meta = {"gui": {"scaling": {"type": "nine_slice", "width": image.width, "height": image.height, "border": border}}}
        with open(path + ".mcmeta", "w") as f:
            json.dump(meta, f)


def widget(name, image, border=4):
    save("sprites/widget/" + name, image, border)


widget("button", rounded(200, 20, RAISED, LINE))
widget("button_highlighted", rounded(200, 20, (58, 52, 104, 255), ACCENT_SOFT, bar=ACCENT))
widget("button_disabled", rounded(200, 20, PANEL, RAISED))
widget("slider", rounded(200, 20, PANEL, LINE))
widget("slider_highlighted", rounded(200, 20, PANEL, ACCENT))
widget("slider_handle", rounded(8, 20, ACCENT, None, 2), 3)
widget("slider_handle_highlighted", rounded(8, 20, ACCENT_SOFT, TEXT, 2), 3)
widget("text_field", rounded(200, 20, BG, LINE), 3)
widget("text_field_highlighted", rounded(200, 20, BG, ACCENT), 3)
widget("scroller", rounded(6, 32, ACCENT, None, 2), 2)
widget("scroller_background", rounded(6, 32, PANEL, None, 2), 2)
for name, fill, bar in [("tab", PANEL, None), ("tab_highlighted", RAISED, None),
                        ("tab_selected", RAISED, ACCENT), ("tab_selected_highlighted", (58, 52, 104, 255), ACCENT_SOFT)]:
    widget(name, rounded(130, 24, fill, LINE, 3, bar), 4)
for selected in (False, True):
    for hot in (False, True):
        box = rounded(17, 17, ACCENT if selected else BG, ACCENT_SOFT if hot else LINE)
        if selected:
            ImageDraw.Draw(box).line([(4, 8), (7, 11), (12, 5)], fill=TEXT, width=2)
        name = "checkbox" + ("_selected" if selected else "") + ("_highlighted" if hot else "")
        save("sprites/widget/" + name, box)

save("sprites/tooltip/background", rounded(32, 32, (18, 19, 26, 242), None, 4), 10)
save("sprites/tooltip/frame", rounded(32, 32, CLEAR, ACCENT, 4), 10)
save("sprites/popup/background", rounded(236, 34, PANEL, LINE, 6), 8)
for name in ("advancement", "system", "recipe", "tutorial", "now_playing"):
    save("sprites/toast/" + name, rounded(160, 32 if name != "system" else 64, PANEL, ACCENT, 4), 6)

# Screen backgrounds. Outside a world they are solid, which also hides the panorama.
for name, colour in [("menu_background", BG), ("menu_list_background", (13, 14, 19, 255)),
                     ("tab_header_background", PANEL), ("inworld_menu_background", (10, 11, 16, 170)),
                     ("inworld_menu_list_background", (0, 0, 0, 110))]:
    save(name, Image.new("RGBA", (16, 16), colour))
for name in ("header_separator", "footer_separator", "inworld_header_separator", "inworld_footer_separator"):
    line = Image.new("RGBA", (32, 2), CLEAR)
    ImageDraw.Draw(line).line((0, 0, 31, 0), fill=LINE)
    save(name, line)

# Slot highlight inside container screens.
save("sprites/container/slot_highlight_back", rounded(24, 24, CLEAR))
highlight = Image.new("RGBA", (24, 24), CLEAR)
ImageDraw.Draw(highlight).rectangle((4, 4, 19, 19), fill=(124, 92, 255, 70), outline=ACCENT)
save("sprites/container/slot_highlight_front", highlight)
