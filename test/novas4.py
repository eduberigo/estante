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


print("==== TOCADAS POR PERIODO")
P = f"{C}/Perfect - Ed Sheeran - X - pop - G - 95.pdf"
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}" --es abrir "{P}"')
time.sleep(40)                       # aberta 30 s ou mais = tocada
print("   leitor:", texts()[:8], sh("dumpsys window | grep -m1 mCurrentFocus").strip())
sh("input keyevent 4"); time.sleep(3)
print("   depois do voltar:", texts()[:12], sh("dumpsys window | grep -m1 mCurrentFocus").strip())
scroll_to("Tocadas por período")
t = texts()
check("Início mostra Tocadas por período", any(v.startswith("Tocadas por período") for v in t) and any("1 música(s)" in v for v in t), str([v for v in t if "música(s)" in v][:2]))
tap("Ver", exact=True, wait=3)
t = texts()
check("tela Tocadas mostra a música com 1×", any(v == "1×" for v in t) and any(v.startswith("Perfect") for v in t))
tap("+ Novo cruzeiro", wait=2)
t = texts()
check("criar cruzeiro (7 dias a partir de hoje)", any("Novo cruzeiro" in v for v in t) and any(v.startswith("Termina em") for v in t))
tap("Salvar", exact=True, wait=2)
t = texts()
check("cruzeiro criado e escolhido", any(v.startswith("Cruzeiro ") for v in t) and any(v == "1×" for v in t))
# reabrir a mesma música logo em seguida não conta duas vezes
sh(f'am start -n {PKG}/.MainActivity --es abrir "{P}"')
time.sleep(40)
sh("input keyevent 4"); time.sleep(3)
scroll_to("Tocadas por período")
tap("Ver", exact=True, wait=3)
t = texts()
check("reabrir em menos de 30 min conta como a mesma vez", any(v == "1×" for v in t) and not any(v == "2×" for v in t))
# marca nas listas
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{C}"')
time.sleep(4)
tap("Ver em lista")
t = texts()
check("lista mostra ▶ 1× na música tocada", any(v == "▶ 1×" for v in t))
print("==== FIM TOCADAS")
