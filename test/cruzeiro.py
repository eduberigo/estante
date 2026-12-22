"""Cruzeiro: zera sozinho no domingo às 5h; muda a duração (só este / todos). Mexe no relógio do emulador."""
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


import calendar, os

FILES = f"/data/data/{PKG}/files"


def clock(y, mo, d, h, mi):
    sh(f"date -u {mo:02d}{d:02d}{h:02d}{mi:02d}{y}.00"); time.sleep(1.5)


def ms(y, mo, d, h, mi=0):
    return calendar.timegm((y, mo, d, h, mi, 0)) * 1000


def open_played():
    sh(f"am force-stop {PKG}")
    sh(f'am start -n {PKG}/.MainActivity --es fixar "{C}"'); time.sleep(6)
    scroll_top()
    scroll_to("Tocadas por período")
    tap("Ver", exact=True, wait=3)
    return texts()


def pick(t, word):
    return next((v for v in t if word in v), "")


def times(t):
    m2 = re.search(r"tocadas (\d+) vez", pick(t, "música(s)"))
    return int(m2.group(1)) if m2 else -1


def badge():
    """O "▶ N×" da Perfect na lista da pasta ("" = sem marca)."""
    sh(f"am force-stop {PKG}")
    sh(f'am start -n {PKG}/.MainActivity --es pasta "{C}"'); time.sleep(6)
    tap("Ver em lista", wait=1.5)
    scroll_to("Perfect")
    return pick(texts(), "▶ ")


print("==== CRUZEIRO")
time.sleep(12)
adb("root"); time.sleep(4); adb("wait-for-device")
sh("settings put global auto_time 0; settings put global auto_time_zone 0; cmd alarm set-timezone GMT; setprop persist.sys.timezone GMT")
clock(2026, 12, 22, 22, 0)
print("   relógio:", sh("date").strip())
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}"'); time.sleep(7)
sh(f"am force-stop {PKG}")
plays = [ms(2026, 12, 19, 22), ms(2026, 12, 20, 2), ms(2026, 12, 20, 21), ms(2026, 12, 22, 21),
         ms(2026, 12, 26, 23), ms(2026, 12, 27, 1, 30), ms(2026, 12, 29, 21)]
os.makedirs("out", exist_ok=True)
open("out/historico.tsv", "w").write("".join(f"{x}\t120\t{P}\n" for x in plays))
adb("push", "out/historico.tsv", "/data/local/tmp/historico.tsv")
print("   ", sh(f"cp /data/local/tmp/historico.tsv {FILES}/historico.tsv; chown $(stat -c %u:%g {FILES}) {FILES}/historico.tsv; restorecon {FILES}/historico.tsv; ls -l {FILES}/historico.tsv").strip())

print("   períodos salvos por outros testes:", sh(f"cat {FILES}/periodos.json").strip()[:400])
# Padrão: domingo, 7 dias
t = open_played()
print("   tela:", [v for v in t if "Cruzeiro" in v or "música(s)" in v or " a " in v][:8])
tap("Cruzeiro desta semana", exact=True, wait=2)   # pode haver um cruzeiro salvo por outro teste
t = texts()
print("   semana:", pick(t, "música(s)"))
check("padrão: começa no domingo e dura 7 dias", pick(t, "Começa:").startswith("Começa: Domingo") and pick(t, "Dura:").startswith("Dura: 7 dias"), pick(t, "Começa:") + " " + pick(t, "Dura:"))
check("mostra quando zera", "Zera sozinho em dom 27/12" in pick(t, "Este cruzeiro"), pick(t, "Este cruzeiro"))
check("terça: 2 vezes neste cruzeiro (sábado e madrugada de domingo ficam no anterior)", times(t) == 2, str(times(t)))
clock(2026, 12, 27, 2, 0)
t = open_played()
check("domingo às 2h: ainda é o cruzeiro anterior (4 vezes)", times(t) == 4, str(times(t)))
b = badge()
check("lista: marca ▶ 4×", b == "▶ 4×", b)
open_played()
sh("input keyevent 3"); time.sleep(1.5)
clock(2026, 12, 27, 5, 10)
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(4)
t = texts()
check("domingo às 5h10, voltando ao app sem fechar: zerou sozinho", times(t) == 0, str(times(t)) + " " + pick(t, "Este cruzeiro"))
b = badge()
check("lista: a marca ▶ sumiu", b == "", b)
clock(2026, 12, 29, 22, 0)
t = open_played()
check("terça seguinte: conta de novo a partir de 1", times(t) == 1, str(times(t)))

# Só este cruzeiro com 10 dias
clock(2026, 12, 22, 22, 0)
open_played()
tap("Dura: 7 dias", wait=2)
tap("10", exact=True, wait=1.5)
t = texts()
check("janela: prévia com 10 dias", "ter 29/12. Zera em qua 30/12" in pick(t, "Cruzeiro atual:"), pick(t, "Cruzeiro atual:"))
tap("Só este cruzeiro", wait=1)
tap("Salvar", exact=True, wait=2)
t = texts()
check("10 dias só neste: mostra a duração e que os próximos são de 7", pick(t, "Dura:").startswith("Dura: 10 dias") and "Os próximos: 7 dias" in pick(t, "Este cruzeiro"), pick(t, "Este cruzeiro"))
clock(2026, 12, 29, 22, 0)
t = open_played()
check("dia 29: não zerou no domingo (5 vezes)", times(t) == 5, str(times(t)))
b = badge()
check("lista: marca ▶ 5×", b == "▶ 5×", b)
clock(2026, 12, 30, 5, 10)
t = open_played()
check("dia 30: zerou e voltou para 7 dias, começando na quarta", times(t) == 0 and pick(t, "Começa:").startswith("Começa: Quarta") and pick(t, "Dura:").startswith("Dura: 7 dias"),
      f"{times(t)} {pick(t, 'Começa:')} {pick(t, 'Este cruzeiro')}")
tap("Começa: Quarta", wait=1.5)
tap("Domingo", wait=2)
t = texts()
check("voltar o começo para domingo", "dom 27/12 a sáb 02/01" in pick(t, "Este cruzeiro"), pick(t, "Este cruzeiro"))

# Todos com 14 dias
tap("Dura: 7 dias", wait=2)
tap("14", exact=True, wait=1)
tap("Este e todos os próximos", wait=1)
tap("Salvar", exact=True, wait=2)
clock(2027, 1, 10, 6, 0)
t = open_played()
check("14 dias para todos: o seguinte também dura 14", pick(t, "Dura:").startswith("Dura: 14 dias") and "dom 10/01 a sáb 23/01" in pick(t, "Este cruzeiro"), pick(t, "Este cruzeiro"))
tap("Começa: Domingo", wait=1.5)
tap("Escolher a data…", wait=2)
check("escolher a data abre o calendário", node(dump(), "OK", exact=True) is not None)
tap("Cancelar", exact=True)
# Fácil de achar: botões sempre visíveis e atalho no ⋮
tap("Últimos 30 dias", exact=True, wait=2)
t = texts()
check("com 'Últimos 30 dias' os botões do cruzeiro continuam e há aviso", pick(t, "Dura:") != "" and pick(t, "A contagem agora está em") != "", pick(t, "A contagem agora está em"))
tap("Contar por cruzeiro", exact=True, wait=2)
check("'Contar por cruzeiro' volta para o cruzeiro", pick(texts(), "A contagem agora está em") == "")
tap("Últimos 30 dias", exact=True, wait=1.5)
home()
print("   antes do menu:", texts()[:14])
tap("Mais", exact=True); print("   menu:", texts()[:25]); sh("input keyevent 4"); time.sleep(1)
menu("Cruzeiro: duração e contagem")
t = texts()
check("⋮ → Cruzeiro abre a tela com a duração", pick(t, "Dura: 14 dias") != "" and pick(t, "A contagem agora está em") == "", pick(t, "Dura:"))

crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "estante" not in crash, crash[:300])
sh("settings put global auto_time 1")
print("==== FIM CRUZEIRO")
