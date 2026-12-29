"""Ler o cartão: começo e fim de cada livro primeiro, depois o resto; índice por inteiro; continua de onde parou; busca."""
exec(open("test/leitura.py", encoding="utf8").read().split('print("==== LEITURA")')[0])
print("==== CARTAO")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
src = open("test/leitura.py", encoding="utf8").read()
exec(src[src.index("def font(n):"):src.index('save("out/le/jazz')])
sh("sm set-virtual-disk true"); time.sleep(6)
disk = sh("sm list-disks").strip().splitlines()
sh(f"sm partition {disk[-1].strip()} public"); time.sleep(12)
vol = re.search(r"public:\S+ mounted (\S+)", sh("sm list-volumes all"))
CARD = f"/storage/{vol.group(1)}"; R = f"{CARD}/chalezinho"
print("   cartão:", CARD)
shutil.rmtree("out/ct", ignore_errors=True)


def index():
    im = Image.new("L", (1240, 1754), 255); d = ImageDraw.Draw(im); d.text((420, 90), "CONTENTS", fill=0, font=font(48))
    for k, (n, p) in enumerate((("Autumn Leaves", 6), ("Yesterday", 20), ("Misty", 27))): d.text((150, 260 + k * 90), n, fill=0, font=font(34)); d.text((620, 260 + k * 90), str(p), fill=0, font=font(34))
    return im


B = "0123 - Livro Teste, O"
for i in range(1, 35):
    im = index() if i == 3 else page({6: "Autumn Leaves", 20: "Yesterday", 27: "Misty"}.get(i), foot=str(i), lyric="palavra miolo" if i == 17 else None)
    save(f"out/ct/pop/{B}_Page_{i:02d}.jpg", im)
save("out/ct/pop/Solta Rara1.jpg", page("Solta Rara")); save("out/ct/pop/Solta Rara2.jpg", page(None, foot="2"))
save("out/ct/jazz/Livro PDF.pdf", *[page("Pagina %d" % i) for i in range(1, 4)])
os.makedirs("out/ct/x", exist_ok=True); open("out/ct/x/ruim.jpg", "wb").write(b"nada")
sh(f"mkdir -p {R}"); adb("push", "out/ct/.", R, timeout=300)
T = f"{A}/teste leitura"; shutil.rmtree("out/le", ignore_errors=True); save("out/le/Minha.pdf", page("Yesterday")); sh(f'rm -rf "{T}"'); adb("push", "out/le/.", T)
antes = ls(R)
TSV = f"{FILES}/leitura-cartao.tsv"
sh(f"rm -f {TSV} {FILES}/leitura-paginas.tsv {FILES}/../databases/textos.db*")


def rows(): return [l.split("\t") for l in sh(f"cat {TSV} 2>/dev/null").split("\n") if l.strip()]


sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{T}|{R}"'); time.sleep(12)
check("abre", cfg("Ler as páginas")); t = texts(); shot("cartao-inicio")
check("oferece o cartão à parte", "Ler o cartão" in t and "Enviar a leitura do cartão…" in t, str(t))
tap("Ler o cartão", exact=True, wait=4); viu = False
for _ in range(90):
    t = texts(); viu = viu or any(v.startswith("Cartão, etapa 1 de 2") for v in t); r = rows()
    if len(r) >= 8: break
    time.sleep(1)
shot("cartao-etapa1"); tap("Parar", exact=True, wait=3); r1 = rows()
check("mostra a etapa 1", viu)
miolo = [f"_Page_{i:02d}.jpg" for i in range(16, 20)]
check("começo e fim primeiro", len(r1) >= 8 and not any(x[0].endswith(tuple(miolo)) or "Solta" in x[0] for x in r1), str([x[0][-14:] for x in r1]))
tap("Ler o cartão", exact=True, wait=4)
for _ in range(120):
    t = texts()
    if "Pronto" in t: break
    time.sleep(3)
shot("cartao-pronto"); r = rows()
check("terminou; a imagem ruim não para o resto", "Pronto" in t and any("1 não abriram" in v for v in t), str(t))
ks = [(x[0], x[1]) for x in r]
check("cada página uma vez, sem repetir as de antes de parar", len(ks) == len(set(ks)) and sum(x[0].endswith(".jpg") and x[1] == "0" for x in r) == 37 and sum(x[0].endswith(".pdf") and x[1] in "123" for x in r) == 3, str(len(r)))
g = {x[0].split("/")[-1]: x for x in r if x[1] == "0"}
i3 = g.get(f"{B}_Page_03.jpg", [""] * 9)
check("índice: sem pauta, com o texto todo e as páginas", i3[4] == "0" and "Autumn Leaves" in i3[8] and "20" in i3[8] and "27" in i3[8], str(i3))
i20 = g.get(f"{B}_Page_20.jpg", [""] * 9)
check("começo de música: título no alto e pautas", "yesterday" in i20[6].lower() and i20[4] == "8" and i20[8] == "", str(i20))
tap("Enviar a leitura…", exact=True, wait=5); sh("input keyevent 4"); time.sleep(2)
adb("pull", "/sdcard/Documents/Estante/Estante - leitura do cartao.zip", "out/cartao.zip")
z = zipfile.ZipFile("out/cartao.zip").read("cartao.tsv").decode("utf8").splitlines()
check("zip com tudo", len(z) == len(r) + 1 and z[0].startswith("caminho\tpagina"), str(len(z)))
check("nenhum arquivo mudou no cartão", ls(R) == antes)
tap("OK", exact=True, wait=2); tap("Ler o cartão", exact=True, wait=8); t = texts()
check("de novo: nada para ler", any("Não há página nova" in v for v in t) and len(rows()) == len(r), str(t))
tap("OK", exact=True, wait=2); tap("Começar a ler", exact=True, wait=12); t = texts()
check("a leitura da memória interna não pega o cartão", any(v.startswith("1 arquivos lidos") for v in t), str(t))
sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --es buscar "yesterday"'); time.sleep(9)
tap("Texto das páginas", exact=True, wait=4); t = texts(); shot("cartao-busca")
a = next((i for i, v in enumerate(t) if v.startswith("Minha")), -1); b = next((i for i, v in enumerate(t) if "_Page_20" in v), -1)
check("busca no texto: memória interna antes, cartão depois", 0 <= a < b, str(t[:30]))
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "com.eduberigo" not in crash, crash[:600])
sh(f'rm -rf "{T}" "{R}"')
print("==== FIM CARTAO")
