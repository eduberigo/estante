"""Voltar no leitor: botão discreto, registro no "Testar pedal e gestos" e o gesto de borda do Android
(com a tela cheia ligada e desligada)."""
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


CFG_ITEMS = ("Lixeira", "Backup", "Biblioteca", "Fora do app", "Cruzeiro: dura", "Testar pedal", "Botão Voltar no leitor",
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


def viradas():
    out = adb("logcat", "-d", "-s", "Estante:I", timeout=30)
    return [l.split("virada", 1)[1].strip() for l in out.splitlines() if "virada →" in l]


def ms(line):
    mm = re.search(r"em (\d+) ms", line)
    return int(mm.group(1)) if mm else -1


def page_shown():
    """Mostra as barras (toque no meio), lê "n / total" e esconde de novo."""
    sh(f"input swipe {W // 2} {H // 2} {W // 2 + 2} {H // 2 + 1} 100"); time.sleep(1.5)
    t = texts()
    sh(f"input swipe {W // 2} {H // 2} {W // 2 + 2} {H // 2 + 1} 100"); time.sleep(1.2)
    return next((v for v in t if re.fullmatch(r"\d+ / \d+", v)), "?")


print("==== VIRADA DE PAGINA")
# Simula "Remover animações" (o app deve animar mesmo assim)
for k in ("animator_duration_scale", "transition_animation_scale", "window_animation_scale"):
    sh(f"settings put global {k} 0")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}/Casamentos"')
time.sleep(6)

def anim_option():
    """Lê o texto da opção "Virada de página: …" no ⋮ (sem tocar nela) e fecha o menu."""
    return cfg_read("Virada de página")


def set_style(style):
    cur = anim_option()
    for _ in range(3):
        if cur.endswith(style):
            break
        toggle("Virada de página")
        cur = anim_option()
    return cur


for style in ("deslizar", "piscar", "sem animação"):
    cur = set_style(style)
    check(f"opção no ⋮: {style}", cur.endswith(style), cur)
    adb("logcat", "-c")
    ok = open_reader()
    sh("input keyevent 22"); time.sleep(1.5)          # pedal: seta para a direita
    p2 = page_shown()
    sh(f"input swipe {int(W * 0.15)} {H // 2} {int(W * 0.15) + 2} {H // 2 + 1} 100"); time.sleep(1.5)   # toque à esquerda
    p1 = page_shown()
    v = viradas()
    for l in v:
        print("   |", l)
    check(f"[{style}] pedal avança e toque à esquerda volta", ok and p2.startswith("2 /") and p1.startswith("1 /"), f"{p2} → {p1}")
    if style == "sem animação":
        check(f"[{style}] sem animação", len(v) >= 2 and all("sem animação" in l and ms(l) < 120 for l in v[:2]))
    else:
        check(f"[{style}] anima mesmo com as animações do sistema desligadas",
              len(v) >= 2 and all(style in l and ms(l) >= 150 for l in v[:2]), ", ".join(str(ms(l)) for l in v))
    sh("input keyevent 4"); time.sleep(2)

# deixa como padrão (deslizar) e devolve as animações do sistema
check("volta ao padrão: deslizar", set_style("deslizar").endswith("deslizar"))
for k in ("animator_duration_scale", "transition_animation_scale", "window_animation_scale"):
    sh(f"settings put global {k} 1")
print("==== FIM VIRADA")
