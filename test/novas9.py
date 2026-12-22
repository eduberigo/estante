"""Busca dentro do setlist, modo estudo e contagem do cruzeiro (zera no domingo / Zerar agora)."""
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


print("==== NOVAS 9")
E1 = f"{C}/Estudo Um - Teste.pdf"
E2 = f"{C}/Estudo Dois - Teste.pdf"
sh(f'cp "{P}" "{E1}"; cp "{P}" "{E2}"')
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}" --es setlistCom "Busca SL|{P}|{G}"')
time.sleep(8)

# ---------- busca dentro do setlist ----------
scroll_top()
scroll_to("Busca SL")
tap("Busca SL", exact=True, wait=3)
tap("Procurar neste setlist", wait=1.5)
sh("input text garota"); time.sleep(2)
hide_ime()
t = texts()
check("busca no setlist: mostra só a que bate", any(v == "1 de 2" for v in t) and any(v.startswith("Garota") for v in t) and not any(v.startswith("Perfect") for v in t),
      str([v for v in t if "de 2" in v or v.startswith("Garota") or v.startswith("Perfect")]))
adb("logcat", "-c", "-b", "crash")
long_tap("Garota", wait=1.5)
print("   barra:", [v for v in texts() if v in ("1 música", "Remover", "Copiar para…")])
tap("Remover", exact=True, wait=2)
print("   janela:", texts()[:6])
tap("Remover", exact=True, wait=2)
print("   depois de remover:", texts()[:10])
crash = adb("logcat", "-d", "-b", "crash")
if crash.strip():
    print("   CRASH:\n" + "\n".join(crash.splitlines()[:30]))
tap("Limpar busca do setlist", wait=1.5)
t = texts()
check("removeu a música certa (sobrou a Perfect)", any(v.startswith("Perfect") for v in t) and not any(v.startswith("Garota") for v in t))
home()

# ---------- modo estudo ----------
menu("Modo estudo")
t = texts()
check("modo estudo ligado: faixa de aviso", any(v.startswith("Modo estudo: o que você abrir") for v in t))
tr = play(E1)
check("no leitor aparece 'Estudo'", any(v.startswith("Estudo •") for v in tr), str([v for v in tr if ":" in v][:3]))
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{C}"'); time.sleep(6)
check("modo estudo continua ligado depois de fechar o app", any(v.startswith("Modo estudo: o que você abrir") for v in texts()))
check("aberta no modo estudo NÃO conta como tocada", badge_of("Estudo Um") is False, str(badge_of("Estudo Um")))
tap("Desligar", exact=True, wait=1.5)
check("desligar pela faixa", not any(v.startswith("Modo estudo: o que você abrir") for v in texts()))
play(E2)
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{C}"'); time.sleep(6)
check("com o modo estudo desligado, conta como tocada", badge_of("Estudo Dois") is True, str(badge_of("Estudo Dois")))

# ---------- contagem do cruzeiro ----------
tap("Início", exact=True, wait=2)
scroll_to("Tocadas por período")
tap("Ver", exact=True, wait=3)
tap("Cruzeiro desta semana", exact=True, wait=2)   # pode haver um cruzeiro salvo por outro teste
t = texts()
check("Tocadas: 'Cruzeiro desta semana' e 'Começa: Domingo'", any(v == "Cruzeiro desta semana" for v in t) and any(v.startswith("Começa: Domingo") for v in t),
      str([v for v in t if "Cruzeiro" in v or "Começa" in v]))
before = next((v for v in t if "música(s)" in v), "")
tap("Zerar agora", exact=True, wait=1.5)
tap("Zerar", exact=True, wait=2)
t = texts()
after = next((v for v in t if "música(s)" in v), "")
check("Zerar agora: contagem recomeça (0 músicas)", any("(zerado)" in v for v in t) and "0 música(s)" in after, f"{before} → {after}")
tap("Desfazer zerar", exact=True, wait=2)
t = texts()
back = next((v for v in t if "música(s)" in v), "")
check("Desfazer zerar volta a contagem", any(v == "Cruzeiro desta semana" for v in t) and back == before, f"{back}")
tap("Começa: Domingo", wait=1.5)
tap("Segunda", wait=1.5)
check("mudar o dia de início", any(v.startswith("Começa: Segunda") for v in texts()))
tap("Começa: Segunda", wait=1.5)
tap("Domingo", wait=1.5)
sh(f'rm -f "{E1}" "{E2}"')
crash = adb("logcat", "-d", "-b", "crash")
if crash.strip():
    print("   CRASH (fim):\n" + "\n".join(crash.splitlines()[:30]))
print("==== FIM NOVAS 9")
