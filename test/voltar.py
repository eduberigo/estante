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


def menu(item):
    tap("Mais")
    for _ in range(5):
        r = dump()
        n = node(r, item)
        if n is not None:
            b = [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
            if b[3] - b[1] > 10:
                return tap(item)
        a = node(r, "Atualizar", exact=True) or node(r, "Lixeira…", exact=True)
        if a is None:
            break
        x, y = center(a)
        sh(f"input swipe {x} {y} {x} {max(5, y - 300)} 300"); time.sleep(1)
    print(f"   (menu: não achei '{item}')")
    return False


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


def in_reader(r=None):
    t = texts(r)
    return not any(v == "Mais" for v in t) and not any("Início" == v for v in t)


def open_reader():
    sh(f'am start -n {PKG}/.MainActivity --es abrir "{P}"')
    time.sleep(5)


m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
W, H = int(m.group(1)), int(m.group(2))

print("==== VOLTAR NO LEITOR")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}/Casamentos" --es abrir "{P}"')
time.sleep(7)
r = dump()
check("leitor aberto mostra o botão Voltar", node(r, "Voltar (leitor)") is not None)
b = node(r, "Voltar (leitor)")
if b is not None:
    bb = [int(v) for v in re.findall(r"\d+", b.get("bounds"))]
    check("botão no canto de cima à esquerda", bb[0] < W * 0.1 and bb[1] < H * 0.1, str(bb))
tap("Voltar (leitor)", wait=2.5)
r = dump()
check("botão Voltar fecha o leitor no 1º toque", node(r, "Mais") is not None and node(r, "Voltar (leitor)") is None)

# 10 vezes seguidas, para ver se falha alguma
ok = 0
for i in range(10):
    open_reader()
    tap("Voltar (leitor)", wait=2.0)
    r = dump()
    if node(r, "Mais") is not None and node(r, "Voltar (leitor)") is None:
        ok += 1
check("botão Voltar: 10 de 10 no 1º toque", ok == 10, f"{ok}/10")

# Voltar do sistema (o mesmo sinal que o One Hand Operation+ manda)
ok = 0
for i in range(10):
    open_reader()
    sh("input keyevent 4"); time.sleep(2)
    r = dump()
    if node(r, "Mais") is not None and node(r, "Voltar (leitor)") is None:
        ok += 1
check("comando Voltar do sistema: 10 de 10", ok == 10, f"{ok}/10")

# Aparece no registro
menu("Testar pedal e gestos")
t = texts()
check("registro mostra VOLTAR", any("VOLTAR (gesto ou botão)" in v for v in t))
check("registro mostra que fechou o leitor", any("fecha o leitor" in v for v in t))
check("registro mostra o botão do leitor", any("botão voltar do leitor" in v for v in t))
check("registro mostra foco da janela", any("foco" in v for v in t))
for v in t[:12]:
    print("   |", v)
tap("Fechar", exact=True)

# Desligar o botão
menu("Botão Voltar no leitor")
open_reader()
r = dump()
check("com a opção desligada, o botão some", node(r, "Voltar (leitor)") is None)
sh("input keyevent 4"); time.sleep(2)
menu("Botão Voltar no leitor")
open_reader()
check("religado, o botão volta", node(dump(), "Voltar (leitor)") is not None)
sh("input keyevent 4"); time.sleep(2)


# Gesto de borda do Android (navegação por gestos), com e sem tela cheia
def gestures(label):
    once = twice = never = 0
    for i in range(8):
        open_reader()
        y = H // 2
        sh(f"input swipe 1 {y} {W // 4} {y} 250"); time.sleep(2)
        if node(dump(), "Mais") is not None:
            once += 1
            continue
        sh(f"input swipe 1 {y} {W // 4} {y} 250"); time.sleep(2)
        if node(dump(), "Mais") is not None:
            twice += 1
            continue
        never += 1
        sh("input keyevent 4"); time.sleep(2)
    print(f"   gesto de borda ({label}): 1º gesto {once}/8, só no 2º {twice}/8, não voltou {never}/8")
    return once, twice, never


nav_before = sh("cmd overlay list | grep navbar")
sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
time.sleep(4)
print("   navegação:", sh("settings get secure navigation_mode").strip(), "(2 = gestos)")
g1 = gestures("tela cheia ligada")
menu("Leitor em tela cheia")
g2 = gestures("tela cheia desligada")
menu("Leitor em tela cheia")
check("gesto de borda do Android volta (tela cheia ligada)", g1[2] == 0, f"1º gesto {g1[0]}/8")
check("gesto de borda do Android volta (tela cheia desligada)", g2[2] == 0, f"1º gesto {g2[0]}/8")
sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton")
time.sleep(3)
print("==== FIM VOLTAR")
