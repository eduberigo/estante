"""Ler as páginas: partitura x cifra, título na folha; plano com setlist montado música por música."""
exec(open("test/plano.py", encoding="utf8").read().split('print("==== PLANO")')[0].replace('CFG_ITEMS = (', 'CFG_ITEMS = ("Ler as páginas", ', 1))
from PIL import Image, ImageDraw, ImageFont
print("==== LEITURA")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
T = f"{A}/teste leitura"
shutil.rmtree("out/le", ignore_errors=True)


def font(n):
    for p in ("/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf", "/usr/share/fonts/truetype/liberation/LiberationMono-Regular.ttf"):
        if os.path.exists(p):
            return ImageFont.truetype(p, n)
    return ImageFont.load_default(n)


def page(title, n=8, foot=None, ang=0, lyric=None):
    im = Image.new("L", (1240, 1754), 255); d = ImageDraw.Draw(im)
    if title: d.text((380, 60), title, fill=0, font=font(48))
    for s in range(n):
        y = 260 + s * 170
        for k in range(5): d.line((90, y + k * 13, 1150, y + k * 13), fill=0, width=2)
        for k in range(9): d.ellipse((160 + k * 110, y + 14 + (k * 7) % 30, 178 + k * 110, y + 28 + (k * 7) % 30), fill=0); d.line((177 + k * 110, y - 20, 177 + k * 110, y + 20), fill=0, width=2)
    if lyric: d.text((160, 260 + 170 + 80), lyric, fill=0, font=font(30))
    if foot: d.text((600, 1690), foot, fill=0, font=font(26))
    return im.rotate(ang, fillcolor=235) if ang else im


def chords(title):
    im = Image.new("L", (1240, 1754), 255); d = ImageDraw.Draw(im)
    d.text((80, 60), title, fill=0, font=font(48))
    for k in range(10):
        d.text((80, 220 + k * 110), "C      Am7     F/A    G7", fill=0, font=font(28)); d.text((80, 262 + k * 110), "Uma linha de letra para cantar aqui", fill=0, font=font(28))
    return im


def save(path, *ims):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    ims[0].save(path, save_all=True, append_images=ims[1:]) if path.endswith("pdf") else ims[0].save(path)


save("out/le/jazz/Nome Errado.pdf", page("Blue Bossa"), page(None, foot="2"))
save("out/le/jazz/Torta.pdf", page("Solar", ang=1.3))
save("out/le/cantoras/Trem Bala.pdf", chords("Trem Bala"))
save("out/le/cantoras/foto.jpg", page("Misty"))
save("out/le/songbooks/Livro Um.pdf", page("Songbook"), page("Primeira"), page("Terceira", lyric="Yes - ter - day all my trou - bles"), page("Quarta"), page("Final"))
save("out/le/a/Cópia de Perfect.pdf", page("Perfect")); save("out/le/a/Solo 01.jpg", page("Solo"))
os.makedirs("out/le/x", exist_ok=True); open("out/le/x/estragado.pdf", "wb").write(b"%PDF-1.4 nada")
sh(f'rm -rf "{T}"'); adb("push", "out/le/.", T, timeout=200)
antes = ls(T)
sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{T}"'); time.sleep(10)
check("abre pela configuração", cfg("Ler as páginas")); shot("leitura-inicio")
tap("Começar a ler", exact=True, wait=5)
for _ in range(60):
    t = texts()
    if "Pronto" in t: break
    time.sleep(3)
shot("leitura-pronta")
check("terminou", "Pronto" in t and any("não abriram" in v and v.count("1 ") for v in t), str(t[:12]))
R = [l.split("\t") for l in sh(f"cat {FILES}/leitura-paginas.tsv").split("\n") if l.strip()]
tap("Enviar a leitura…", exact=True, wait=5); shot("leitura-enviar")
sh("input keyevent 4"); time.sleep(2)
adb("pull", "/sdcard/Documents/Estante/Estante - leitura das paginas.zip", "out/leitura.zip")
try:
    z = zipfile.ZipFile("out/leitura.zip").read("leitura.tsv").decode("utf8").splitlines()
except Exception as e:
    z = []; print("   sem zip", e)
for l in z: print("   ", l[:260])
g = {l.split("\t")[1]: l.split("\t") for l in z[1:]}
f = lambda n, c: (g.get(n) or [""] * 11)[c]
check("partitura reconhecida, com 2 páginas", f("Nome Errado.pdf", 4) == "partitura" and f("Nome Errado.pdf", 3) == "2" and f("Nome Errado.pdf", 5) == "8", str(g.get("Nome Errado.pdf")))
check("lê o título da folha", "blue bossa" in f("Nome Errado.pdf", 7).lower())
check("folha torta", f("Torta.pdf", 4) == "partitura" and "solar" in f("Torta.pdf", 7).lower())
check("cifra separada de partitura", f("Trem Bala.pdf", 4) == "cifra" and f("Trem Bala.pdf", 5) == "0")
check("imagem", f("foto.jpg", 4) == "partitura" and "misty" in f("foto.jpg", 7).lower())
check("nenhum arquivo mudou", ls(T) == antes)
sh("input keyevent 4"); time.sleep(1)
import sqlite3
for x in ("", "-wal", "-shm"): adb("pull", f"/data/data/{PKG}/databases/textos.db{x}", f"out/textos.db{x}")
try:
    q = sqlite3.connect("out/textos.db")
    for l in q.execute("SELECT caminho, pagina, corpo, pg.junto FROM pg JOIN doc ON doc.id=pg.doc JOIN txt ON txt.docid=pg.id ORDER BY 1, 2").fetchall(): print("    TXT", repr(l)[:300])
except Exception as e: print("    banco:", e)
print(adb("logcat", "-d", "-s", "Estante:W")[-1500:])
# --- busca pelo texto das páginas
sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --es buscar "yesterday"'); time.sleep(8)
t = texts(); check("sem o texto das páginas, nada", not any("Livro Um" in v for v in t), str(t[:14]))
tap("Texto das páginas", exact=True, wait=3); t = texts(); shot("texto-busca"); print(adb("logcat", "-d", "-s", "Estante:E")[-1500:])
check("acha a letra separada em sílabas e diz a página", any(v.startswith("Livro Um") for v in t) and any(v.startswith("p. 3") for v in t), str(t[:24]))
hide_ime(); tap("Livro Um", wait=3); shot("texto-previa"); t = texts()
check("prévia já na página 3", any(re.search(r"\b3 ?/ ?5\b|3 de 5", v) for v in t), str([v for v in t if "5" in v][:8]))
tap("Livro Um", wait=5); shot("texto-leitor"); t = texts()
if not any("p. 3" in v for v in t):
    sh(f'input tap {W // 2} {H // 2}'); time.sleep(2); t = texts()
check("abre na página, com a faixa da busca", any('"yesterday"' in v and "p. 3" in v for v in t), str(t[:14]))
sh("input keyevent 4"); time.sleep(2)
# --- busca dentro da partitura aberta, ainda não lida
sh(f"rm -f {FILES}/leitura-paginas.tsv {FILES}/../databases/textos.db*"); sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity --es abrir "{T}/songbooks/Livro Um.pdf"'); time.sleep(7)
sh(f"input tap {W // 2} {H // 2}"); time.sleep(2)
check("botão no leitor", tap("🔎 Buscar no texto", exact=True, wait=3))
sh('input text "troubles"'); time.sleep(10); hide_ime(); time.sleep(6); t = texts(); shot("leitor-busca")
check("lê na hora e acha", "1 lugar" in t and any(v.startswith("p. 3") for v in t), str(t[:14]))
tap("p. 3", wait=4); t = texts(); shot("leitor-achou")
check("vai para a página", any('"troubles"' in v and "p. 3" in v for v in t), str(t[:12]))
check("fecha a busca", tap("✕", exact=True, wait=2) and not any('"troubles"' in v for v in texts()))
sh("input keyevent 4"); time.sleep(2)
for _ in range(1):
    cfg("Ler as páginas"); tap("Começar a ler", exact=True, wait=40); sh("input keyevent 4"); time.sleep(2)
# --- plano: setlist montado música por música; nomes simplificados na lista de livros
plano = "\n".join("\t".join(x) for x in (
    ("ESTANTE-PLANO", "1", "Casamento geral"), ("raiz", T),
    ("musica", "Casamento", "Casamentos", "jazz/Nome Errado"), ("musica", "Casamento", "Casamentos", "cantoras/Trem Bala"), ("musica", "Casamento", "Casamentos", "nao/existe"),
    ("arquivo", "jazz/Nome Errado", "jazz/Blue Bossa"), ("arquivo", "a/Perfect cópia de", "pop rock/Perfect"),
)) + "\n"
open("out/plano.txt", "w", encoding="utf8").write(plano); adb("push", "out/plano.txt", "/sdcard/Download/plano.txt")
sh(f'am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -t text/plain -d "file:///sdcard/Download/plano.txt"'); time.sleep(6)
t = texts(); shot("leitura-plano")
check("resumo com 2 mudanças e 1 setlist", any(v.startswith("2 mudanças") for v in t) and any(v.startswith("1 setlist novo") for v in t), str(t[:10]))
tap("Aplicar 2 mudanças", exact=True, wait=6); t = texts()
d = ls(T); check("renomeou, também o nome simplificado", "./jazz/Blue Bossa.pdf" in d and "./pop rock/Perfect.pdf" in d, str(d))
s = json.loads(sh(f"cat {FILES}/setlists.json")); s = s if isinstance(s, list) else s.get("setlists", [])
c = [x for x in s if x.get("name") == "Casamento"]
check("setlist geral com as 2 músicas, no nome novo", len(c) == 1 and c[0].get("folder") == "Casamentos" and [i["path"].split("/")[-1] for i in c[0]["items"]] == ["Blue Bossa.pdf", "Trem Bala.pdf"], str(c)[:300])
tap("OK", exact=True, wait=2); sh("input keyevent 4"); time.sleep(1)
# --- de novo: nada para ler, mesmo com o arquivo renomeado
cfg("Ler as páginas"); tap("OK", exact=True, wait=2); tap("Começar a ler", exact=True, wait=5); n1 = sh(f"cat {FILES}/leitura-paginas.tsv | wc -l").strip()
check("não lê de novo o que já leu", n1 == str(len(R)), f"{n1} x {len(R)}")
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "com.eduberigo" not in crash, crash[:600])
sh(f'rm -rf "{T}" /sdcard/Download/plano.txt')
print("==== FIM LEITURA")
