"""Setlists a partir de uma lista de músicas em texto; exportar a lista da biblioteca."""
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


CFG_ITEMS = ("Exportar a lista", "Lixeira", "Backup", "Biblioteca", "Fora do app", "Cruzeiro: dura", "Testar pedal", "Botão Voltar no leitor",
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
G = f"{C}/Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"


def long_tap(want, exact=False, wait=2.0):
    n = node(dump(), want, exact)
    if n is None:
        print(f"   (não achei '{want}' para segurar)")
        return False
    x, y = center(n)
    sh(f"input swipe {x} {y} {x} {y} 900")
    time.sleep(wait)
    return True


def hide_ime():
    if "mInputShown=true" in sh("dumpsys input_method | grep mInputShown"):
        sh("input keyevent 4"); time.sleep(1)


def type_text(t):
    sh(f'input text "{t.replace(" ", "%s")}"'); time.sleep(1)
    hide_ime()


def scroll_to(text, tries=10):
    for _ in range(tries):
        if any(v.startswith(text) for v in texts()):
            return True
        sh(f"input swipe {W // 3} {H * 3 // 4} {W // 3} {H // 4} 400"); time.sleep(1.2)
    return False


def scroll_top():
    for _ in range(6):
        sh(f"input swipe {W // 2} {H // 4} {W // 2} {H * 3 // 4} 200"); time.sleep(0.6)


def index_logs():
    out = adb("logcat", "-d", "-s", "Estante:I", timeout=30)
    return [l.split("Estante:", 1)[-1].strip() for l in out.splitlines() if "lida(s) agora" in l]


def bar_title():
    t = texts()
    return next((v for v in t if re.fullmatch(r"\d+ setlists?", v)), None) or \
        next((v for v in t if re.fullmatch(r"\d+ músicas?", v)), "")


def checked_boxes():
    r = dump()
    if r is None:
        return 0, 0
    boxes = [n for n in r.iter("node") if n.get("checkable") == "true"]
    return len([n for n in boxes if n.get("checked") == "true"]), len(boxes)


def detail_of(name):
    """Texto de detalhe ("N músicas") do bloco de setlist com esse nome."""
    r = dump()
    if r is None:
        return ""
    for n in r.iter("node"):
        kids = [(c.get("text") or "") for c in n.iter("node")]
        if name in kids and any(k.endswith("música") or k.endswith("músicas") for k in kids) and len(kids) < 12:
            return next(k for k in kids if k.endswith("música") or k.endswith("músicas"))
    return ""


def find_scroll(text, exact=True, tries=8):
    """Procura um item numa janela com rolagem (rola para cima/baixo no meio da tela)."""
    for i in range(tries):
        if node(dump(), text, exact) is not None:
            return True
        y1, y2 = (H * 2 // 3, H // 3) if i < tries // 2 + 1 else (H // 3, H * 2 // 3)
        sh(f"input swipe {W // 2} {y1} {W // 2} {y2} 350"); time.sleep(1.0)
    return node(dump(), text, exact) is not None


def tap_scroll(text, exact=True, wait=2.0):
    if find_scroll(text, exact):
        return tap(text, exact, wait)
    print(f"   (não achei '{text}' rolando)")
    return False


def home():
    tap("Início", exact=True, wait=2)     # botão da casinha (ou o título, se já estiver no Início)
    scroll_top()


def play(path, secs=36):
    sh(f'am start -n {PKG}/.MainActivity --es abrir "{path}"')
    time.sleep(4)
    t = texts()
    time.sleep(secs - 4)
    sh("input keyevent 4"); time.sleep(2)
    return t


def badge_of(name):
    r = dump()
    if r is None:
        return None
    for n in r.iter("node"):
        if n.get("clickable") != "true":
            continue
        kids = [(c.get("text") or "") for c in n.iter("node")]
        if any(k.startswith(name) for k in kids):
            return "✓ hoje" in kids
    return None


import os
_dump0 = dump


def dump():
    """Igual, mas fecha o aviso "… isn't responding" do emulador (toca em Wait) se aparecer."""
    for _ in range(3):
        r = _dump0()
        if r is None or node(r, "isn't responding") is None:
            return r
        w = node(r, "Wait", exact=True)
        if w is None:
            return r
        x, y = center(w)
        sh(f"input tap {x} {y}"); time.sleep(2)
    return _dump0()


def lupa(r):
    out = []
    for n in (r.iter("node") if r is not None else ()):
        if (n.get("content-desc") or "") == "Buscar":
            # o tamanho é o do botão (o nó clicável em volta do ícone)
            out.append([int(v) for v in re.findall(r"\d+", n.get("bounds"))])
    return out


def keyboard():
    return "mInputShown=true" in sh("dumpsys input_method | grep mInputShown")


def shot(name):
    """Foto da tela, também no registro (em texto), para conferir sem baixar o pacote."""
    import base64, io
    from PIL import Image
    os.makedirs("out", exist_ok=True)
    sh("screencap -p /sdcard/s.png"); adb("pull", "/sdcard/s.png", f"out/{name}.png")
    try:
        im = Image.open(f"out/{name}.png").convert("RGB"); im.thumbnail((1100, 1100))
        o = io.BytesIO(); im.save(o, "JPEG", quality=60)
        x = base64.b64encode(o.getvalue()).decode()
        for i in range(0, len(x), 4000):
            print(f"FOTO {name} {x[i:i + 4000]}", flush=True)
    except Exception as e:
        print("   (foto falhou)", e)


def big_low(name):
    b = lupa(dump())
    # Deitado, a lista ocupa a esquerda e a pré-visualização a direita: a lupa fica no canto da lista.
    ok = len(b) == 1 and (b[0][0] + b[0][2]) / 2 > W * (0.8 if H > W else 0.4) and (b[0][1] + b[0][3]) / 2 > H * 0.8
    check(f"{name}: uma lupa, embaixo à direita", ok, f"{b} de {W}x{H}")


import json, zipfile

FILES = f"/data/data/{PKG}/files"
D = f"{A}/ListaTeste"
LISTA = open("test/lista-7dias.txt", encoding="utf-8").read()
SONGS = [l.strip() for l in LISTA.splitlines() if l.strip() and not l.startswith("DIA ")]


def sets():
    return json.loads(sh(f"cat {FILES}/setlists.json") or "[]")


print("==== LISTA")
time.sleep(12)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
# Acervo de teste: 2 em cada 3 músicas, com nomes em três formatos
import shutil
shutil.rmtree("out/lt", ignore_errors=True); os.makedirs("out/lt")
adb("pull", P, "out/base.pdf")
tem = {}
for i, l in enumerate(SONGS):
    t, a = (re.sub(r'[/:*?"<>|]', "", x) for x in l.rsplit(" - ", 1))
    if i % 3 == 2 or l in tem:
        continue
    n = [f"{t} - {a} - X - pop - G - 95.pdf", f"{a} - {t}.pdf"][i % 2]
    tem[l] = n
    shutil.copy("out/base.pdf", "out/lt/" + n)
shutil.copy("out/base.pdf", "out/lt/Arranjo Especial.pdf")
sh(f'rm -rf "{D}"'); adb("push", "out/lt", D, timeout=200)
adb("push", "test/lista-7dias.txt", "/sdcard/Download/Cruzeiro 7 dias.txt")
# Cartão de memória (disco virtual do Android) com 3 das que faltam
sh("sm set-virtual-disk true"); time.sleep(6)
disk = sh("sm list-disks").strip().splitlines()
card = ""
if disk:
    sh(f"sm partition {disk[-1].strip()} public"); time.sleep(12)
    vol = re.search(r"public:\S+ mounted (\S+)", sh("sm list-volumes all"))
    card = f"/storage/{vol.group(1)}" if vol else ""
print("   cartão:", disk, card, sh("sm list-volumes all").split("\n")[:5])
nocartao = [l for l in SONGS if l not in tem][3:6]
if card:
    sh(f"mkdir -p {card}/Livros")
    for l in nocartao:
        sh(f'cp "{D}/Arranjo Especial.pdf" "{card}/Livros/{re.sub(chr(39), "", l).replace(" / ", " ")}.pdf"')
    print("   ", sh(f"ls {card}/Livros").split("\n"))
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{D}{"|" + card + "/Livros" if card else ""}"'); time.sleep(15)
sh(f'am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -t text/plain -d "file:///sdcard/Download/Cruzeiro%207%20dias.txt"'); time.sleep(14)
t = texts(); shot("lista-conferir")
res = next((v for v in t if "músicas:" in v), "")
print("  ", res)
mm = re.search(r"(\d+) setlists, (\d+) músicas: (\d+) certas, (\d+) para conferir, (\d+) não", res)
v = [int(x) for x in mm.groups()] if mm else [0] * 5
falta = sum(1 for l in SONGS if l not in tem)
check("abre o .txt e lê 28 setlists e 308 músicas", v[:2] == [28, 308], res)
check("acha as que existem e só elas", v[4] == falta and v[2] + v[3] == 308 - falta, f"faltam de verdade {falta}")
check("a pasta vem com o nome do arquivo", any(x == "Cruzeiro 7 dias" for x in t))
if card:
    check("por padrão não usa o cartão", tap("Procurar também no cartão", exact=True, wait=6))
    r2 = next((v for v in texts() if "músicas:" in v), "")
    check("com o cartão ligado, acha as 3 que estão lá", f"{falta - 3} não achei" in r2, r2)
    tap("✓ Com o cartão", exact=True, wait=6)
    check("desligando, volta", f"{falta} não achei" in next((v for v in texts() if "músicas:" in v), ""))
else:
    check("cartão virtual montado", False, "não deu para testar o cartão")
# escolher à mão uma das que faltam
tap("Não achei (", wait=2)
alvo = next(l for l in SONGS if l not in tem)
tap(alvo, exact=True, wait=2.5); shot("lista-escolher")
tap("Procurar no acervo…", wait=1.5); sh("input text 'arranjo especial'"); time.sleep(4); hide_ime()
tap("Arranjo Especial", exact=True, wait=2)
check("escolher à mão: some das que faltam", f"{falta - 1} não achei" in next((x for x in texts() if "músicas:" in x), ""))
tap("Criar os 28 setlists", exact=True, wait=6); shot("lista-criada")
s = sets()
check("criou 28 setlists na pasta", len(s) == 28 and all(x.get("folder") == "Cruzeiro 7 dias" for x in s), str(len(s)))
check("na ordem da lista, com o nome da lista", s and s[0]["name"].startswith("DIA 1 - SET 1") and s[-1]["name"] == "DIA 7 - SET 4 - Despedida")
erro = []
nomes = [(b["name"], i["path"], i.get("name")) for b in s for i in b["items"]]
check("308 músicas, na mesma ordem", len(nomes) == 308)
for l, (_, path, nm) in zip(SONGS, nomes):
    f = path.split("/")[-1]
    ok = (f == "Arranjo Especial.pdf") if l == alvo else (f == tem[l] if l in tem else nm == l and ("Partituras que faltam" in path or "/Livros/" in path))   # /Livros/: nome igual achado depois no cartão
    if not ok:
        erro.append((l, f))
check("cada música com a partitura certa; as que faltam guardam o lugar", not erro, str(erro[:6]))
time.sleep(4)
check("aviso das que faltam no Início", any("sem arquivo" in x for x in texts()), str([x for x in texts() if "⚠" in x]))
# a mesma lista de novo: troca em vez de repetir, e lembra a escolha
sh(f'am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -t text/plain -d "file:///sdcard/Download/Cruzeiro%207%20dias.txt"'); time.sleep(8)
t = texts()
check("de novo: lembra a escolha e avisa que já existem", any(f"{falta - 1} não achei" in x for x in t) and any("28 já existem" in x for x in t))
tap("Criar os 28 setlists", exact=True, wait=5)
check("não duplica", len(sets()) == 28, str(len(sets())))
# pelo + Novo
scroll_top(); tap("+ Novo", exact=True, wait=2)
check("+ Novo oferece criar de uma lista", tap("Criar de uma lista de músicas…", exact=True, wait=2))
check("tela para colar ou abrir", node(dump(), "Colar", exact=True) is not None and node(dump(), "Abrir arquivo .txt…", exact=True) is not None)
sh("input keyevent 4"); time.sleep(1.5)
# exportar a lista da biblioteca
cfg("Exportar a lista da biblioteca", wait=3)
if card:
    check("pergunta se inclui o cartão", tap("Só a memória interna", exact=True, wait=8))
else:
    time.sleep(7)
shot("exportar")
check("lista da biblioteca pronta", node(dump(), "Lista pronta", exact=True) is not None)
adb("pull", "/sdcard/Documents/Estante/Estante - lista da biblioteca.zip", "out/lista.zip")
try:
    z = zipfile.ZipFile("out/lista.zip"); tsv = z.read("arquivos.tsv").decode().splitlines(); st = z.read("setlists.tsv").decode().splitlines()
    lt = [x for x in tsv if "/ListaTeste/" in x]
    check("lista exportada sem o cartão", not any("/Livros/" in x for x in tsv))
    check("exporta todos os arquivos, tamanhos e setlists", len(lt) == len(set(tem.values())) + 1 and len(st) == 309 and int(lt[0].split("\t")[1]) > 0, f"{len(tsv) - 1} arquivos, {len(st) - 1} posições")
except Exception as e:
    check("exporta todos os arquivos, tamanhos e setlists", False, str(e))
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "estante" not in crash, crash[:400])
sh(f'rm -rf "{D}" "/sdcard/Download/Cruzeiro 7 dias.txt"')
print("==== FIM LISTA")
