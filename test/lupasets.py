"""As lupas (início, pasta e leitor) acham setlists pelo nome e pela pasta."""
exec(open("test/novas6.py", encoding="utf8").read().split('print("==== NOVAS 6")')[0])
import json, os
print("==== LUPA SETLISTS")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device"); adb("logcat", "-c", "-b", "crash")
FILES = f"/data/data/{PKG}/files"; os.makedirs("out", exist_ok=True)


import base64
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




snap = shot


def st(i, n, f, *p):
    d = {"id": f"id{i}", "name": n, "items": [{"path": x} for x in p]}
    if f: d["folder"] = f
    return d


def busca(q, wait=5):
    """Sempre do zero: abre pela lupa do Início e digita."""
    sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --es buscar "{q}"'); time.sleep(8 + wait - 5); hide_ime()
    return texts()


sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}"'); time.sleep(8); sh(f"am force-stop {PKG}")
own = sh(f"stat -c %U:%G {FILES}").strip()
s = [st(1, "Perfect e outras", None, P), st(2, "Coração", "Arquivos › Cantoras", P, G), st(3, "Friendship", None, G)] + [st(10 + i, f"Dia {i} - Set {i}", "Cruzeiro 7 dias", P) for i in range(1, 10)]
open("out/setlists.json", "w", encoding="utf8").write(json.dumps(s, ensure_ascii=False)); adb("push", "out/setlists.json", f"{FILES}/setlists.json")
sh(f"chown {own} {FILES}/setlists.json; chmod 600 {FILES}/setlists.json; restorecon {FILES}/setlists.json")

t = busca("perfect"); snap("lupa-1")
i = t.index("Setlists (1)") if "Setlists (1)" in t else -1
m = next((k for k, v in enumerate(t) if v.startswith("Partituras e pastas (")), -1)
check("acha pelo nome, antes das partituras", 0 <= i < m and "Perfect e outras" in t and "1 música" in t, str(t))
tap("Perfect e outras", exact=True, wait=3); t = texts()
check("tocar abre o setlist", "Setlists (1)" not in t and "Perfect e outras" in t and any("Perfect" in v and "outras" not in v for v in t), str(t[:25]))
t = busca("coracao")
check("sem acento", "Coração" in t and "2 músicas • Arquivos › Cantoras" in t, str(t))
t = busca("cantoras")
check("pela pasta do setlist", "Coração" in t, str(t))
t = busca("ship")
check("palavra inteira: não acha dentro de outra", "Friendship" not in t, str(t))
t = busca("cruz"); snap("lupa-2")
check("começo da palavra; muitos ficam recolhidos", "Setlists (9)" in t and "▸ Mais 4 setlists" in t and "Dia 1 - Set 1" in t and "Dia 9 - Set 9" not in t, str(t))
tap("▸ Mais 4 setlists", exact=True); t = texts(); check("mostrar todos", "Dia 6 - Set 6" in t and not any(v.startswith("▸ Mais") for v in t), str(t))
t = busca("cruzeiro dia 3"); check("pasta + nome", "Setlists (1)" in t and "Dia 3 - Set 3" in t, str(t))

# Em quais setlists a partitura está: na busca, na pré-visualização e no leitor
nomes = ["Coração"] + [f"Dia {i} - Set {i}" for i in range(1, 10)] + ["Perfect e outras"]
t = busca("sheeran"); snap("lupa-em")
linha = next((v for v in t if v.startswith("Em 11 setlists: ")), "")
check("na busca: em quais setlists", linha == "Em 11 setlists: " + ", ".join(nomes), str(t))
tap("Em 11 setlists: ", wait=2.5); t = texts(); snap("lupa-em-lista")
check("tocar mostra a lista", "Em 11 setlists" in t and "Coração" in t and "2 músicas • Arquivos › Cantoras" in t, str(t))
tap("Coração", exact=True, wait=3); t = texts()
check("e abre o escolhido", "▶ Tocar" in t and "Coração" in t and "Em 11 setlists" not in t, str(t[:20]))
check("fora da busca a lista não fica carregada", not any(v.startswith("Em 11 setlists: ") for v in t), str(t))

busca("perfect e outras"); tap("Perfect e outras", exact=True, wait=3); tap("▶ Tocar", wait=5)


def barras():
    if node(dump(), "Âncoras") is None:
        sh(f"input tap {W // 2} {H // 2}"); time.sleep(2)


barras(); t = texts(); snap("lupa-leitor")
check("leitor: botão com a quantidade", "☰ Setlists (11)" in t, str(t))
tap("☰ Setlists (11)", exact=True, wait=2.5); t = texts(); snap("lupa-leitor-lista")
check("leitor: lista", "Em 11 setlists" in t and "Dia 1 - Set 1" in t, str(t))
tap("Fechar", exact=True, wait=2); barras()
ok = tap("Buscar outra música", wait=3); type_text("coracao"); time.sleep(3); t = texts(); snap("lupa-3")
check("lupa do leitor também acha setlists", ok and "Setlists (1)" in t and "Coração" in t, str(t))
tap("Coração", exact=True, wait=3); t = texts(); check("e abre", "▶ Tocar" in t and "Coração" in t, str(t[:20]))
tap("▶ Tocar", wait=5); barras(); tap("☰ Setlists (", wait=2.5); tap("Dia 3 - Set 3", exact=True, wait=3); t = texts()
check("do leitor para outro setlist", "Dia 3 - Set 3" in t and "▶ Tocar" in t, str(t[:20]))
crash = adb("logcat", "-d", "-b", "crash"); check("sem travamento", "com.eduberigo" not in crash, crash[:500])
print("==== FIM LUPA SETLISTS")
