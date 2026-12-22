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


def to_top():
    for _ in range(10):
        sh(f"input swipe {W // 2} {H // 5} {W // 2} {H * 4 // 5} 120"); time.sleep(0.4)
    time.sleep(1)


def step_down():
    sh(f"input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 600"); time.sleep(1)


def order_of(names, steps=30):
    """Desce o Início do começo ao fim, anotando os nomes na ordem em que aparecem."""
    to_top()
    seen = []
    for _ in range(steps):
        r = dump()
        vis = []
        if r is not None:
            for n in r.iter("node"):
                v = (n.get("text") or "").strip()
                if v in names:
                    b = [int(z) for z in re.findall(r"\d+", n.get("bounds"))]
                    vis.append(((b[1] // 40, b[0]), v))
        for _, v in sorted(vis):
            if v not in seen:
                seen.append(v)
        if len(seen) == len(names):
            return seen
        step_down()
    return [f"(só vi {seen})"]


def find_down(text, exact=True, steps=30):
    """Do começo do Início, desce até achar."""
    to_top()
    for _ in range(steps):
        if node(dump(), text, exact) is not None:
            return True
        step_down()
    return False


def sort_by(what, label):
    if find_down(f"Ordenar {what}"):
        tap(f"Ordenar {what}", exact=True)
    return tap(label, exact=True)


def open_in_home(name):
    if find_down(name):
        tap(name, exact=True, wait=2.5)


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
open_in_home("Ordem A")
home()
open_in_home("Ordem C")
home()
sort_by("Setlists", "Usados por último")
o = order_of(S)
check("setlists: usados por último", o == ["Ordem C", "Ordem A", "Ordem B"], str(o))
sort_by("Setlists", "Arrumar a ordem livre…")
t = texts()
check("arrumar: lista os setlists na ordem atual", any(v == "1. Ordem C" for v in t) and any(v == "2. Ordem A" for v in t), str([v for v in t if "Ordem" in v][:8]))
tap("Subir Ordem A", exact=True)
tap("OK", exact=True)
o = order_of(S)
check("setlists: ordem livre arrumada com ▲", o == ["Ordem A", "Ordem C", "Ordem B"], str(o))

# Pastas do Início
o = order_of(F)
check("pastas: ordem livre = ordem em que foram postas", o == ["OrdemMeio", "OrdemZeta", "OrdemAlfa"], str(o))
sort_by("Pastas", "Nome (A–Z)")
o = order_of(F)
check("pastas: A–Z", o == ["OrdemAlfa", "OrdemMeio", "OrdemZeta"], str(o))
sort_by("Pastas", "Nome (Z–A)")
o = order_of(F)
check("pastas: Z–A", o == ["OrdemZeta", "OrdemMeio", "OrdemAlfa"], str(o))
open_in_home("OrdemZeta")
home()
open_in_home("OrdemAlfa")
home()
sort_by("Pastas", "Usados por último")
o = order_of(F)
check("pastas: usadas por último", o == ["OrdemAlfa", "OrdemZeta", "OrdemMeio"], str(o))
sort_by("Pastas", "Arrumar a ordem livre…")
tap("Descer OrdemAlfa", exact=True)
tap("OK", exact=True)
o = order_of(F)
check("pastas: ordem livre arrumada com ▼", o == ["OrdemZeta", "OrdemAlfa", "OrdemMeio"], str(o))

# Continua igual depois de fechar e abrir o app (sem limpar)
sh(f"am force-stop {PKG}")
sh(f"am start -n {PKG}/.MainActivity")
time.sleep(6)
o1, o2 = order_of(S), order_of(F)
check("a ordem fica guardada ao reabrir o app", o1 == ["Ordem A", "Ordem C", "Ordem B"] and o2 == ["OrdemZeta", "OrdemAlfa", "OrdemMeio"], f"{o1} {o2}")
sort_by("Setlists", "Ordem livre (você arruma)")
sort_by("Pastas", "Ordem livre (você arruma)")

# Dentro de uma pasta do aparelho
D = f"{A}/OrdemArq"
sh(f'rm -rf "{D}"; mkdir -p "{D}"')
for nm, ts in (("Arq A", "202001011200"), ("Arq C", "202101011200"), ("Arq B", "202201011200")):
    sh(f'cp "{P}" "{D}/{nm}.pdf"; touch -t {ts} "{D}/{nm}.pdf"')
X = ["Arq A", "Arq B", "Arq C"]


def folder_order():
    r = dump()
    pos = {}
    if r is not None:
        for n in r.iter("node"):
            v = (n.get("text") or "").strip()
            if v in X and v not in pos:
                b = [int(z) for z in re.findall(r"\d+", n.get("bounds"))]
                pos[v] = (b[1] // 40, b[0])
    return sorted(pos, key=lambda k: pos[k]) if len(pos) == len(X) else [f"(só vi {sorted(pos)})"]


def open_dir():
    sh(f"am force-stop {PKG}")
    sh(f'am start -n {PKG}/.MainActivity --es pasta "{D}"')
    time.sleep(6)


def file_sort(label):
    tap("Ordenar esta pasta", exact=True)
    return tap(label, exact=True)


open_dir()
o = folder_order()
check("pasta: padrão A–Z", o == ["Arq A", "Arq B", "Arq C"], str(o))
file_sort("Nome (Z–A)")
o = folder_order()
check("pasta: Z–A", o == ["Arq C", "Arq B", "Arq A"], str(o))
file_sort("Mais novos primeiro (data do arquivo)")
o = folder_order()
check("pasta: mais novos primeiro", o == ["Arq B", "Arq C", "Arq A"], str(o))
file_sort("Mais antigos primeiro (data do arquivo)")
o = folder_order()
check("pasta: mais antigos primeiro", o == ["Arq A", "Arq C", "Arq B"], str(o))
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es abrir "{D}/Arq C.pdf"')
time.sleep(6)
open_dir()
file_sort("Abertos por último")
o = folder_order()
check("pasta: abertos por último", o == ["Arq C", "Arq A", "Arq B"], str(o))
tap("Ordenar esta pasta", exact=True)
tap("Arrumar esta pasta…")
t = texts()
check("pasta: arrumar mostra os arquivos na ordem atual", any(v == "1. Arq C" for v in t) and any(v == "3. Arq B" for v in t), str([v for v in t if "Arq" in v][:6]))
tap("Subir Arq B", exact=True)
tap("OK", exact=True)
o = folder_order()
check("pasta: ordem livre arrumada", o == ["Arq C", "Arq B", "Arq A"], str(o))
open_dir()
o = folder_order()
check("pasta: ordem livre guardada ao reabrir", o == ["Arq C", "Arq B", "Arq A"], str(o))
file_sort("Nome (A–Z)")
o = folder_order()
check("pasta: volta para A–Z", o == ["Arq A", "Arq B", "Arq C"], str(o))
sh(f'rm -rf "{D}"')

for f in F:
    sh(f'rm -rf "{A}/{f}"')
print("==== FIM ORDEM")
