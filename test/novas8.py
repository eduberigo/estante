"""Setlists como arquivos, músicas do setlist selecionáveis, Adicionar a setlist navegável, repetidas, juntar, tocada hoje e pedal sem trocar de música."""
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
    """Texto de detalhe ("N músicas") do bloco de setlist com esse nome (rola um pouco se estiver cortado)."""
    d = _detail_of(name)
    if not d:
        sh(f"input swipe {W // 2} {H * 2 // 3} {W // 2} {H // 2} 300"); time.sleep(1)
        d = _detail_of(name)
    return d


def _detail_of(name):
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


print("==== NOVAS 8")
# Outros testes podem ter apagado/movido as partituras de exemplo: garante que estão no lugar.
for f in ("Perfect - Ed Sheeran - X - pop - G - 95.pdf", "Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"):
    adb("push", f"test/pdfs/{f}", f"{C}/{f}")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}" '
   f'--es setlistCom "Set A|{P}|{G}§Set B|{P}§Set C|{G}" --ei setlistsTeste 14')   # muitos setlists: as janelas precisam rolar
time.sleep(7)
scroll_top()
scroll_to("Set A")

# ---------- seleção de setlists ----------
long_tap("Set A", exact=True, wait=1.5)
check("segurar um setlist: começa a seleção", bar_title() == "1 setlist", bar_title())
ck, bx = checked_boxes()
if ck == 0:   # a barra de seleção empurrou a lista: procura o Set A de novo
    scroll_top(); scroll_to("Set A")
    ck, bx = checked_boxes()
check("caixinhas aparecem nos setlists", bx >= 2 and ck == 1, f"{ck}/{bx}")
find_scroll("Set B")
tap("Set B", exact=True, wait=1.2)
check("tocar marca outro", bar_title() == "2 setlists", bar_title())
tap("Juntar", exact=True, wait=2)
check("janela Juntar", any(v.startswith("Juntar 2 setlists") for v in texts()))
tap("Juntar", exact=True, wait=2)
scroll_to("Set A + Set B")
check("juntou sem repetir (Perfect 1×, Garota 1×)", detail_of("Set A + Set B") == "2 músicas", detail_of("Set A + Set B"))

scroll_to("Set C")
long_tap("Set C", exact=True, wait=1.5)
tap("Copiar", exact=True, wait=2)
scroll_to("Set C (cópia)")
check("copiar setlist", any(v == "Set C (cópia)" for v in texts()))

long_tap("Set C (cópia)", exact=True, wait=1.5)
tap("Pasta", exact=True, wait=2)
tap("+ Nova pasta…", wait=2)
type_text("Show")
tap("OK", exact=True, wait=2)
scroll_top()
t = texts()
check("pôr setlist selecionado numa pasta nova", any(v == "Show  (1)" for v in t), str([v for v in t if "Show" in v]))

scroll_to("Set C (cópia)")
long_tap("Set C (cópia)", exact=True, wait=1.5)
tap("Excluir", exact=True, wait=2)
tap("Excluir", exact=True, wait=2)
check("excluir setlist selecionado", not any(v == "Set C (cópia)" for v in texts()))

scroll_to("Set C")
long_tap("Set C", exact=True, wait=1.5)
tap("Renomear", exact=True, wait=2)
type_text("Set C2")
tap("OK", exact=True, wait=2)
check("renomear setlist selecionado", scroll_to("Set C2"))

# ---------- músicas dentro do setlist ----------
scroll_to("Set A")
tap("Set A", exact=True, wait=3)
long_tap("Perfect", wait=1.5)
check("segurar música do setlist: seleção", bar_title() == "1 música", bar_title())
ck, bx = checked_boxes()
check("caixinhas nas músicas do setlist", ck == 1 and bx >= 2, f"{ck}/{bx}")
tap("Copiar para…", wait=2)
t = texts()
check("Copiar para: mostra pastas e setlists", any(v == "Setlists" for v in t) and any(v == "Show" for v in t), str(t[:12]))
check("Copiar para: o setlist de origem não aparece", not find_scroll("Set A", tries=4))
tap_scroll("Set C2")
long_tap("Garota", wait=1.5)
tap("Copiar para…", wait=2)
tap_scroll("Set C2")
t = texts()
check("repetida: pergunta antes", any(v.startswith('Já está em "Set C2"') for v in t), str(t[:5]))
check("toda repetida: sem 'Só as que faltam'", not any(v.startswith("Só as que faltam") for v in t) and any(v == "Adicionar todas mesmo assim" for v in t))
tap("Cancelar", exact=True, wait=1.5)
sh("input keyevent 4"); time.sleep(1)     # fecha a janela de setlists
sh("input keyevent 4"); time.sleep(1)     # sai da seleção

long_tap("Perfect", wait=1.2)
tap("Garota", wait=1.2)
check("duas músicas marcadas", bar_title() == "2 músicas", bar_title())
tap("Mover para…", wait=2)
tap("Show", exact=True, wait=1.5)
check("entra na pasta (como num explorador)", any(v == "Setlists › Show" for v in texts()))
tap("+ Novo setlist aqui", wait=2)
type_text("Movidas")
tap("OK", exact=True, wait=2.5)
check("mover: saíram do setlist de origem", any(v.startswith("Setlist vazio") for v in texts()))
home()
scroll_to("Movidas")
check("mover: setlist novo dentro da pasta com as 2", detail_of("Movidas") == "2 músicas", detail_of("Movidas"))

tap("Movidas", exact=True, wait=3)
long_tap("Perfect", wait=1.2)
tap("Garota", wait=1.2)
tap("Mover para…", wait=2)
tap_scroll("Set B")
t = texts()
check("parte repetida: oferece 'Só as que faltam (1)'", any(v == "Só as que faltam (1)" for v in t), str(t[:6]))
tap("Só as que faltam (1)", exact=True, wait=2.5)
home()
scroll_to("Set B")
check("Set B ficou com 2 (sem repetir a Perfect)", detail_of("Set B") == "2 músicas", detail_of("Set B"))

scroll_to("Set C2")
tap("Set C2", exact=True, wait=3)
long_tap("Garota", wait=1.2)
tap("Remover", exact=True, wait=2)
tap("Remover", exact=True, wait=2)
home()
scroll_to("Set C2")
check("remover música do setlist", detail_of("Set C2") == "1 música", detail_of("Set C2"))

# ---------- pedal não troca de música sozinho ----------
scroll_to("Set B")
tap("Set B", exact=True, wait=3)
tap("▶ Tocar", wait=5)
for _ in range(6):
    sh("input keyevent 22"); time.sleep(0.35)      # pedal segurado / vários toques
time.sleep(1.5)
t = texts()
check("pedal para na última página (não pula para a próxima)", any(v.startswith("Próxima: Garota de Ipanema") for v in t), str(t[:8]))
sh(f"input swipe {W // 2} {H // 2} {W // 2 + 2} {H // 2 + 1} 100"); time.sleep(1.5)
t = texts()
check("continua na Perfect, última página", any("Perfect" in v for v in t) and any(v == "2 / 2" for v in t), str([v for v in t if "/" in v][:3]))
sh(f"input swipe {W // 2} {H // 2} {W // 2 + 2} {H // 2 + 1} 100"); time.sleep(1.5)
tap("Próxima: Garota", wait=3)
sh(f"input swipe {W // 2} {H // 2} {W // 2 + 2} {H // 2 + 1} 100"); time.sleep(1.5)
t = texts()
check("botão Próxima troca de música", any("Garota" in v for v in t), str(t[:8]))
sh(f"input swipe {W // 2} {H // 2} {W // 2 + 2} {H // 2 + 1} 100"); time.sleep(1)
for _ in range(4):
    sh("input keyevent 21"); time.sleep(0.35)       # pedal para trás no começo da música
time.sleep(1.5)
t = texts()
check("pedal para trás para na 1ª página (não volta de música)", any(v.startswith("‹ Anterior: Perfect") for v in t), str(t[:8]))
sh("input keyevent 4"); time.sleep(2)

# ---------- tocada hoje ----------
sh(f'cp "{P}" "{C}/Nunca Tocada - Teste.pdf"')
sh(f'am start -n {PKG}/.MainActivity --es abrir "{P}"')
time.sleep(38)
sh("input keyevent 4"); time.sleep(2)
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{C}"'); time.sleep(6)
t = texts()
check("arquivo tocado hoje tem a marca", any(v == "✓ hoje" for v in t), str([v for v in t if "hoje" in v]))
r = dump()
row_ok = False
if r is not None:
    for n in r.iter("node"):
        if n.get("clickable") != "true":
            continue
        kids = [(c.get("text") or "") for c in n.iter("node")]
        if any(k.startswith("Nunca Tocada") for k in kids):
            row_ok = "✓ hoje" not in kids
            print("   bloco do arquivo não tocado:", [k for k in kids if k])
            break
check("arquivo não tocado hoje fica sem marca", row_ok)
sh(f'rm -f "{C}/Nunca Tocada - Teste.pdf"')
print("==== FIM NOVAS 8")
