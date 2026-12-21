"""Ordenar setlists e pastas do Início: livre, A–Z, Z–A, usados por último, adicionados; arrumar com ▲▼."""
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


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


_dump0 = dump


def dump():
    """Igual, mas fecha o aviso "… isn't responding" do emulador (toca em Wait) se aparecer."""
    for _ in range(3):
        r = _dump0()
        if r is None:
            return r
        if node(r, "isn't responding") is None:
            return r
        w = node(r, "Wait", exact=True)
        if w is None:
            return r
        x, y = center(w)
        sh(f"input tap {x} {y}"); time.sleep(2)
    return _dump0()


m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
W, H = int(m.group(1)), int(m.group(2))


def order_of(names):
    """Rola o Início até ver todos os nomes e devolve-os na ordem da tela (de cima para baixo, da esquerda para a direita)."""
    sh(f"input swipe {W // 2} {H // 3} {W // 2} {H - 100} 200"); time.sleep(0.6)
    sh(f"input swipe {W // 2} {H // 3} {W // 2} {H - 100} 200"); time.sleep(1)
    for _ in range(8):
        r = dump()
        pos = {}
        if r is not None:
            for n in r.iter("node"):
                v = (n.get("text") or "").strip()
                if v in names and v not in pos:
                    b = [int(z) for z in re.findall(r"\d+", n.get("bounds"))]
                    pos[v] = (b[1] // 40, b[0])
        if len(pos) == len(names):
            return sorted(names, key=lambda k: pos[k])
        sh(f"input swipe {W // 2} {H * 2 // 3} {W // 2} {H // 3} 400"); time.sleep(1)
    return [f"(só vi {sorted(pos)})"]


def sort_by(what, label):
    sh(f"input swipe {W // 2} {H // 3} {W // 2} {H - 100} 200"); time.sleep(0.6)
    sh(f"input swipe {W // 2} {H // 3} {W // 2} {H - 100} 200"); time.sleep(1)
    if not tap(f"Ordenar {what}", exact=True):
        # o botão está no título da seção: rola até ele
        for _ in range(6):
            sh(f"input swipe {W // 2} {H * 2 // 3} {W // 2} {H // 3} 400"); time.sleep(1)
            if tap(f"Ordenar {what}", exact=True):
                break
    return tap(label, exact=True)


def home():
    tap("Início", exact=True, wait=2.5)


print("==== ORDEM")
time.sleep(10)
F = ["OrdemMeio", "OrdemZeta", "OrdemAlfa"]
for f in F:
    sh(f'mkdir -p "{A}/{f}"; cp "{P}" "{A}/{f}/x.pdf"')
fix = "|".join(f"{A}/{f}" for f in F)
sets = "§".join(f"Ordem {k}|{P}" for k in ["B", "C", "A"])
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{fix}" --es setlistCom "{sets}"')
time.sleep(7)

S = ["Ordem A", "Ordem B", "Ordem C"]
o = order_of(S)
check("setlists: ordem livre = ordem em que foram criados", o == ["Ordem B", "Ordem C", "Ordem A"], str(o))
sort_by("Setlists", "Nome (A–Z)")
o = order_of(S)
check("setlists: A–Z", o == ["Ordem A", "Ordem B", "Ordem C"], str(o))
sort_by("Setlists", "Nome (Z–A)")
o = order_of(S)
check("setlists: Z–A", o == ["Ordem C", "Ordem B", "Ordem A"], str(o))
sort_by("Setlists", "Adicionados por último")
o = order_of(S)
check("setlists: adicionados por último", o == ["Ordem A", "Ordem C", "Ordem B"], str(o))
sort_by("Setlists", "Adicionados primeiro")
o = order_of(S)
check("setlists: adicionados primeiro", o == ["Ordem B", "Ordem C", "Ordem A"], str(o))
order_of(S)
tap("Ordem A", exact=True, wait=2.5)
home()
order_of(S)
tap("Ordem C", exact=True, wait=2.5)
home()
sort_by("Setlists", "Usados por último")
o = order_of(S)
check("setlists: usados por último", o == ["Ordem C", "Ordem A", "Ordem B"], str(o))
sort_by("Setlists", "Ordem livre (você arruma)")
tap("Ordenar Setlists", exact=True)
tap("Arrumar a ordem livre…")
t = texts()
check("arrumar: lista os setlists", all(any(s in v for v in t) for s in S), str([v for v in t if "Ordem" in v][:8]))
tap("Subir Ordem A", exact=True)
tap("OK", exact=True)
o = order_of(S)
check("setlists: ordem livre arrumada com ▲", o == ["Ordem B", "Ordem A", "Ordem C"], str(o))

# Pastas do Início
o = order_of(F)
check("pastas: ordem livre = ordem em que foram postas", o == ["OrdemMeio", "OrdemZeta", "OrdemAlfa"], str(o))
sort_by("Pastas", "Nome (A–Z)")
o = order_of(F)
check("pastas: A–Z", o == ["OrdemAlfa", "OrdemMeio", "OrdemZeta"], str(o))
sort_by("Pastas", "Nome (Z–A)")
o = order_of(F)
check("pastas: Z–A", o == ["OrdemZeta", "OrdemMeio", "OrdemAlfa"], str(o))
order_of(F)
tap("OrdemZeta", exact=True, wait=2.5)
home()
order_of(F)
tap("OrdemAlfa", exact=True, wait=2.5)
home()
sort_by("Pastas", "Usados por último")
o = order_of(F)
check("pastas: usadas por último", o == ["OrdemAlfa", "OrdemZeta", "OrdemMeio"], str(o))
tap("Ordenar Pastas", exact=True)
tap("Arrumar a ordem livre…")
tap("Descer OrdemAlfa", exact=True)
tap("OK", exact=True)
o = order_of(F)
check("pastas: ordem livre arrumada com ▼", o == ["OrdemZeta", "OrdemAlfa", "OrdemMeio"], str(o))

# Continua igual depois de fechar e abrir o app (sem limpar)
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity")
time.sleep(6)
o1, o2 = order_of(S), order_of(F)
check("a ordem fica guardada ao reabrir o app", o1 == ["Ordem B", "Ordem A", "Ordem C"] and o2 == ["OrdemZeta", "OrdemAlfa", "OrdemMeio"], f"{o1} {o2}")
sort_by("Setlists", "Ordem livre (você arruma)")
sort_by("Pastas", "Ordem livre (você arruma)")
for f in F:
    sh(f'rm -rf "{A}/{f}"')
print("==== FIM ORDEM")
