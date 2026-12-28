"""Tamanho do texto e da tela: nenhum botão cortado, em tablet e celular."""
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


CFG_ITEMS = ("Exportar a lista", "Lixeira", "Backup", "Biblioteca", "Fora do app", "Cruzeiro: dura", "Testar pedal", "Botão Voltar no leitor",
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


import json, zipfile

FILES = f"/data/data/{PKG}/files"
D = f"{A}/ListaTeste"
LISTA = open("test/lista-7dias.txt", encoding="utf-8").read()
SONGS = [l.strip() for l in LISTA.splitlines() if l.strip() and not l.startswith("DIA ")]


adb("push", "test/lista-7dias.txt", "/sdcard/Download/Cruzeiro 7 dias.txt")


def bars():
    """Alturas das barras do sistema (em cima, embaixo)."""
    d = sh("dumpsys window displays")
    nav = [int(x) for x in re.findall(r"type=navigationBars[^\n]*?frame=\[\d+,(\d+)\]\[\d+,\d+\]", d)]
    return nav[0] if nav else None


def abre(extra=""):
    sh(f"am force-stop {PKG}")
    sh(f'am start -n {PKG}/.MainActivity {extra}'); time.sleep(7)
    sh(f'am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -t text/plain -d "file:///sdcard/Download/Cruzeiro%207%20dias.txt"'); time.sleep(12)


def inteiro(nome, alvo="Criar os 28 setlists"):
    n = node(dump(), alvo, exact=True)
    if n is None:
        check(f"{nome}: botão à vista", False, str(texts()[-6:])); return
    b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
    m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1]); w, h = int(m.group(1)), int(m.group(2))
    if DEITADO: w, h = h, w
    nav = bars() or h
    dens = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160
    alt = (b[3] - b[1]) / dens
    check(f"{nome}: botão inteiro, acima da barra do sistema", b[3] <= nav and b[2] <= w and b[0] >= 0 and alt >= 14, f"{b} altura {alt:.0f}dp, tela {w}x{h}, barra em {nav}")


DEITADO = False
print("   Android", sh("getprop ro.build.version.release").strip())
sh("settings put system accelerometer_rotation 0; settings put system user_rotation 0")
primeira = "--ez limpar true"
TELAS = (("tablet", "1848x2960", 280, 1.0), ("tablet letra grande", "1848x2960", 280, 1.5), ("celular", "1080x2340", 420, 1.0), ("celular letra grande", "1080x2340", 420, 1.5))
for nome, size, dens, fs in TELAS:
    sh(f"am force-stop {PKG}"); sh(f"wm size {size}; wm density {dens}; settings put system font_scale {fs}"); time.sleep(6)
    abre(primeira); primeira = ""
    shot(f"{nome.replace(' ', '-')}-lista"); inteiro(nome)
    n = node(dump(), "Cruzeiro 7 dias", exact=True)
    if n is not None:
        x, y = center(n); sh(f"input tap {x} {y}"); time.sleep(3)
        shot(f"{nome.replace(' ', '-')}-teclado"); print("    teclado:", keyboard()); inteiro(nome + ", com teclado")
        hide_ime()
sh("settings put system font_scale 1.0; settings put system user_rotation 1"); DEITADO = True; time.sleep(5)
abre(); shot("celular-deitado"); inteiro("celular deitado")
sh("settings put system user_rotation 0; wm size reset; wm density reset")

DEITADO = False
# Painel "Tamanho e visualização"
sh("settings put system accelerometer_rotation 0; wm size 1848x2960; wm density 280"); time.sleep(6)
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}/Casamentos"'); time.sleep(8)


def caixa(want, exact=True):
    n = node(dump(), want, exact)
    return [int(v) for v in re.findall(r"\d+", n.get("bounds"))] if n is not None else None


def alt(want, exact=True):
    b = caixa(want, exact)
    return b[3] - b[1] if b else 0


def larg(want, exact=True):
    b = caixa(want, exact)
    return b[2] - b[0] if b else 0


def vezes(d, n):
    for _ in range(n):
        tap(d, exact=True, wait=0.8)


def ajustes():
    """Largura do nome 'Lixeira…' nas Configurações (janela separada da lista)."""
    tap("Mais", exact=True); tap("Configurações…"); v = larg("Aparência"); sh("input keyevent 4"); time.sleep(1.5)
    return v


a0, l0, c0 = larg("Favoritos"), larg("Buscar"), ajustes()
tap("Mais", exact=True); shot("menu"); tap("Tamanho e visualização…", exact=True); shot("painel")
check("painel abre com tudo", all(node(dump(), x) is not None for x in ("Aumentar: Tela toda", "Aumentar: Texto", "Aumentar: Miniaturas")), str(texts()[-30:]))
vezes("Aumentar: Texto", 4); shot("painel-texto140"); tap("Fechar", exact=True); a1 = larg("Favoritos")
check("texto 140%: a lista cresce", a0 and 1.25 < a1 / a0 < 1.6, f"{a0} -> {a1}")
c1 = ajustes()
check("texto 140%: as Configurações também crescem", c0 and 1.25 < c1 / c0 < 1.6, f"{c0} -> {c1}")
cfg("Lixeira"); shot("lixeira-140"); check("Lixeira: Fechar à vista", node(dump(), "Fechar", exact=True) is not None); tap("Fechar", exact=True)
tap("Mais", exact=True); tap("Tamanho e visualização…", exact=True)
vezes("Aumentar: Tela toda", 4); vezes("Aumentar: Lupa da lista", 1); shot("painel-tela120"); tap("Fechar", exact=True); l1 = larg("Buscar")
check("tela 120% e lupa enorme", l0 and 1.4 < l1 / l0 < 1.65, f"{l0} -> {l1}")
sh(f"am force-stop {PKG}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(7)
check("guarda depois de fechar o app", abs(larg("Buscar") - l1) < 4 and larg("Favoritos") > a1, f"{larg('Buscar')}, {larg('Casamentos')}")
abre(); shot("lista-grande"); inteiro("tablet, texto 140% e tela 120%")
check("Aa na tela da lista abre o painel", tap("Tamanho e visualização", exact=True) and node(dump(), "Padrão", exact=True) is not None); shot("lista-painel")
tap("Padrão", exact=True, wait=1.5); tap("Fechar", exact=True, wait=1.5); inteiro("tablet, de volta ao padrão")
sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); time.sleep(1.5)
check("Padrão devolve os tamanhos", abs(larg("Buscar") - l0) < 4 and abs(larg("Favoritos") - a0) < 4, f"{larg('Buscar')}/{l0}, {larg('Casamentos')}/{a0}")
sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --es pasta "{A}/Casamentos"'); time.sleep(7)
tap("Mais", exact=True); tap("Tamanho e visualização…", exact=True)
f = node(dump(), "Pastas, setlists e busca: Grade", exact=True)
if f is None:
    sh(f"input swipe {900} {2700} {900} {2300} 300"); time.sleep(1)
for m in ("Lado a lado", "Lista", "Grade"):
    check(f"modo {m}", tap(f"Pastas, setlists e busca: {m}", exact=True, wait=1.5)); shot("modo-" + m.replace(" ", "-"))
sh("input keyevent 4"); time.sleep(1)
sh("wm size 1080x2340; wm density 420"); time.sleep(5)
sh(f"am force-stop {PKG}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(7)
tap("Mais", exact=True); tap("Tamanho e visualização…", exact=True); shot("celular-painel")
check("celular: painel cabe", node(dump(), "Fechar", exact=True) is not None and node(dump(), "Aumentar: Tela toda", exact=True) is not None)
sh("input keyevent 4"); time.sleep(1)
cfg("Separar cópias idênticas"); shot("celular-copias"); sh("input keyevent 4")
# janela comprida com letra grande: rola até o fim e o último item fica acima da barra
sh("settings put system font_scale 1.5"); time.sleep(3)
sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --es pasta "{A}/Casamentos"'); time.sleep(7)
long_tap("Perfect", wait=2.5); tap("Opções", wait=2)
for _ in range(6):
    sh("input swipe 540 1700 540 700 300"); time.sleep(0.6)
shot("celular-opcoes")
fim = max((int(re.findall(r"\d+", n.get("bounds"))[3]) for n in (dump() or ET.Element("x")).iter("node") if (n.get("text") or "").strip()), default=0)
check("opções do arquivo: o fim da janela aparece", 0 < fim <= (bars() or 2340), f"{fim}, barra em {bars()}")
sh("settings put system font_scale 1.0; wm size reset; wm density reset")
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "estante" not in crash, crash[:300])
print("==== FIM TAMANHO")
