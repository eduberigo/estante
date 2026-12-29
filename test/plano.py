"""Cópias regravadas (OCR) comparadas pela imagem; plano de organização: aplicar e desfazer."""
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


CFG_ITEMS = ("Separar cópias", "Exportar a lista", "Lixeira", "Backup", "Biblioteca", "Fora do app", "Cruzeiro: dura", "Testar pedal", "Botão Voltar no leitor",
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


import json, zipfile, shutil

FILES = f"/data/data/{PKG}/files"


def ls(d):
    return sorted(x for x in sh(f'cd "{d}" 2>/dev/null && find . -type f ! -name ".nomedia"').split("\n") if x.strip())


print("==== PLANO")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
from PIL import Image, ImageDraw
T = f"{A}/teste plano"
shutil.rmtree("out/pl", ignore_errors=True)


def pdf(path, text, pages=2, tail=b""):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    ims = []
    for i in range(pages):
        im = Image.new("L", (850, 1100), 255); d = ImageDraw.Draw(im)
        for k in range(12):
            d.line((60, 120 + k * 80, 790, 120 + k * 80), fill=0, width=2); d.text((80 + 37 * k, 130 + k * 80), f"{text} {i} {k}", fill=0)
        ims.append(im)
    ims[0].save(path, save_all=True, append_images=ims[1:])
    with open(path, "ab") as f:
        f.write(tail)


# a mesma música regravada (alguns bytes a mais): artista, repertório e fichário
for d, tail in (("pop rock/queen", b"\n%a"), ("SETS PIANO SOLO/Gala", b"\n%bcd"), ("FICHARIOS/trio", b"\n%xyzw1")):
    pdf(f"out/pl/{d}/queen - love of my life.pdf", "love", tail=tail)
# mesmo nome e quase o mesmo tamanho, música diferente
pdf("out/pl/a/heaven.pdf", "heaven um"); pdf("out/pl/b/heaven.pdf", "outra coisa")
sa, sb = (os.path.getsize(f"out/pl/{d}/heaven.pdf") for d in "ab")
with open(f"out/pl/{'a' if sa < sb else 'b'}/heaven.pdf", "ab") as f:
    f.write(b"\n%" + b"p" * (abs(sa - sb)))
pdf("out/pl/SETS PIANO SOLO/Gala/georgia.pdf", "georgia")
pdf("out/pl/arquivos/transcricoes/Solar.pdf", "solar")
pdf("out/pl/arquivos/x um.pdf", "xum"); pdf("out/pl/arquivos/ocupado.pdf", "oc1"); pdf("out/pl/jazz/ocupado.pdf", "oc2")
pdf("out/pl/formularios/contrato.pdf", "contrato")
pdf("out/pl/arquivos/So Danco. Samba.pdf", "sodanco"); pdf("out/pl/arquivos/boleto.pdf", "boleto")
sh(f'rm -rf "{T}" /sdcard/Estante-Duplicadas')
adb("push", "out/pl/.", T, timeout=200)
antes = ls(T)
print("   ", len(antes), "arquivos")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{T}" --es setlistCom "Usa|{T}/arquivos/x um.pdf"'); time.sleep(10)
# --- cópias regravadas
menu("Unificar cópias"); time.sleep(6)
tap("Decidir tudo por mim", exact=True, wait=12)
t = texts(); shot("plano-ocr")
check("regravadas: acha as 2, e não a de música diferente", any(v.startswith("2 livros") and "2 arquivos" in v for v in t), str(t[:8]))
check("diz que comparou pela imagem", any("comparadas pela imagem" in v for v in t))
tap("Separar 2 arquivos", exact=True, wait=8); shot("plano-ocr-pronto")
d1 = ls(T)
check("fica a da pasta do artista", sum("love of my life" in x for x in d1) == 1 and "./pop rock/queen/queen - love of my life.pdf" in d1, str([x for x in d1 if "love" in x]))
check("as duas 'heaven' continuam", sum("heaven" in x for x in d1) == 2)
s = json.loads(sh(f"cat {FILES}/setlists.json")); s = s if isinstance(s, list) else s.get("setlists", [])
g = [x for x in s if x.get("name") == "Gala"]
check("Gala virou setlist com as 2 músicas", len(g) == 1 and len(g[0]["items"]) == 2 and any("/pop rock/queen/" in i["path"] for i in g[0]["items"]), str(g)[:300])
tap("OK", exact=True, wait=2); sh("input keyevent 4"); time.sleep(2)
# --- plano
plano = "\n".join("\t".join(x) for x in (
    ("ESTANTE-PLANO", "1", "Teste de organização"), ("raiz", T),
    ("setlist", "Trio Gala", f"{T}/SETS PIANO SOLO/Gala", "Repertórios"),
    ("mover", "SETS PIANO SOLO/Gala/georgia.pdf", "jazz/ray charles/Georgia on My Mind - Ray Charles.pdf"),
    ("mover", "arquivos/transcricoes", "metodos/Transcrições"),
    ("mover", "arquivos/x um.pdf", "arquivos/X Um.pdf"),
    ("mover", "arquivos/ocupado.pdf", "jazz/ocupado.pdf"),
    ("mover", "nao existe.pdf", "jazz/nada.pdf"),
    ("mover", "a/heaven.pdf", "/storage/AAAA-BBBB/heaven.pdf"),
    ("arquivo", "arquivos/So Danco. Samba", "brazucas/tom jobim/Só Danço Samba - Tom Jobim - 19100 - brasil bossa"),
    ("arquivo", "arquivos/nao tem", "brazucas/nada"),
    ("fora", "formularios"), ("fora-arquivo", "arquivos/boleto"),
)) + "\n"
open("out/plano.txt", "w", encoding="utf8").write(plano)
adb("push", "out/plano.txt", "/sdcard/Download/plano.txt")
sh(f'am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -t text/plain -d "file:///sdcard/Download/plano.txt"'); time.sleep(6)
t = texts(); shot("plano-resumo")
check("abre o plano e mostra o resumo", "Teste de organização" in t and any(v.startswith("4 mudanças, em 4 pastas") for v in t), str(t[:12]))
check("avisa o que fica de fora", any("2 já não estão" in v for v in t) and any("1 já têm outro arquivo" in v for v in t) and any("outro armazenamento" in v for v in t), str(t[:12]))
check("nada mudou antes de aplicar", ls(T) == d1)
tap("Aplicar 4 mudanças", exact=True, wait=6); t = texts(); shot("plano-pronto")
d2 = ls(T)
check("aplicou", any(v.startswith("4 arquivos ou pastas mudaram") for v in t), str(t[:6]))
check("arquivo, pasta e maiúsculas no lugar", all(x in d2 for x in ("./jazz/ray charles/Georgia on My Mind - Ray Charles.pdf", "./metodos/Transcrições/Solar.pdf", "./arquivos/X Um.pdf", "./brazucas/tom jobim/Só Danço Samba - Tom Jobim - 19100 - brasil bossa.pdf", "./arquivos/ocupado.pdf", "./jazz/ocupado.pdf")) and len(d2) == len(d1), str(d2))
check("pasta vazia sumiu", "Gala" not in sh(f'ls "{T}/SETS PIANO SOLO" 2>&1'))
raw = sh(f"cat {FILES}/setlists.json")
s = json.loads(raw); s = s if isinstance(s, list) else s.get("setlists", [])
g = [x for x in s if x.get("name") == "Trio Gala"]
check("setlist da pasta aponta para o lugar novo", len(g) == 1 and g[0]["items"][0]["path"].endswith("Georgia on My Mind - Ray Charles.pdf"), str(g)[:300])
check("setlist que usava 'x um' acompanha", any(i["path"].endswith("/X Um.pdf") for x in s if x["name"] == "Usa" for i in x["items"]))
check("boleto (sem extensão) fora do app", "boleto.pdf" in sh(f"cat {FILES}/fora-do-app.txt"))
check("formulários fora do app, no aparelho", "formularios" in sh(f"cat {FILES}/fora-do-app.txt") and "./formularios/contrato.pdf" in d2)
tap("OK", exact=True, wait=2)
check("desfazer", tap("Desfazer", exact=True, wait=2)); tap("Desfazer plano", exact=True, wait=5); shot("plano-desfeito")
check("tudo de volta", ls(T) == d1, str(set(ls(T)) ^ set(d1)))
check("voltou para o app", "formularios" not in sh(f"cat {FILES}/fora-do-app.txt"))
# --- na mesma sessão, a busca já acha no lugar certo
tap("OK", exact=True, wait=2); sh("input keyevent 4"); time.sleep(1.5)
tap("Buscar", exact=True, wait=3); sh('input text "danco"'); time.sleep(3); t = texts(); shot("plano-busca")
check("a busca acompanha as mudanças sem reabrir o app", any(v.startswith("So Danco. Samba") for v in t) and not any(v.startswith("Só Danço Samba - Tom") for v in t), str(t[:16]))
# --- álbum / songbook
for d, n in (("jazz", "Autumn Leaves - Joseph Kosma - NRBK2 - jazz - Gm - 120"), ("jazz", "Autumn Leaves - Joseph Kosma - RBK1 - jazz vocal -  -"),
             ("19,100 Scanned songs/A to Z songs/A SONGS", "Autumn Leaves"), ("jazz", "Blue Bossa - Joe Henderson - NRBK2 - latin - Cm - 140"),
             ("antigas", "Alimony - 19100 - antiga"), ("jazz", "Moanin - Art Blakey - Meu Fichario - jazz - Fm - 130")):
    pdf(f"out/al/{d}/{n}.pdf", n)
adb("push", "out/al/.", T, timeout=100)
sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{T}" --es buscar "autumn leaves"'); time.sleep(12)


def busca(q):
    sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --es buscar "{q}"'); time.sleep(8)
    return texts()


t = busca("autumn leaves"); shot("album-busca")
check("busca pela música mostra de que edição é cada uma", all(any(v.startswith(a) for v in t) for a in ("New Real Book 2 •", "Real Book 1 •", "19100 Scanned Songs •")), str(t[:20]))
t = busca("New Real Book 2")
check("busca pelo songbook acha as dele, mesmo com o código no nome", any("Blue Bossa" in v for v in t) and any("Autumn Leaves" in v for v in t) and sum(v.startswith("New Real Book 2 •") for v in t) == 2 and not any(v.startswith("Real Book 1 •") for v in t), str(t[:20]))
t = busca("real book 1")
check("Real Book 1 não mistura com o New Real Book", any(v.startswith("Real Book 1 •") for v in t) and not any(v.startswith("New Real Book") for v in t), str(t[:14]))
sh(f"am force-stop {PKG}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(7)
for _ in range(6):
    if node(dump(), "Álbuns e songbooks", exact=True) is not None: break
    sh("input swipe 500 600 500 300 300"); time.sleep(1)
tap("Álbuns e songbooks", exact=True, wait=4); t = texts(); shot("album-lista")
check("navegar por álbum", all(x in t for x in ("New Real Book 2", "Real Book 1", "19100 Scanned Songs", "Meu Fichario")), str(t[:30]))
tap("New Real Book 2", exact=True, wait=3); t = texts()
check("abre as músicas do álbum", "Blue Bossa" in t and "Autumn Leaves" in t and "Moanin" not in t, str(t[:20]))
long_tap("Blue Bossa", wait=2.5); tap("Opções", wait=2); tap("Artista, álbum, tom…", exact=True, wait=2.5); hide_ime(); shot("album-detalhes")
t = texts()
check("detalhes vêm preenchidos", all(any(x == v for v in t) for x in ("Blue Bossa", "Joe Henderson", "New Real Book 2", "latin", "Cm", "140")), str(t[:30]))
tap("latin", exact=True, wait=1); sh("input keyevent KEYCODE_MOVE_END"); sh("input text x"); time.sleep(1); hide_ime()
tap("Gravar", exact=True, wait=4)
check("grava no nome do arquivo", "./jazz/Blue Bossa - Joe Henderson - New Real Book 2 - latinx - Cm - 140.pdf" in ls(T), str([x for x in ls(T) if "Bossa" in x]))
t = busca("alimony")
sh(f"am force-stop {PKG}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(7)
for _ in range(8):
    if node(dump(), "Artistas", exact=True) is not None: break
    sh(f"input swipe {W // 4} {H * 3 // 4} {W // 4} {H // 3} 400"); time.sleep(1.2)
tap("Artistas", exact=True, wait=4); t = texts(); shot("album-artistas")
check("'antiga' e 'Joseph Kosma': só o segundo é artista", "Joseph Kosma" in t and not any(v.lower() in ("antiga", "alimony", "19100") for v in t), str(t[:30]))
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "com.eduberigo" not in crash, crash[:400])
sh(f'rm -rf "{T}" /sdcard/Estante-Duplicadas /sdcard/Download/plano.txt')
print("==== FIM PLANO")
