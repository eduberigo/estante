"""Unificar cópias: não perde o progresso ao sair do app (nem se o Android fechar o app)."""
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
PN = "Perfect - Ed Sheeran - X - pop - G - 95.pdf"
GN = "Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"


def unify_logs():
    out = adb("logcat", "-d", "-s", "Estante:I", timeout=30)
    return [l.split("Estante :", 1)[-1].strip() for l in out.splitlines() if "unificar:" in l]


def chip_checked(prefix):
    r = dump()
    if r is None:
        return False
    for n in r.iter("node"):
        if n.get("checked") == "true" or n.get("selected") == "true":
            if any((c.get("text") or "").startswith(prefix) for c in n.iter("node")):
                return True
    return False


print("==== UNIFICAR SEM PERDER")
for d in ("Dup1", "Dup2"):
    sh(f'mkdir -p "{A}/{d}"; cp "{C}/{PN}" "{A}/{d}/"; cp "{C}/{GN}" "{A}/{d}/"')
sh(f"rm -f /data/data/{PKG}/files/unificar.json 2>/dev/null")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}"')
time.sleep(8)
adb("logcat", "-c")
menu("Unificar cópias")
time.sleep(10)
t = texts()
und = next((v for v in t if v.startswith("A decidir (")), "")
check("acha as cópias", und != "" and und != "A decidir (0)", und)
for l in unify_logs():
    print("   |", l)
tap("Dup1", wait=1.5)               # escolhe a cópia de Dup1 como principal da 1ª música
t = texts()
dec = next((v for v in t if v.startswith("Decididas (")), "")
check("decidir uma música", dec == "Decididas (1)", dec)
tap("Decididas (", wait=1.5)
check("aba Decididas aberta", chip_checked("Decididas ("))

# sai do app e volta (sem o Android fechar o app)
sh("input keyevent 3"); time.sleep(3)
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(1.2)
t = texts()
check("voltar ao app: a lista aparece na hora (não procura do zero)",
      any(v == "Unificar cópias" for v in t) and not any(v.startswith("Procurando cópias") for v in t) and any(v.startswith("Decididas (1)") for v in t),
      str([v for v in t if "Procurando" in v or v.startswith("Decididas")][:3]))
time.sleep(4)

def after_restart(label):
    t = texts()
    check(f"[{label}] reabre direto em Unificar cópias", any(v == "Unificar cópias" for v in t), str(t[:6]))
    check(f"[{label}] decisão continua guardada", any(v.startswith("Decididas (1)") for v in t))
    check(f"[{label}] continua na aba Decididas", chip_checked("Decididas ("))
    logs = unify_logs()
    for l in logs:
        print("   |", l)
    check(f"[{label}] conteúdo não é comparado de novo", any(" 0 comparação(ões) nova(s)" in l for l in logs), logs[-1] if logs else "")


# 1) app fechado à força (sem aviso ao app), aberto de novo pelo ícone
adb("logcat", "-c")
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(10)
after_restart("fechado à força")

# 2) o Android fecha o app em segundo plano por falta de memória (processo morto, tarefa continua)
sh("input keyevent 3"); time.sleep(3)
sh(f"am kill {PKG}"); time.sleep(1)
killed = not sh(f"pidof {PKG}").strip()
check("app fechado pelo sistema", killed)
adb("logcat", "-c")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(10)
after_restart("fechado pelo sistema")

# saindo pela seta/Voltar, a próxima abertura volta ao Início
sh("input keyevent 4"); time.sleep(2)
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(6)
t = texts()
check("depois de sair da tela, o app abre no Início", not any(v == "Unificar cópias" for v in t) and any(v.startswith("Setlists") or v.startswith("Favoritos") for v in t))
for d in ("Dup1", "Dup2"):
    sh(f'rm -rf "{A}/{d}"')
print("==== FIM UNIFICAR SEM PERDER")
