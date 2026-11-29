"""Início compacto/organizável, Recentes, botão Início, setlist para outro aparelho e anotações de outros apps."""
import io, re, subprocess, time, zipfile
import xml.etree.ElementTree as ET

PKG = "com.eduberigo.estante"
A = "/sdcard/Partituras"
C = f"{A}/Casamentos"
P1 = f"{C}/Perfect - Ed Sheeran - X - pop - G - 95.pdf"
P2 = f"{C}/Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"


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


def bounds(n):
    return [int(v) for v in re.findall(r"\d+", n.get("bounds"))]


def tap(want, exact=False, long=False, wait=2.0):
    n = node(dump(), want, exact)
    if n is None:
        print(f"   (não achei '{want}')", flush=True)
        return False
    b = bounds(n)
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    sh(f"input swipe {x} {y} {x} {y} 900" if long else f"input swipe {x} {y} {x + 3} {y + 2} 110")
    time.sleep(wait)
    return True


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


def start(extra="", limpar=True):
    sh(f"am force-stop {PKG}")
    sh(f'am start -n {PKG}/.MainActivity {"--ez limpar true" if limpar else ""} --es fixar "{C}" {extra}')
    time.sleep(6)


m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
W, H = int(m.group(1)), int(m.group(2))
dens = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160.0

print("==== NOVAS 2")

# ---------- Início ----------
start(f'--es setlistCom "Pacote|{P1}|{P2}"')
t = texts()
order = [k for k in ["Favoritos", "Setlists", "Setlists automáticos", "Recentes", "Classificação"]
         if any(v == k or v.startswith(k + "  (") for v in t)]
idx = []
for k in order:
    idx.append(next(i for i, v in enumerate(t) if v == k or v.startswith(k + "  (")))
check("ordem do Início: Favoritos, Setlists, Automáticos, Recentes…", order[:3] == ["Favoritos", "Setlists", "Setlists automáticos"] and idx == sorted(idx), str(order))
check("Início em lista compacta (setlist numa linha)", any(v == "Pacote" for v in t) and any("2 músicas" in v for v in t))
tap("Setlists  (")
t = texts()
check("tocar no título minimiza a seção", not any(v == "Pacote" for v in t) and any(v.startswith("Setlists  (") for v in t))
tap("Setlists  (")
check("tocar de novo abre a seção", any(v == "Pacote" for v in texts()))

# pastas só com o nome; armazenamento em botões
sh(f"input swipe {W // 2} {H * 4 // 5} {W // 2} {H // 5} 300"); time.sleep(1.5)
sh(f"input swipe {W // 2} {H * 4 // 5} {W // 2} {H // 5} 300"); time.sleep(1.5)
t = texts()
check("pasta do Início só com o nome", any(v == "Casamentos" for v in t) and not any(v == "Partituras" for v in t), str([v for v in t if "Casamentos" in v or v == "Partituras"]))
check("Navegar por em botões", all(any(v == k for v in t) for k in ["Artistas", "Títulos"]))
check("Organizar o Início no fim", any("Organizar o Início" in v for v in t))
tap("Organizar o Início")
t = texts()
check("tela Organizar o Início", any("Organizar o Início" in v for v in t) and any("Ordem padrão" in v for v in t))
tap("OK", exact=True)

# botão Início grande dentro de uma pasta
start(f'--es pasta "{C}"', limpar=False)
r = dump()
ws = [(bounds(x)[2] - bounds(x)[0]) / dens for x in (r.iter("node") if r is not None else [])
      if x.get("content-desc") == "Início" or any(c.get("content-desc") == "Início" for c in x.iter("node") if c is not x and x.get("clickable") == "true")]
w = max(ws) if ws else 0
check("botão Início grande na pasta", w >= 48, f"{w:.0f} dp")
tap("Início", exact=True)
check("botão Início volta ao Início", any(v.startswith("Setlists  (") for v in texts()))

# ---------- Recentes ----------
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es abrir "{P2}"')
time.sleep(6)
sh("input keyevent 4"); time.sleep(3)
t = texts()
check("Recentes mostra a partitura aberta com a hora", any(v.startswith("Garota de Ipanema") for v in t) and any(v.startswith("hoje ") for v in t), str([v for v in t if v.startswith("hoje")][:2]))
tap("Ver por data")
t = texts()
check("tela Recentes separada por dia", any(v.startswith("Hoje") for v in t) and any("Salvar como setlist" in v for v in t) and any(v.startswith("Garota de Ipanema") for v in t))
tap("Salvar como setlist", wait=3)
t = texts()
check("salvar o dia como setlist", any(v.startswith("Abertas — Hoje") for v in t), str([v for v in t if "Abertas" in v][:2]))

# ---------- Exportar para outro aparelho ----------
start(limpar=False)
tap("Pacote", exact=True)
tap("Exportar", exact=True)
t = texts()
check("exportar com as 4 opções", all(any(k in v for v in t) for k in ["Só a lista", "arquivo único", "arquivo por música", "outro aparelho"]))
# a opção 4 fica no fim da lista (rola dentro da janela)
# (os itens fora da área visível aparecem no dump, mas não dá para tocar neles: rola antes)
for _ in range(3):
    a = node(dump(), "Criar o PDF único")
    if a is None:
        break
    b = bounds(a)
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    sh(f"input swipe {x} {y} {x} {max(10, y - int(250 * dens))} 400"); time.sleep(1.2)
tap("Criar o pacote para outro aparelho", wait=8)
t = texts()
check("pacote criado", any("Pacote pronto" in v for v in t), str([v for v in t if len(v) > 3][:12]))
print("   ls:", sh('ls -la "/sdcard/Documents/Estante/Pacote/"').replace("\n", " | "))
zpath = "/sdcard/Documents/Estante/Pacote/Setlist Estante - Pacote.zip"
data = subprocess.run(["adb", "exec-out", f'cat "{zpath}"'], capture_output=True, timeout=60).stdout
try:
    names = zipfile.ZipFile(io.BytesIO(data)).namelist()
except Exception as e:
    names = [f"erro: {e}"]
check("pacote tem a lista e as 2 partituras", "estante-setlist.json" in names and sum(1 for x in names if x.startswith("musicas/")) == 2, str(names))
tap("OK", exact=True)

# receber (abrir o .zip com o Estante), usando as partituras que já existem
sh(f"am force-stop {PKG}")
uri = "file://" + zpath.replace(" ", "%20")
sh(f'am start -a android.intent.action.VIEW -d "{uri}" -t application/zip -n {PKG}/.MainActivity')
time.sleep(7)
t = texts()
check("abrir o .zip mostra Receber setlist", any("Receber setlist" in v for v in t) and any("Pacote" in v for v in t))
tap("Receber", exact=True, wait=5)
t = texts()
check("recebido usando as partituras do acervo", any("Setlist recebido" in v for v in t) and any("já estavam no seu acervo" in v for v in t), str([v for v in t if "música" in v][:2]))
tap("Abrir o setlist", wait=3)
t = texts()
check("setlist recebido aberto", any("Pacote (recebido)" in v for v in t) and any(v.startswith("Perfect") for v in t))

# receber de novo copiando as partituras
sh(f"am force-stop {PKG}")
sh(f'am start -a android.intent.action.VIEW -d "{uri}" -t application/zip -n {PKG}/.MainActivity')
time.sleep(7)
tap("Se a mesma partitura")
tap("Receber", exact=True, wait=6)
t = texts()
check("recebido copiando as partituras", any("copiada(s)" in v for v in t), str([v for v in t if "música" in v][:2]))
got = sh('ls "/sdcard/Documents/Estante/Setlists recebidos/Pacote"')
check("partituras copiadas para Setlists recebidos", "Perfect" in got and "Garota" in got, got.replace("\n", " | "))
tap("Abrir o setlist", wait=2)

# ---------- Anotações feitas em outro app ----------
def make_annotated_pdf():
    objs = []
    objs.append(b"<< /Type /Catalog /Pages 2 0 R >>")
    objs.append(b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>")
    objs.append(b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 900] /Contents 4 0 R /Annots [5 0 R] >>")
    objs.append(b"<< /Length 0 >>\nstream\n\nendstream")
    objs.append(b"<< /Type /Annot /Subtype /Square /Rect [150 300 450 600] /F 4 /C [0 0 0] /AP << /N 6 0 R >> >>")
    ap = b"0 0 0 rg 0 0 300 300 re f"
    objs.append(b"<< /Type /XObject /Subtype /Form /BBox [0 0 300 300] /Length %d >>\nstream\n" % len(ap) + ap + b"\nendstream")
    out = bytearray(b"%PDF-1.4\n")
    offs = []
    for i, o in enumerate(objs, 1):
        offs.append(len(out))
        out += b"%d 0 obj\n" % i + o + b"\nendobj\n"
    x = len(out)
    out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objs) + 1)
    for o in offs:
        out += b"%010d 00000 n \n" % o
    out += b"trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objs) + 1, x)
    return bytes(out)


open("out/anotado.pdf", "wb").write(make_annotated_pdf())
AP = f"{C}/Anotado em outro app.pdf"
adb("push", "out/anotado.pdf", AP)
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es abrir "{AP}"')
time.sleep(12)
try:
    from PIL import Image
    png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=30).stdout
    img = Image.open(io.BytesIO(png)).convert("L")
    w, h = img.size
    box = [img.getpixel((x, y)) for x in range(w * 2 // 5, w * 3 // 5, 6) for y in range(h * 2 // 5, h * 3 // 5, 6)]
    dark = sum(1 for p in box if p < 60) / max(1, len(box))
    check("anotação de outro app aparece no leitor", dark > 0.5, f"{dark:.0%} escuro no centro")
except Exception as e:
    check("anotação de outro app aparece no leitor", False, f"não consegui medir: {e}")
print("==== FIM NOVAS 2")
