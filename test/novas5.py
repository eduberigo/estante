"""Desfazer (apagar, copiar) e Lixeira (restaurar, apagar de vez)."""
import re, subprocess, time
import xml.etree.ElementTree as ET

PKG = "com.eduberigo.estante"
A = "/sdcard/Partituras"
C = f"{A}/Casamentos"
G = "Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"


def adb(*a, timeout=60):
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


def texts():
    r = dump()
    out = []
    if r is None:
        return out
    for n in r.iter("node"):
        for k in ("text", "content-desc"):
            v = (n.get(k) or "").strip()
            if v:
                out.append(v)
    return out


def tap(want, exact=False, long=False, wait=2.0):
    r = dump()
    n = None
    if r is not None:
        for x in r.iter("node"):
            for k in ("text", "content-desc"):
                v = (x.get(k) or "").strip()
                if (v == want) if exact else (want in v):
                    n = x
                    break
            if n is not None:
                break
    if n is None:
        print(f"   (não achei '{want}')", flush=True)
        return False
    b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    sh(f"input swipe {x} {y} {x} {y} 900" if long else f"input swipe {x} {y} {x + 3} {y + 2} 110")
    time.sleep(wait)
    return True


def scroll_to(text, tries=8):
    """Rola o Início até o texto aparecer."""
    m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
    W, H = int(m.group(1)), int(m.group(2))
    for _ in range(tries):
        if any(v.startswith(text) for v in texts()):
            return True
        sh(f"input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 400"); time.sleep(1.2)
    return False


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


def ls():
    return sh(f'ls "{C}"')


def node_find(r, pred):
    if r is None:
        return None
    for n in r.iter("node"):
        if pred(n):
            return n
    return None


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
        n = node_find(r, lambda x: (x.get("text") or "").strip() == item)
        if n is not None:
            b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
            if b[3] - b[1] > 10:
                return tap(item, exact=True)
        a = node_find(r, lambda x: (x.get("text") or "").strip() in ("Lixeira…", "Backup…", "Atualizar"))
        if a is None:
            break
        b = [int(v) for v in re.findall(r"\d+", a.get("bounds"))]
        x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
        sh(f"input swipe {x} {y} {x} {max(5, y - 300)} 300"); time.sleep(1)
    print(f"   (menu: não achei '{item}')")
    return False


print("==== UNIFICAR COPIAS")
B = f"{A}/Boas"
PN = "Perfect - Ed Sheeran - X - pop - G - 95.pdf"
GN = "Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"
sh(f'mkdir -p "{B}"; cp "{C}/{PN}" "{B}/"; cp "{C}/{GN}" "{B}/"; echo "% versao diferente" >> "{B}/{GN}"')
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}" --es pasta "{B}"')
time.sleep(8)
tap("Ver em lista")
# 4 estrelas na cópia de Boas
r = dump()
row = node_find(r, lambda x: x.get("clickable") == "true" and any((c.get("text") or "") == "Perfect - Ed Sheeran - X - pop - G - 95" for c in x.iter("node")))
star = node_find(row, lambda x: x.get("content-desc") == "4 estrelas") if row is not None else None
if star is not None:
    b = [int(v) for v in re.findall(r"\d+", star.get("bounds"))]
    sh(f"input swipe {(b[0]+b[2])//2} {(b[1]+b[3])//2} {(b[0]+b[2])//2+3} {(b[1]+b[3])//2+2} 110"); time.sleep(1.5)
else:
    print("   (não achei a estrela da Perfect)")
menu("Unificar cópias…")
time.sleep(8)
t = texts()
check("acha as cópias e separa as diferentes", any(v.startswith("A decidir (1)") for v in t) and any(v.startswith("Versões diferentes (1)") for v in t), str([v for v in t if "(" in v and ")" in v][:6]))
tap("Escolher pela pasta principal")
tap("Casamentos", wait=2)
t = texts()
check("escolher pela pasta principal decide", any(v.startswith("Decididas (1)") for v in t))
tap("Unificar as decididas", wait=2)
tap("Unificar", exact=True, wait=5)
t = texts()
check("relatório: unificada e pasta virou setlist", any("Unificadas: 1" in v for v in t) and any("Boas" in v for v in t), str([v for v in t if "Unificadas" in v or "Setlists" in v][:3]))
tap("OK", exact=True)
sh("input keyevent 4"); time.sleep(1.5)   # sai da tela Unificar (senão o app reabre nela)
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{C}"')
time.sleep(5)
tap("Ver em lista")
r = dump()
row = node_find(r, lambda x: x.get("clickable") == "true" and any((c.get("text") or "") == "Perfect - Ed Sheeran - X - pop - G - 95" for c in x.iter("node")))
full = sum(1 for c in row.iter("node") if (c.get("text") or "") == "★") if row is not None else -1
if full != 4:
    print("   linha da Perfect:", [(c.get("text") or c.get("content-desc") or "") for c in row.iter("node")] if row is not None else None)
check("estrelas foram para a principal", full == 4, f"{full} estrelas cheias na linha da Perfect")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{B}"')
time.sleep(5)
t = texts()
check("cópia saiu do app (versão diferente fica)", not any(v.startswith("Perfect") for v in t) and any(v.startswith("Garota") for v in t) and any("fora do app" in v for v in t))
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity')
time.sleep(5)
scroll_to("Boas")
tap("Boas", exact=True, wait=3)
t = texts()
check("setlist Boas aponta a principal (Casamentos) e mantém a versão diferente", any(v.startswith("Perfect") for v in t) and any(v.startswith("Garota") for v in t) and any("Casamentos" in v for v in t), str([v for v in t if v[:2] in ("1.", "2.")][:3]))
# 2ª rodada: mais uma cópia em Boas → o setlist "Boas" é atualizado (não cria outro)
T1 = "Tom Jobim pag 1.png"
sh(f'cp "{C}/{T1}" "{B}/"')
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity')
time.sleep(6)
menu("Unificar cópias…")
time.sleep(8)
tap("Escolher pela pasta principal")
tap("Casamentos", wait=2)
tap("Unificar as decididas", wait=2)
tap("Unificar", exact=True, wait=5)
t = texts()
check("2ª rodada atualiza o setlist Boas", any("Boas (atualizado)" in v for v in t) and not any("Boas (pasta" in v for v in t), str([v for v in t if "Setlists" in v][:2]))
tap("OK", exact=True)
sh("input keyevent 4"); time.sleep(1.5)   # sai da tela Unificar (senão o app reabre nela)
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity')
time.sleep(5)
scroll_to("Boas")
t = texts()
check("só um setlist Boas", sum(1 for v in t if v.startswith("Boas")) == 1, str([v for v in t if v.startswith("Boas")]))
tap("Boas", exact=True, wait=3)
t = texts()
check("setlist Boas com a nova música apontando a principal", any(v.startswith("Tom Jobim pag 1") for v in t) and sum(1 for v in t if v[:2] in ("1.", "2.", "3.") and "Casamentos" in v) == 2, str([v for v in t if v[:2] in ("1.", "2.", "3.")]))
print("==== FIM UNIFICAR")
