"""Делает ресурспак, где текстуры Minecraft заменены флагом Казахстана.
Запуск: python make_pack.py            (сам скачает клиент 26.3)
        python make_pack.py путь.jar   (возьмёт твой jar)
"""
import io, json, math, sys, urllib.request, zipfile
from PIL import Image, ImageDraw

VERSION = "26.3"
# меню, буквы и интерфейс не трогаем, иначе играть будет невозможно
FOLDERS = ("block/", "item/", "entity/", "painting/", "particle/", "mob_effect/", "environment/celestial/")


def get_jar():
    if len(sys.argv) > 1:
        return sys.argv[1]
    load = lambda u: json.load(urllib.request.urlopen(u))
    manifest = load("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
    url = next(v["url"] for v in manifest["versions"] if v["id"] == VERSION)
    urllib.request.urlretrieve(load(url)["downloads"]["client"]["url"], "client.jar")
    return "client.jar"


def draw_flag():
    s = 512
    im = Image.new("RGBA", (s, s), (0, 175, 202, 255))
    d = ImageDraw.Draw(im)
    gold = (254, 197, 12, 255)
    cx, cy = 270, 210
    for i in range(32):
        a = i * math.tau / 32
        p = lambda r, o: (cx + r * math.cos(a + o), cy + r * math.sin(a + o))
        d.polygon([p(92, -.05), p(138, 0), p(92, .05)], fill=gold)
    d.ellipse([cx - 80, cy - 80, cx + 80, cy + 80], fill=gold)
    for k in (-1, 1):
        d.polygon([(cx, 370), (cx + k * 60, 345), (cx + k * 140, 355), (cx + k * 195, 300),
                   (cx + k * 170, 380), (cx + k * 100, 410), (cx, 400)], fill=gold)
    d.ellipse([cx - 18, 345, cx + 18, 385], fill=gold)
    d.polygon([(cx - 22, 390), (cx + 22, 390), (cx, 440)], fill=gold)
    for y in range(16, s, 80):
        d.polygon([(45, y), (75, y + 32), (45, y + 64), (15, y + 32)], outline=gold, width=12)
    return im.resize((32, 32), Image.LANCZOS)


def replace(name, old, flag):
    # блоки и предметы: один флаг (у анимаций получается один кадр)
    if name.startswith(("item/", "mob_effect/", "painting/")):
        return flag
    w, h = old.size
    if name.startswith("block/"):
        h = min(w, h)
        size = (32, 32)
    else:
        size = (w * 2, h * 2)
    out = Image.new("RGBA", size)
    for x in range(0, size[0], 32):
        for y in range(0, size[1], 32):
            out.paste(flag, (x, y))
    # сохраняем прозрачность, чтобы стекло, цветы и мобы не стали квадратами
    alpha = old.convert("RGBA").crop((0, 0, w, h)).getchannel("A")
    out.putalpha(alpha.resize(size, Image.NEAREST))
    return out


def strip_tint(node):
    """Убирает зелёную подкраску травы и листьев. True, если что-то убрано."""
    found = False
    if isinstance(node, dict):
        found = node.pop("tintindex", None) is not None
        for v in node.values():
            found = strip_tint(v) or found
    elif isinstance(node, list):
        for v in node:
            found = strip_tint(v) or found
    return found


def add_sounds(pack):
    """Все звуки игры заменяет гимном: музыку целиком, остальное коротким отрывком."""
    load = lambda u: json.load(urllib.request.urlopen(u))
    manifest = load("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
    version = load(next(v["url"] for v in manifest["versions"] if v["id"] == VERSION))
    h = load(version["assetIndex"]["url"])["objects"]["minecraft/sounds.json"]["hash"]
    sounds = load(f"https://resources.download.minecraft.net/{h[:2]}/{h}")
    new = {}
    for name, entry in sounds.items():
        full = name.startswith(("music.", "music_disc."))
        sound = {"name": "kz:anthem", "stream": True} if full else "kz:short"
        new[name] = {"replace": True, "sounds": [sound]}
        if "subtitle" in entry:
            new[name]["subtitle"] = entry["subtitle"]
    pack.writestr("assets/minecraft/sounds.json", json.dumps(new))
    pack.write("anthem.ogg", "assets/kz/sounds/anthem.ogg")
    pack.write("short.ogg", "assets/kz/sounds/short.ogg")
    print("Заменено звуков:", len(new))


def main():
    flag = draw_flag()
    count = 0
    with zipfile.ZipFile(get_jar()) as jar, \
         zipfile.ZipFile("kz-textures.zip", "w", zipfile.ZIP_DEFLATED) as pack:
        pack.writestr("pack.mcmeta", json.dumps(
            {"pack": {"description": "Всё в флагах Казахстана", "min_format": 97, "max_format": 99}}))
        icon = io.BytesIO()
        flag.resize((128, 128), Image.NEAREST).save(icon, "PNG")
        pack.writestr("pack.png", icon.getvalue())
        add_sounds(pack)
        for path in jar.namelist():
            prefix = "assets/minecraft/textures/"
            if path.startswith(prefix) and path.endswith(".png"):
                name = path[len(prefix):]
                if not name.startswith(FOLDERS):
                    continue
                buf = io.BytesIO()
                replace(name, Image.open(io.BytesIO(jar.read(path))), flag).save(buf, "PNG")
                pack.writestr(path, buf.getvalue())
                count += 1
            elif path.startswith("assets/minecraft/models/block/") and path.endswith(".json"):
                model = json.loads(jar.read(path))
                if strip_tint(model):
                    pack.writestr(path, json.dumps(model))
    print("Заменено текстур:", count)


main()
