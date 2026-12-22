"""Biblioteca: escolher as pastas que entram na busca, separada das pastas do Início."""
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


def search(q):
    tap("Buscar", wait=2)
    sh("input keyevent 123"); sh("input keyevent --longpress 67"); time.sleep(0.3)
    for _ in range(25):
        sh("input keyevent 67")
    sh(f"input text {q}"); time.sleep(5)
    hide_ime()
    t = texts()
    sh("input keyevent 4"); time.sleep(1)
    if any(v == "Fechar busca" or v.startswith("Buscando") for v in texts()):
        sh("input keyevent 4"); time.sleep(1)
    return t


def tap_near(label, row_text):
    r = dump()
    if r is None:
        return False
    rows = [n for n in r.iter("node") if (n.get("text") or "").startswith(row_text)]
    btns = [n for n in r.iter("node") if (n.get("text") or "") == label]
    if not rows or not btns:
        print(f"   (não achei '{label}' perto de '{row_text}')")
        return False
    _, ry = center(rows[0])
    b = min(btns, key=lambda n: abs(center(n)[1] - ry))
    x, y = center(b)
    sh(f"input swipe {x} {y} {x + 2} {y + 1} 100"); time.sleep(2)
    return True


_dump0 = dump


def dump():
    """Igual, mas fecha o aviso "… isn't responding" do emulador (toca em Wait) se aparecer."""
    for _ in range(3):
        r = _dump0()
        if r is None:
            return r
        n = next((x for x in r.iter("node") if "isn't responding" in (x.get("text") or "")), None)
        if n is None:
            return r
        w = next((x for x in r.iter("node") if (x.get("text") or "") == "Wait"), None)
        if w is None:
            return r
        x, y = center(w)
        sh(f"input tap {x} {y}"); time.sleep(2)
    return _dump0()


print("==== BIBLIOTECA")
time.sleep(15)   # emulador ainda acomodando depois de ligar
D = f"{A}/OutraBiblio"
sh(f'mkdir -p "{D}"; cp "{P}" "{D}/Fora Teste - X.pdf"')
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}"')
time.sleep(9)
t = search("Fora")
check("pasta fora da biblioteca: não aparece na busca", not any(v.startswith("Fora Teste") for v in t), str([v for v in t if "resultado" in v]))
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{D}"'); time.sleep(7)
t = texts()
check("pasta fora da biblioteca mostra '+ Biblioteca'", any(v == "+ Biblioteca" for v in t), str([v for v in t if "Bibli" in v or "Início" in v]))
tap("+ Biblioteca", exact=True, wait=2)
check("depois de pôr: o botão some", not any(v == "+ Biblioteca" for v in texts()))
time.sleep(4)
t = search("Fora")
check("pôr na biblioteca: entra na busca", any(v.startswith("Fora Teste") for v in t), str([v for v in t if "resultado" in v or "Fora" in v]))

menu("Biblioteca")
t = texts()
check("diálogo Biblioteca lista as pastas", any(v == "OutraBiblio" for v in t) and any(v == "Casamentos" for v in t), str(t[:12]))
check("diálogo tem '+ Adicionar pasta' e '+ Todo'", any(v.startswith("+ Adicionar pasta") for v in t) and any(v.startswith("+ Todo:") for v in t))
tap_near("Tirar", "OutraBiblio")
check("Tirar: some do diálogo", not any(v == "OutraBiblio" for v in texts()))
tap("Fechar", exact=True, wait=1.5)
time.sleep(2)
t = search("Fora")
check("tirar da biblioteca: sai da busca", not any(v.startswith("Fora Teste") for v in t))
check("…e o arquivo continua no aparelho", "Fora Teste - X.pdf" in sh(f'ls "{D}"'))

# Início e biblioteca separados
tap("Início", exact=True, wait=2)
scroll_top()
find_scroll("Casamentos", tries=10)
long_tap("Casamentos", exact=True, wait=1.5)
tap("Remover do Início", wait=2)
t = search("Perfect")
check("tirar do Início não tira da biblioteca (busca continua achando)", any(v.startswith("Perfect") for v in t))

# adicionar pela escolha de pasta
menu("Biblioteca")
tap("+ Adicionar pasta", wait=2.5)
t = texts()
check("escolher pasta para a biblioteca: barra com aviso", any("na biblioteca (busca)" in v for v in t), str([v for v in t if "Entre" in v]))
sh("input keyevent 4"); time.sleep(1)
sh(f'rm -rf "{D}"')
print("==== FIM BIBLIOTECA")
