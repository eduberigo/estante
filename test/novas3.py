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


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


def ls():
    return sh(f'ls "{C}"')


print("==== DESFAZER E LIXEIRA")
sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}" --es pasta "{C}"')
time.sleep(6)
tap("Ver em lista")


def delete_garota():
    tap("Garota de Ipanema", long=True)
    tap("Opções", exact=True)
    tap("Apagar do aparelho")
    tap("Apagar", exact=True, wait=3)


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


# 1) apagar e desfazer pelo aviso
delete_garota()
check("apagar manda para a lixeira", G not in ls())
check("aviso com Desfazer", any(v == "Desfazer" for v in texts()))
tap("Desfazer", exact=True, wait=3)
check("Desfazer traz o arquivo de volta", G in ls())

# 2) apagar e desfazer pelo menu ⋮
delete_garota()
time.sleep(1)
check("Configurações têm Desfazer: apagar", cfg("Desfazer: apagar", wait=3))
check("Desfazer pelo menu traz de volta", G in ls())

# 3) apagar e restaurar pela Lixeira
delete_garota()
cfg("Lixeira…", wait=3)
t = texts()
check("Lixeira mostra o arquivo e de onde veio", any(G in v for v in t) and any("Casamentos" in v and v.startswith("de:") for v in t), str([v for v in t if v.startswith("de:")][:2]))
tap("Restaurar", exact=True, wait=3)
check("Restaurar devolve para a pasta de origem", G in ls())
tap("Fechar", exact=True)

# 4) copiar e desfazer
tap("Perfect", long=True)
tap("Opções", exact=True)
tap("Copiar para", wait=2)
tap("Colar em", wait=4)
c = ls()
check("copiar cria a cópia", "(2).pdf" in c, c.replace("\n", " | ")[:200])
tap("Desfazer", exact=True, wait=3)
c = ls()
check("Desfazer a cópia tira a cópia", "(2).pdf" not in c)

# 5) apagar de vez
delete_garota()
cfg("Lixeira…", wait=3)
tap("Apagar de vez", exact=True)
tap("Apagar de vez", exact=True, wait=3)
t = texts()
lix = sh('ls /sdcard/Estante-Lixeira')
check("Apagar de vez some da lixeira e do aparelho", G not in lix and not any(G in v for v in t), lix.replace("\n", " | ")[:200])
print("==== FIM DESFAZER E LIXEIRA")
