"""Salvar PDF: a última pasta usada vem marcada da próxima vez (Salvar páginas e Juntar em um PDF)."""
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


def radio_line(t, word):
    return next((v for v in t if v.startswith(word)), "")


DOCS = "/sdcard/Documents/Estante"
IMG = f"{A}/UltimaImgs"

print("==== ULTIMA PASTA")
time.sleep(10)
m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
W, H = int(m.group(1)), int(m.group(2))

# Imagens de um "songbook" digitalizado
from PIL import Image, ImageDraw
import os
os.makedirs("out/ult", exist_ok=True)
sh(f'rm -rf "{IMG}"; mkdir -p "{IMG}"; rm -f "{DOCS}"/UltimaImgs*.pdf "{DOCS}"/UltimaA*.pdf')
for i in range(1, 4):
    im = Image.new("L", (800, 1100), 255)
    d = ImageDraw.Draw(im)
    for k in range(10):
        d.line([(40, 80 + k * 90), (760, 80 + k * 90)], fill=0, width=3)
    d.text((60, 20), f"pagina {i}", fill=0)
    im.save(f"out/ult/{i}.png")
    adb("push", f"out/ult/{i}.png", f"{IMG}/{i:02d}.png")

sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}" --es abrir "{IMG}/01.png"')
time.sleep(7)


def open_save():
    for _ in range(3):
        if node(dump(), "Salvar páginas como PDF") is not None:
            return True
        if node(dump(), "Salvar PDF", exact=True) is None:
            sh(f"input tap {W // 2} {H // 2}"); time.sleep(1.5)
        tap("Salvar PDF", exact=True)
    return node(dump(), "Salvar páginas como PDF") is not None


# 1) Salvar páginas: primeira vez, sem "último usado"; escolhe Documentos/Estante
ok = open_save()
t = texts()
check("Salvar páginas abre", ok, str(t[:6]))
check("primeira vez: nenhuma opção marcada como último usado", not any("último usado" in v.lower() for v in t), str([v for v in t if "Pasta" in v or "Documentos" in v]))
tap("Documentos/Estante")
tap("Salvar PDF", exact=True, wait=6)
t = texts()
check("PDF salvo (pergunta se quer abrir)", any("Quer abrir agora" in v for v in t), str(t[:5]))
tap("Agora não", exact=True)
n1 = sh(f'ls "{DOCS}" | grep -c UltimaImgs').strip()
check("primeiro PDF foi para Documentos/Estante", n1 == "1", n1)

# 2) Segunda vez: Documentos/Estante já vem marcada; salvar sem mexer vai para lá
ok = open_save()
t = texts()
line = radio_line(t, "Documentos/Estante")
check("segunda vez: Documentos/Estante vem como último usado", "(último usado)" in line, line or str(t[:10]))
tap("Salvar PDF", exact=True, wait=6)
tap("Agora não", exact=True)
n2 = sh(f'ls "{DOCS}" | grep -c UltimaImgs').strip()
mesma = sh(f'ls "{IMG}" | grep -c pdf').strip()
check("sem mexer, o segundo PDF também foi para Documentos/Estante", n2 == "2" and mesma == "0", f"Documentos: {n2}, pasta das imagens: {mesma}")

# 3) Escolher a pasta das imagens: na próxima ela vem marcada
open_save()
tap("Mesma pasta das imagens")
tap("Salvar PDF", exact=True, wait=6)
tap("Agora não", exact=True)
open_save()
t = texts()
line = radio_line(t, "Mesma pasta das imagens")
check("trocou: agora a pasta das imagens vem como último usado", "(último usado)" in line, line or str(t[:10]))
sh("input keyevent 4"); time.sleep(1)

# 4) Juntar em um PDF usa a mesma memória: a pasta das imagens não está na lista dele, então aparece em cima
C = f"{A}/Casamentos"
sh(f'mkdir -p "{C}"; cp "{IMG}/01.png" "{C}/0 UltimaA - Teste.png"; cp "{IMG}/02.png" "{C}/0 UltimaB - Teste.png"')
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es pasta "{C}"')
time.sleep(6)
tap("Ver em lista")
n = node(dump(), "UltimaA")
if n is not None:
    x, y = center(n); sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(2)
tap("UltimaB")
tap("Opções")
for _ in range(6):
    if node(dump(), "Juntar em um PDF") is not None:
        break
    sh(f"input swipe {W // 2} {H * 2 // 3} {W // 2} {H // 3} 400"); time.sleep(1)
tap("Juntar em um PDF")
t = texts()
line = radio_line(t, "Último local usado")
check("Juntar: mostra o último local usado em cima", "UltimaImgs" in line, line or str(t[:12]))
tap("Criar PDF", wait=8)
tap("Agora não", exact=True)
made = sh(f'ls "{IMG}" | grep -c "Casamentos"').strip()
check("Juntar: sem mexer, salvou no último local usado", made == "1", made)

sh(f'rm -rf "{IMG}"; rm -f "{C}"/"0 UltimaA"* "{C}"/"0 UltimaB"* "{DOCS}"/UltimaImgs*.pdf')
print("==== FIM ULTIMA PASTA")
