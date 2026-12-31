"""Confere as funções novas pela tela: estrelas na lista, filtro da pasta, tirar do app / trazer de volta,
juntar em PDF (com a pergunta de abrir) e a barra de rolagem do "Adicionar a setlist"."""
import re, subprocess, time
import xml.etree.ElementTree as ET

PKG = "com.eduberigo.estante"
A = "/sdcard/Partituras"


def adb(*a, timeout=40):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        return ""


def sh(c):
    return adb("shell", c)


def _dump0():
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


def dump():
    """Igual, mas fecha o aviso "… isn't responding" do emulador (toca em Wait) se aparecer."""
    for _ in range(3):
        r = _dump0()
        if r is None:
            return r
        anr = any("isn't responding" in (n.get("text") or "") for n in r.iter("node"))
        w = next((n for n in r.iter("node") if (n.get("text") or "") == "Wait"), None)
        if not anr or w is None:
            return r
        b = [int(v) for v in re.findall(r"\d+", w.get("bounds"))]
        sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}"); time.sleep(2)
    return _dump0()


def texts(r):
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


def tap(want, exact=False, long=False, wait=2.0):
    r = dump()
    n = node(r, want, exact)
    if n is None:
        print(f"   (não achei '{want}')")
        return False
    x, y = center(n)
    # toque de dedo: mexe um tiquinho
    sh(f"input swipe {x} {y} {x} {y} 900" if long else f"input swipe {x} {y} {x + 3} {y + 2} 110")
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
    """Abre o ⋮ e toca no item (rola o menu se precisar)."""
    if item.startswith(CFG_ITEMS):
        return cfg(item)
    tap("Mais", exact=True)
    for _ in range(4):
        r = dump()
        if node(r, item, exact=True) is not None:
            b = [int(v) for v in re.findall(r"\d+", node(r, item, exact=True).get("bounds"))]
            if b[3] - b[1] > 10:
                return tap(item, exact=True)
        a = node(r, "Lixeira…", exact=True) or node(r, "Atualizar", exact=True)
        if a is None:
            break
        b = [int(v) for v in re.findall(r"\d+", a.get("bounds"))]
        x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
        sh(f"input swipe {x} {y} {x} {max(5, y - 300)} 300"); time.sleep(1)
    print(f"   (menu: não achei '{item}')")
    return False


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


def start(extra=""):
    sh(f"am force-stop {PKG}")
    sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}/Casamentos" {extra}')
    time.sleep(6)


m = re.search(r"(\d+)x(\d+)", sh("wm size").strip().splitlines()[-1])
W, H = int(m.group(1)), int(m.group(2))

print("==== NOVAS FUNCOES")
# 1) Estrelas na lista da pasta
time.sleep(15)   # emulador ainda acomodando depois de ligar
start(f'--es pasta "{A}/Casamentos"')
_t = texts(dump())
if not any(v == "Ver em lista" for v in _t):
    print("   tela no começo:", _t[:15])
    print("   foco:", sh("dumpsys window | grep -m1 mCurrentFocus").strip())
    time.sleep(10)
    start(f'--es pasta "{A}/Casamentos"')
tap("Ver em lista")
r = dump()
rows = [n for n in r.iter("node") if (n.get("content-desc") or "") == "4 estrelas"] if r is not None else []
check("estrelas tocáveis na lista", len(rows) >= 2, f"{len(rows)} linhas com estrelas")
if rows:
    x, y = center(rows[0])
    sh(f"input swipe {x} {y} {x + 3} {y + 2} 110"); time.sleep(2)
filled = [v for v in texts(dump()) if v == "★"]
check("dar 4 estrelas pela lista (primeiro toque)", len(filled) == 4, f"{len(filled)} estrelas cheias na tela")

# 2) Filtro da pasta
tap("Filtrar nesta pasta")
sh("input text garota"); time.sleep(2)
t = texts(dump())
check("filtro da pasta mostra só o que bate", any("Garota de Ipanema" in v for v in t) and not any(v.startswith("Perfect") for v in t))
tap("Fechar filtro")
t = texts(dump())
check("fechar o filtro volta a mostrar tudo", any(v.startswith("Perfect") for v in t))

# 3) Tirar do app e trazer de volta
tap("Garota de Ipanema", long=True)
tap("Opções")
tap("Tirar do app")
t = texts(dump())
check("item some da pasta", not any(v.startswith("Garota de Ipanema") for v in t))
check("aviso de item fora do app na pasta", any("fora do app" in v for v in t))
tap("Buscar")
sh("input text Ipanema"); time.sleep(3)
t = texts(dump())
check("item fora do app não aparece na busca", not any(v.startswith("Garota de Ipanema") for v in t), f"{[v for v in t if 'Ipanema' in v][:3]}")
sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); time.sleep(2)
cfg("Fora do app")
t = texts(dump())
check("lista Fora do app mostra o item", any("Garota de Ipanema" in v for v in t))
tap("Trazer de volta")
tap("Fechar", exact=True)
start(f'--es pasta "{A}/Casamentos"')
t = texts(dump())
check("trazer de volta faz o item reaparecer", any(v.startswith("Garota de Ipanema") for v in t))

# 4) Juntar em PDF
tap("Ver em lista")
tap("Perfect", long=True)
tap("Garota de Ipanema")
tap("Opções")
tap("Juntar em um PDF")
t = texts(dump())
check("diálogo Juntar em um PDF abre", any("Juntar em um PDF" in v for v in t))
tap("Criar PDF", wait=8)
t = texts(dump())
check("pergunta se quer abrir o PDF criado", any("Quer abrir agora" in v for v in t))
tap("Abrir", exact=True, wait=5)
sh(f"input tap {W // 2} {H // 2}"); time.sleep(2)
t = texts(dump())
pages = [v for v in t if re.fullmatch(r"\d+ / \d+", v)]
check("PDF criado abre no leitor", bool(pages), f"{pages} {[v for v in t if '+ 1' in v][:2]}")
made = sh(f'ls "{A}/Casamentos"')
check("arquivo criado na pasta", "+ 1.pdf" in made, made.replace("\n", " | ")[:200])

# 5) Adicionar a setlist com muitos setlists: barra de rolagem discreta à direita
start(f'--es pasta "{A}/Casamentos" --ei setlistsTeste 14')
tap("Perfect", long=True)
tap("Opções")
tap("Adicionar a setlist")
r = dump()
rows = [n for n in r.iter("node") if re.fullmatch(r"Teste \d+", (n.get("text") or ""))] if r is not None else []
check("diálogo com muitos setlists", len(rows) >= 3, f"{len(rows)} visíveis")
try:
    from PIL import Image
    import io
    png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=30).stdout
    img = Image.open(io.BytesIO(png)).convert("RGB")
    dens = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160.0
    # Linha (Row) que contém o nome do setlist: a área clicável vai até a borda da lista.
    def row_of(n):
        best = None
        for p in r.iter("node"):
            if n in list(p.iter("node")) and p.get("clickable") == "true":
                best = p
        return best
    # A lista rolável começa logo abaixo de "+ Novo setlist…" (a barra fica no topo dela).
    novo = node(r, "Novo setlist")
    nb = [int(v) for v in re.findall(r"\d+", (row_of(novo) or novo).get("bounds"))]
    rb = [int(v) for v in re.findall(r"\d+", (row_of(rows[0]) or rows[0]).get("bounds"))]
    top = nb[3]
    right = rb[2]
    xs = range(int(right - 9 * dens), int(right - 1 * dens))
    def lum(px): return sum(px) / 3
    bg = lum(img.getpixel((int(right - 14 * dens), top + 2)))
    dark = sum(1 for y in range(top, top + int(60 * dens), 2) for x in xs if abs(lum(img.getpixel((x, y))) - bg) > 40)
    check("barra de rolagem aparece ao lado da lista", dark > 20, f"{dark} pontos da barra (fundo {bg:.0f})")
except Exception as e:
    check("barra de rolagem aparece ao lado da lista", False, f"não consegui medir: {e}")
# 6) Setlist com arquivos de uma pasta apagada fora do app
R = f"{A}/Reparo"
sh(f'mkdir -p "{R}" "{A}/Pop Rock"; cp "{A}/Casamentos/Perfect - Ed Sheeran - X - pop - G - 95.pdf" "{A}/Pop Rock/"; '
   f'cp "{A}/Casamentos/Perfect - Ed Sheeran - X - pop - G - 95.pdf" "{R}/"; '
   f'cp "{A}/Casamentos/Perfect - Ed Sheeran - X - pop - G - 95.pdf" "{R}/Unica - Teste.pdf"')
p1 = f"{R}/Perfect - Ed Sheeran - X - pop - G - 95.pdf"
p2 = f"{R}/Unica - Teste.pdf"
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}" --es setlistCom "Reparo|{p1}|{p2}"')
time.sleep(10)
sh(f'rm -rf "{R}"')
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es fixar "{A}"')
time.sleep(14)
t = texts(dump())
print("   tela:", t[:25])
check("aviso no Início: faltando e trocada", any("sem arquivo" in v and "trocada" in v for v in t), str([v for v in t if "⚠" in v][:2]))
txt = sh('cat "/sdcard/Documents/Estante/Setlists - músicas faltando.txt"')
check("TXT com a que falta e a trocada", "Unica - Teste" in txt and "Perfect" in txt and "NÃO ENCONTRADAS" in txt, txt.replace("\n", " | ")[:300])
tap("sem arquivo")
t = texts(dump())
check("lista de conferência mostra as duas", any("Unica - Teste" in v for v in t) and any("Perfect" in v for v in t))
tap("Substituir…", exact=True, wait=3)
t = texts(dump())
check("abre a escolha do arquivo substituto", any(v.startswith("Substituir: ") for v in t), str(t))
tap("Apagar a busca", exact=True); tap("Nome da música…")
sh("input text Garota"); time.sleep(3)
sh("input keyevent 4"); time.sleep(1.5)   # esconde o teclado (que cobre os resultados)
tap("Usar", exact=True, wait=3)
t = texts(dump())
check("setlist com a música substituída", any(v.startswith("Garota de Ipanema") for v in t) and not any("Unica - Teste" in v for v in t), str([v for v in t if "Garota" in v or "Unica" in v or "Perfect" in v][:4]))
txt = sh('cat "/sdcard/Documents/Estante/Setlists - músicas faltando.txt"')
check("TXT sem a que já foi substituída", "Unica - Teste" not in txt and "NÃO ENCONTRADAS" not in txt, txt.replace("\n", " | ")[:200])
# 7) Backup só dos dados do app (sem partituras) e restauração
start(f'--es pasta "{A}/Casamentos"')
tap("Ver em lista")
tap("Garota de Ipanema", long=True)
tap("Opções")
tap("Tirar do app")
menu("Backup…")
tap("Fazer backup", exact=True, wait=4)
t = texts(dump())
check("backup dos dados do app criado", any("Backup do app salvo" in v for v in t))
names = sh("ls -t /sdcard/Documents/Estante/Backups").split()
zipname = next((n for n in names if n.startswith("estante-app_")), None)
if zipname:
    adb("pull", f"/sdcard/Documents/Estante/Backups/{zipname}", "out/app.zip")
    import zipfile
    zl = zipfile.ZipFile("out/app.zip").namelist()
    need = ["setlists.json", "classificacao.json", "fora-do-app.txt", "setlist-trocas.json", "prefs/estante.xml"]
    check("backup tem setlists, estrelas, fora do app, trocas e configurações", all(n in zl for n in need), str(zl[:12]))
    check("backup não leva partituras", not any(n.lower().endswith((".pdf", ".png", ".jpg")) for n in zl))
    check("backup é pequeno", sum(i.file_size for i in zipfile.ZipFile("out/app.zip").infolist()) < 2_000_000)
else:
    check("backup dos dados do app criado", False, "zip não achado")
tap("Fechar", exact=True)
cfg("Fora do app")
tap("Trazer de volta")
tap("Fechar", exact=True)
menu("Backup…")
tap("Restaurar…", exact=True)
tap("estante-app_", wait=10)
start(f'--es pasta "{A}/Casamentos"')
t = texts(dump())
check("restaurar traz de volta o que estava fora do app", not any(v.startswith("Garota de Ipanema") for v in t) and any("fora do app" in v for v in t))
tap("fora do app")
tap("Trazer de volta")
print("==== FIM NOVAS")
