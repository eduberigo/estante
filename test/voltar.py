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


def toggle(item):
    """Liga/desliga uma opção do ⋮ e fecha o menu (ele fica aberto depois de um liga/desliga)."""
    menu(item)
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
ok = opened = 0
for i in range(10):
    if not open_reader():
        continue
    opened += 1
    tap("Voltar (leitor)", wait=2.0)
    if at_home():
        ok += 1
check("leitor abriu nas 10 vezes", opened == 10, f"{opened}/10")
check("botão Voltar: fecha no 1º toque", ok == opened and opened > 0, f"{ok}/{opened}")
t = log_texts()
check("registro mostra o botão do leitor", any("botão voltar do leitor" in v for v in t))

# Voltar do sistema (o mesmo sinal que o One Hand Operation+ manda)
ok = opened = 0
for i in range(10):
    if not open_reader():
        continue
    opened += 1
    sh("input keyevent 4"); time.sleep(2)
    if at_home():
        ok += 1
check("comando Voltar do sistema fecha o leitor", ok == opened and opened > 0, f"{ok}/{opened}")

# Aparece no registro
t = log_texts()
check("registro mostra VOLTAR", any("VOLTAR (gesto ou botão)" in v for v in t))
check("registro mostra que fechou o leitor", any("fecha o leitor" in v for v in t))
for v in t[2:10]:
    print("   |", v)

# Desligar o botão
toggle("Botão Voltar no leitor")
sh(f'am start -n {PKG}/.MainActivity --es abrir "{P}"'); time.sleep(5)
r = dump()
check("com a opção desligada, o botão some", node(r, "Mais") is None and node(r, "Voltar (leitor)") is None)
sh("input keyevent 4"); time.sleep(2)
check("…e o Voltar do sistema continua funcionando", at_home())
toggle("Botão Voltar no leitor")
check("religado, o botão volta", open_reader())
sh("input keyevent 4"); time.sleep(2)


# Gesto de borda do Android (navegação por gestos), com e sem tela cheia
def gestures(label):
    once = twice = never = 0
    for i in range(8):
        if not open_reader():
            print("   (leitor não abriu)")
            continue
        y = H // 2
        sh(f"input swipe 1 {y} {W // 4} {y} 250"); time.sleep(2)
        if at_home():
            once += 1
            continue
        sh(f"input swipe 1 {y} {W // 4} {y} 250"); time.sleep(2)
        if at_home():
            twice += 1
            continue
        never += 1
        sh("input keyevent 4"); time.sleep(2)
        if not at_home():
            sh(f'am start -n {PKG}/.MainActivity'); time.sleep(3)
    print(f"   gesto de borda ({label}): 1º gesto {once}/8, só no 2º {twice}/8, não voltou {never}/8")
    return once, twice, never


nav_before = sh("cmd overlay list | grep navbar")
sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
time.sleep(4)
print("   navegação:", sh("settings get secure navigation_mode").strip(), "(2 = gestos)")
g1 = gestures("tela cheia ligada")
toggle("Leitor em tela cheia")
g2 = gestures("tela cheia desligada")
toggle("Leitor em tela cheia")
t = log_texts()
for v in t[2:12]:
    print("   |", v)
sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton")
time.sleep(3)
print("==== FIM VOLTAR")
