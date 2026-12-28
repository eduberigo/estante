"""Separar cópias idênticas (cartão): por livro inteiro, sem apagar, com devolver tudo."""
import re, subprocess, time
import xml.etree.ElementTree as ET

PKG = "com.eduberigo.estante"
A = "/sdcard/Partituras"
P = f"{A}/Casamentos/Perfect - Ed Sheeran - X - pop - G - 95.pdf"


def adb(*a, timeout=40):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        return ""


def sh(c):
    return adb("shell", c)


def dump():
    for _ in range(3):
        x = adb("exec-out", "uiautomator", "dump", "/dev/tty", timeout=30)
        i, j = x.find("<?xml"), x.rfind("</hierarchy>")
        if i >= 0 and j > i:
            try:
                return ET.fromstring(x[i:j + len("</hierarchy>")])
            except ET.ParseError:
                pass
        time.sleep(1)
    return None


def texts(r=None):
    r = dump() if r is None else r
    out = []
    if r is None:
        return out
    for n in r.iter("node"):
        for k in ("text", "content-desc"):
            v = (n.get(k) or "").strip()
            if v:
                out.append(v)
    return out


def node(r, want, exact=False):
    if r is None:
        return None
    for n in r.iter("node"):
        for k in ("text", "content-desc"):
            v = (n.get(k) or "").strip()
            if (v == want) if exact else (want in v):
                return n
    return None


def center(n):
    b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
    return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2


def tap(want, exact=False, wait=2.0):
    n = node(dump(), want, exact)
    if n is None:
        print(f"   (não achei '{want}')")
        return False
    x, y = center(n)
    sh(f"input swipe {x} {y} {x + 3} {y + 2} 110")
    time.sleep(wait)
    return True


CFG_ITEMS = ("Separar cópias", "Exportar a lista", "Lixeira", "Backup", "Biblioteca", "Fora do app", "Cruzeiro: dura", "Testar pedal", "Botão Voltar no leitor",
             "Lupa no leitor", "Tela cheia do leitor", "Virada de página", "Recorte automático", "Busca: ", "Desfazer: ")


def cfg_find(item):
    """Abre ⋮ → Configurações… e rola até a opção; devolve o nó (sem tocar)."""
    tap("Mais", exact=True)
    tap("Configurações…")
    for i in range(10):
        r = dump()
        for n in (r.iter("node") if r is not None else ()):
            if (n.get("text") or "").strip().startswith(item):
                b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
                if b[3] - b[1] > 10:
                    return n
        m0 = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
        w0, h0 = int(m0.group(1)), int(m0.group(2))
        sh(f"input swipe {w0 // 2} {h0 * 2 // 3} {w0 // 2} {h0 // 3} 400"); time.sleep(1)
    print(f"   (configurações: não achei '{item}')")
    return None


def cfg(item, wait=2.5):
    n = cfg_find(item)
    if n is None:
        return False
    b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    sh(f"input swipe {x} {y} {x + 3} {y + 2} 110"); time.sleep(wait)
    return True


def cfg_read(item):
    n = cfg_find(item)
    txt = (n.get("text") or "").strip() if n is not None else ""
    sh("input keyevent 4"); time.sleep(1.2)
    return txt


def menu(item):
    if item.startswith(CFG_ITEMS):
        return cfg(item)
    tap("Mais", exact=True)
    for _ in range(5):
        r = dump()
        n = node(r, item)
        if n is not None:
            b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
            if b[3] - b[1] > 10:
                return tap(item)
        cands = [x for x in (node(r, "Atualizar", exact=True), node(r, "Lixeira…", exact=True), node(r, "Texto", exact=True),
                             node(r, "Recorte automático"), node(r, "Modo estudo"), node(r, "Virada de página")) if x is not None]
        a = max(cands, key=lambda x: center(x)[1]) if cands else None
        if a is None:
            break
        x, y = center(a)
        sh(f"input swipe {x} {y} {x} {max(5, y - 300)} 300"); time.sleep(1)
    print(f"   (menu: não achei '{item}')")
    return False


def toggle(item):
    """Liga/desliga uma opção do ⋮ e fecha o menu (ele fica aberto depois de um liga/desliga)."""
    menu(item)
    if item.startswith(CFG_ITEMS):
        sh("input keyevent 4"); time.sleep(1.2)
        return
    for _ in range(2):
        r = dump()
        if node(r, "Atualizar", exact=True) is None and node(r, "Lixeira…", exact=True) is None:
            return
        sh("input keyevent 4"); time.sleep(1.2)


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


def in_reader(r=None):
    t = texts(r)
    return not any(v == "Mais" for v in t) and not any("Início" == v for v in t)


def open_reader():
    """Abre a Perfect no leitor; devolve True se o leitor abriu mesmo."""
    sh(f'am start -n {PKG}/.MainActivity --es abrir "{P}"')
    for _ in range(6):
        time.sleep(1.5)
        if node(dump(), "Voltar (leitor)") is not None:
            return True
    return False


def at_home():
    r = dump()
    return node(r, "Mais") is not None and node(r, "Voltar (leitor)") is None


def log_texts():
    menu("Testar pedal e gestos")
    t = texts()
    tap("Fechar", exact=True)
    return t


m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
W, H = int(m.group(1)), int(m.group(2))
C = f"{A}/Casamentos"
G = f"{C}/Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"


def long_tap(want, exact=False, wait=2.0):
    n = node(dump(), want, exact)
    if n is None:
        print(f"   (não achei '{want}' para segurar)")
        return False
    x, y = center(n)
    sh(f"input swipe {x} {y} {x} {y} 900")
    time.sleep(wait)
    return True


def hide_ime():
    if "mInputShown=true" in sh("dumpsys input_method | grep mInputShown"):
        sh("input keyevent 4"); time.sleep(1)


def type_text(t):
    sh(f'input text "{t.replace(" ", "%s")}"'); time.sleep(1)
    hide_ime()


def scroll_to(text, tries=10):
    for _ in range(tries):
        if any(v.startswith(text) for v in texts()):
            return True
        sh(f"input swipe {W // 3} {H * 3 // 4} {W // 3} {H // 4} 400"); time.sleep(1.2)
    return False


def scroll_top():
    for _ in range(6):
        sh(f"input swipe {W // 2} {H // 4} {W // 2} {H * 3 // 4} 200"); time.sleep(0.6)


def index_logs():
    out = adb("logcat", "-d", "-s", "Estante:I", timeout=30)
    return [l.split("Estante:", 1)[-1].strip() for l in out.splitlines() if "lida(s) agora" in l]


def bar_title():
    t = texts()
    return next((v for v in t if re.fullmatch(r"\d+ setlists?", v)), None) or \
        next((v for v in t if re.fullmatch(r"\d+ músicas?", v)), "")


def checked_boxes():
    r = dump()
    if r is None:
        return 0, 0
    boxes = [n for n in r.iter("node") if n.get("checkable") == "true"]
    return len([n for n in boxes if n.get("checked") == "true"]), len(boxes)


def detail_of(name):
    """Texto de detalhe ("N músicas") do bloco de setlist com esse nome."""
    r = dump()
    if r is None:
        return ""
    for n in r.iter("node"):
        kids = [(c.get("text") or "") for c in n.iter("node")]
        if name in kids and any(k.endswith("música") or k.endswith("músicas") for k in kids) and len(kids) < 12:
            return next(k for k in kids if k.endswith("música") or k.endswith("músicas"))
    return ""


def find_scroll(text, exact=True, tries=8):
    """Procura um item numa janela com rolagem (rola para cima/baixo no meio da tela)."""
    for i in range(tries):
        if node(dump(), text, exact) is not None:
            return True
        y1, y2 = (H * 2 // 3, H // 3) if i < tries // 2 + 1 else (H // 3, H * 2 // 3)
        sh(f"input swipe {W // 2} {y1} {W // 2} {y2} 350"); time.sleep(1.0)
    return node(dump(), text, exact) is not None


def tap_scroll(text, exact=True, wait=2.0):
    if find_scroll(text, exact):
        return tap(text, exact, wait)
    print(f"   (não achei '{text}' rolando)")
    return False


def home():
    tap("Início", exact=True, wait=2)     # botão da casinha (ou o título, se já estiver no Início)
    scroll_top()


def play(path, secs=36):
    sh(f'am start -n {PKG}/.MainActivity --es abrir "{path}"')
    time.sleep(4)
    t = texts()
    time.sleep(secs - 4)
    sh("input keyevent 4"); time.sleep(2)
    return t


def badge_of(name):
    r = dump()
    if r is None:
        return None
    for n in r.iter("node"):
        if n.get("clickable") != "true":
            continue
        kids = [(c.get("text") or "") for c in n.iter("node")]
        if any(k.startswith(name) for k in kids):
            return "✓ hoje" in kids
    return None


import os
_dump0 = dump


def dump():
    """Igual, mas fecha o aviso "… isn't responding" do emulador (toca em Wait) se aparecer."""
    for _ in range(3):
        r = _dump0()
        if r is None or node(r, "isn't responding") is None:
            return r
        w = node(r, "Wait", exact=True)
        if w is None:
            return r
        x, y = center(w)
        sh(f"input tap {x} {y}"); time.sleep(2)
    return _dump0()


def lupa(r):
    out = []
    for n in (r.iter("node") if r is not None else ()):
        if (n.get("content-desc") or "") == "Buscar":
            # o tamanho é o do botão (o nó clicável em volta do ícone)
            out.append([int(v) for v in re.findall(r"\d+", n.get("bounds"))])
    return out


def keyboard():
    return "mInputShown=true" in sh("dumpsys input_method | grep mInputShown")


def shot(name):
    """Foto da tela, também no registro (em texto), para conferir sem baixar o pacote."""
    import base64, io
    from PIL import Image
    os.makedirs("out", exist_ok=True)
    sh("screencap -p /sdcard/s.png"); adb("pull", "/sdcard/s.png", f"out/{name}.png")
    try:
        im = Image.open(f"out/{name}.png").convert("RGB"); im.thumbnail((1100, 1100))
        o = io.BytesIO(); im.save(o, "JPEG", quality=60)
        x = base64.b64encode(o.getvalue()).decode()
        for i in range(0, len(x), 4000):
            print(f"FOTO {name} {x[i:i + 4000]}", flush=True)
    except Exception as e:
        print("   (foto falhou)", e)


def big_low(name):
    b = lupa(dump())
    # Deitado, a lista ocupa a esquerda e a pré-visualização a direita: a lupa fica no canto da lista.
    ok = len(b) == 1 and (b[0][0] + b[0][2]) / 2 > W * (0.8 if H > W else 0.4) and (b[0][1] + b[0][3]) / 2 > H * 0.8
    check(f"{name}: uma lupa, embaixo à direita", ok, f"{b} de {W}x{H}")


import json, zipfile, shutil

FILES = f"/data/data/{PKG}/files"


def ls(d):
    return sorted(x for x in sh(f'cd "{d}" 2>/dev/null && find . -type f ! -name ".nomedia"').split("\n") if x.strip())


print("==== COPIAS")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
sh("sm set-virtual-disk true"); time.sleep(6)
disk = sh("sm list-disks").strip().splitlines()
sh(f"sm partition {disk[-1].strip()} public"); time.sleep(12)
vol = re.search(r"public:\S+ mounted (\S+)", sh("sm list-volumes all"))
CARD = f"/storage/{vol.group(1)}"
R = f"{CARD}/chalezinho"
print("   cartão:", CARD)
from PIL import Image, ImageDraw
shutil.rmtree("out/ch", ignore_errors=True)


def page(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im = Image.new("L", (300, 400), 255); ImageDraw.Draw(im).text((20, 20), text, fill=0); im.save(path)


for i in range(1, 13):
    for d, nm in (("pop rock/Phil", "123456-Phil Collins_Page_%02d.jpg"), ("arquivos/organizar", "123456-Phil Collins_Page_%02d.jpg"), ("arquivos/organizar", "123456-Phil Collins (1)_Page_%02d.jpg")):
        page(f"out/ch/{d}/{nm % i}", f"phil {i}")
    if i != 5:   # faltando a página 5
        page(f"out/ch/jazz/Miles_Page_{i:02d}.jpg", f"miles {i}")
    if i > 2:    # outra cópia, com a 5 e sem a 1 e a 2: nenhuma das duas está inteira na outra
        page(f"out/ch/z/Miles_Page_{i:02d}.jpg", f"miles {i}")
for n in ("aquarela", "aquarela (1)", "aquarela (2)"):   # três páginas diferentes
    page(f"out/ch/a/{n}.jpg", n)
adb("pull", P, "out/ch/Perfect.pdf"); os.makedirs("out/ch/copias", exist_ok=True)
shutil.copy("out/ch/Perfect.pdf", "out/ch/copias/Perfect (1).pdf")
adb("push", "out/ch/.", R, timeout=200)
antes = ls(R)
print("   arquivos:", len(antes))
extra = f"{R}/arquivos/organizar/123456-Phil Collins_Page_03.jpg"
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{R}" --es setlistCom "Usa copia|{extra}"'); time.sleep(10)
cfg("Separar cópias", wait=4)
t = texts(); shot("copias-escolha")
check("oferece a pasta do cartão", any(v == "Cartão › " + "" or "chalezinho" in v for v in t), str(t[:8]))
tap("Cartão › chalezinho", exact=True, wait=8)
t = texts(); shot("copias-achou")
res = next((v for v in t if "repetidos:" in v), "")
print("  ", res, "|", next((v for v in t if v.startswith("De ")), ""))
check("acha 3 repetidos inteiros: 25 arquivos", res.startswith("3 livros") and "25 arquivos" in res, res)
check("os parecidos ficam de fora", any("1 parecidos" in v or "1 parecido" in v for v in t))
check("nada mexido antes de confirmar", ls(R) == antes)
tap("Separar 25 arquivos", exact=True, wait=8)
t = texts(); shot("copias-pronto")
check("avisa que separou e que nada foi apagado", any("25 arquivos" in v and "Nada foi apagado" in v for v in t), str(t[:6]))
dep = ls(R)
check("na pasta ficou uma cópia só de cada", len(dep) == len(antes) - 25 and "./pop rock/Phil/123456-Phil Collins_Page_01.jpg" in dep and "./Perfect.pdf" in dep and not any("organizar" in x for x in dep), f"{len(dep)}")
check("os livros incompletos e as páginas (1) (2) continuam", sum("Miles" in x for x in dep) == 21 and sum("aquarela" in x for x in dep) == 3)
D = f"{CARD}/Estante-Duplicadas"
dup = ls(D)
check("as 25 estão em Estante-Duplicadas, com as pastas de origem", sum(x.endswith((".jpg", ".pdf")) for x in dup) == 25 and any("/chalezinho/arquivos/organizar/" in x for x in dup), str(dup[:2]))
sl = sh(f"cat {FILES}/setlists.json")
check("o setlist que usava a cópia passou para a que ficou", "pop rock" in sl and "organizar" not in sl, sl[:300])
rel = sh(f'cat "$(ls -d {D}/*/ | head -1)livros.tsv"')
check("lista de livros mostra a página que falta", any("Miles" in l and "\t5\t" in l for l in rel.split("\n")), "")
# busca não mostra as separadas
tap("OK", exact=True, wait=2); sh("input keyevent 4"); time.sleep(1.5)
sh(f"am force-stop {PKG}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(14)
idx = sh(f"cat {FILES}/index2.txt")
check("as separadas não voltam para a busca", "Estante-Duplicadas" not in idx)
# segunda vez: nada a separar
cfg("Separar cópias", wait=4); tap("Cartão › chalezinho", exact=True, wait=7)
check("de novo: nenhuma cópia", any("Nenhuma cópia idêntica" in v for v in texts()), str(texts()[:5]))
tap("Voltar", exact=True, wait=3)
check("devolver tudo", tap("Devolver tudo", exact=True, wait=2)); tap("Devolver", exact=True, wait=8); shot("copias-devolveu")
check("tudo voltou ao que era", ls(R) == antes, f"{len(ls(R))} de {len(antes)}")
# "Unificar cópias" → "Decidir tudo por mim": biblioteca inteira (cartão + memória interna), sem escolher nada
V = f"{A}/Repertório Ana"
sh(f'rm -rf "{V}"; mkdir -p "{V}"; cp "{A}/Casamentos/Perfect - Ed Sheeran - X - pop - G - 95.pdf" "{A}/Casamentos/Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf" "{V}/"')
# (o teste copia como root: devolve o dono normal, senão o Android não deixa o app mover)
print("   ", sh(f'ls -ln "/data/media/0/Partituras/"; chown -R $(stat -c %u:%g /data/media/0/Partituras/Casamentos) "/data/media/0/Partituras/Repertório Ana"; chmod -R 2770 "/data/media/0/Partituras/Repertório Ana"; ls -lnd /data/media/0/Partituras/*').replace("\n", " | "))
casa = ls(f"{A}/Casamentos")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{R}|{A}/Casamentos|{V}"'); time.sleep(12)
menu("Unificar cópias"); time.sleep(8); shot("auto-unificar")
check("Unificar oferece decidir tudo", tap("Decidir tudo por mim", exact=True, wait=9))
t = texts(); shot("auto-achou")
check("tudo já escolhido: 27 arquivos no cartão e na memória", any(v.startswith("5 livros") and "27 arquivos" in v for v in t) and node(dump(), "Separar 27 arquivos", exact=True) is not None, str(t[:6]))
check("avisa da pasta que perde músicas", any('a pasta "Repertório Ana"' in v for v in t))
tap("Separar 27 arquivos", exact=True, wait=10); t = texts(); shot("auto-pronto")
check("separou as 27", any("27 arquivos" in v and "Nada foi apagado" in v for v in t), str(t[:6]))
DI = "/sdcard/Estante-Duplicadas"
ni, nc = (sum(x.endswith((".jpg", ".pdf")) for x in ls(d)) for d in (DI, D))
check("cada uma ficou no armazenamento de origem: 2 na memória, 25 no cartão", (ni, nc) == (2, 25), f"{ni}, {nc}")
check("Casamentos ficou inteira", ls(f"{A}/Casamentos") == casa and not ls(V))
s = json.loads(sh(f"cat {FILES}/setlists.json")); s = s if isinstance(s, list) else s.get("setlists", [])
ev = [x for x in s if x.get("name") == "Repertório Ana"]
check("a pasta do evento virou setlist, com as músicas que ficaram", len(ev) == 1 and len(ev[0]["items"]) == 2 and all("/Casamentos/" in i["path"] for i in ev[0]["items"]), str(ev)[:300])
for i in range(2):
    check(f"devolver ({i + 1})", tap("Devolver tudo", exact=True, wait=2)); tap("Devolver", exact=True, wait=8)
    tap("OK", exact=True, wait=3)
check("tudo de volta nos dois lugares", ls(R) == antes and len(ls(V)) == 2, f"{len(ls(R))}/{len(antes)}, {len(ls(V))}")
sh(f'rm -rf "{V}" "{DI}"')
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "com.eduberigo" not in crash, crash[:400])
sh(f'rm -rf "{R}" "{D}"')
print("==== FIM COPIAS")
