"""Recentes completos, pastas de setlists, seleção em Tocadas e índice que não recomeça do zero."""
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


print("==== NOVAS 6")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}" --es setlistCom "Pacote|{P}|{G}"')
time.sleep(7)

# ---------- Recentes: todas as músicas abertas ----------
sh(f'mkdir -p "{A}/Recentes-teste"')
for i in range(1, 13):
    sh(f'cp "{P}" "{A}/Recentes-teste/Rec {i:02d} - Teste.pdf"')
for i in range(1, 13):
    sh(f'am start -n {PKG}/.MainActivity --es abrir "{A}/Recentes-teste/Rec {i:02d} - Teste.pdf"')
    time.sleep(3.5)
    sh("input keyevent 4"); time.sleep(1.5)
scroll_top()
scroll_to("Recentes")
if not any(v.startswith("Rec ") for v in texts()):   # título no pé da tela: mostra o que vem embaixo
    sh(f"input swipe {W // 3} {H * 2 // 3} {W // 3} {H // 3} 500"); time.sleep(1.2)
t = texts()
rec = next((v for v in t if v.startswith("Recentes  (")), "")
mm = re.search(r"\((\d+)\)", rec)
n_rec = int(mm.group(1)) if mm else 0
check("Início: Recentes mostra o total de músicas abertas", n_rec >= 12, rec)
tiles = [v for v in t if v.startswith("Rec ") and "Teste" in v]
check("Início continua mostrando só as últimas (até 8)", 0 < len(tiles) <= 8, f"{len(tiles)} no Início")
tap("Recentes  (", wait=2.5)
t = texts()
hoje = next((v for v in t if v.startswith("Hoje")), "")
mm = re.search(r"\((\d+)\)", hoje)
check("tocar em Recentes abre a lista com todas", mm is not None and int(mm.group(1)) >= 12, hoje)
sh("input keyevent 4"); time.sleep(1.5)
scroll_to("Recentes")
tap("Recolher ou abrir Recentes", wait=1.5)
t = texts()
check("Recentes recolhido: 'Ver todas' continua", not any(v.startswith("Rec ") for v in t) and any(v == "Ver todas" for v in t))
tap("Ver todas", exact=True, wait=2.5)
check("'Ver todas' abre a lista completa", any(v.startswith("Hoje") for v in texts()))
sh("input keyevent 4"); time.sleep(1.5)
scroll_to("Recentes")
tap("Recolher ou abrir Recentes", wait=1.5)
sh(f'rm -rf "{A}/Recentes-teste"')

# ---------- Pastas de setlists ----------
scroll_top()
tap("+ Pasta", exact=True, wait=2)
type_text("Cruzeiro")
tap("OK", exact=True, wait=2)
t = texts()
check("criar pasta de setlists", any(v == "Cruzeiro  (0)" for v in t), str([v for v in t if "Cruzeiro" in v]))
check("pasta vazia avisa", any(v.startswith("Pasta vazia") for v in t))
long_tap("Pacote", exact=True, wait=2)
tap("Pasta", exact=True, wait=2)
t = texts()
check("selecionar o setlist e tocar em Pasta abre 'Pasta de'", any(v.startswith('Pasta de "Pacote"') for v in t))
tap("Cruzeiro  (0)", wait=2)
t = texts()
i_f = next((i for i, v in enumerate(t) if v == "Cruzeiro  (1)"), -1)
i_s = next((i for i, v in enumerate(t) if v == "Pacote"), -1)
check("setlist dentro da pasta", i_f >= 0 and i_s > i_f, f"pasta {i_f}, setlist {i_s}")
tap("Cruzeiro  (1)", exact=True, wait=1.5)
check("tocar na pasta recolhe", not any(v == "Pacote" for v in texts()))
tap("Cruzeiro  (1)", exact=True, wait=1.5)
check("tocar de novo abre", any(v == "Pacote" for v in texts()))
tap("Opções da pasta Cruzeiro", wait=1.5)
tap("Renomear pasta…", wait=2)
sh("input keyevent " + " ".join(["67"] * 12)); time.sleep(0.5)
type_text("Navio")
tap("OK", exact=True, wait=2)
check("renomear pasta", any(v == "Navio  (1)" for v in texts()))
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(6)
scroll_top()
t = texts()
check("pasta e setlist continuam depois de fechar o app", any(v == "Navio  (1)" for v in t) and any(v == "Pacote" for v in t))
tap("Pacote", exact=True, wait=3)
check("dentro do setlist: botão 'Pasta: Navio'", any(v == "Pasta: Navio" for v in texts()))
sh("input keyevent 4"); time.sleep(1.5)
scroll_top()
tap("Opções da pasta Navio", wait=1.5)
tap("Apagar pasta…", wait=1.5)
tap("Apagar pasta", exact=True, wait=2)
t = texts()
check("apagar pasta: setlist continua, sem pasta", not any(v.startswith("Navio") for v in t) and any(v == "Pacote" for v in t))

# ---------- Tocadas por período: seleção aparece ----------
sh(f'am start -n {PKG}/.MainActivity --es abrir "{P}"')
time.sleep(40)                       # aberta 30 s ou mais = tocada
sh("input keyevent 4"); time.sleep(3)
scroll_to("Tocadas por período")
tap("Ver", exact=True, wait=3)
long_tap("Perfect", wait=2)
r = dump()
boxes = [n for n in (r.iter("node") if r is not None else []) if n.get("checkable") == "true"]
checked = [n for n in boxes if n.get("checked") == "true"]
check("Tocadas: caixinha de seleção aparece marcada", len(boxes) >= 1 and len(checked) >= 1, f"{len(checked)}/{len(boxes)}")
check("Tocadas: barra mostra 1 selecionado", any("1 selecionado" in v for v in texts()))
sh("input keyevent 4"); time.sleep(1)
sh("input keyevent 4"); time.sleep(1)

# ---------- Índice: não recomeça do zero ----------
sh(f'mkdir -p "{A}/Outra"')
sh(f'cp "{P}" "{A}/Outra/Outra - Teste.pdf"')
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es fixar "{A}/Outra"'); time.sleep(10)   # 2ª pasta do Início
adb("logcat", "-c")
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(10)
logs = index_logs()
for l in logs:
    print("   |", l)
first = next((l for l in logs if "releitura" not in l), "")
check("reabrir o app: índice carrega do guardado (nenhuma pasta lida do zero)", " 0 lida(s) agora" in first, first)
# pasta some por um tempo (como cartão de memória que demora a montar) e volta
sh(f'mv "{A}/Outra" "{A}/.Outra-fora"')
adb("logcat", "-c")
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(10)
sh(f'mv "{A}/.Outra-fora" "{A}/Outra"')
adb("logcat", "-c")
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(10)
logs = index_logs()
for l in logs:
    print("   |", l)
first = next((l for l in logs if "releitura" not in l), "")
check("pasta que sumiu e voltou: não lê do zero", " 0 lida(s) agora" in first and "2 pasta(s)" in first, first)
sh(f'rm -rf "{A}/Outra"')
print("==== FIM NOVAS 6")
