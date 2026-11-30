"""Imagens → PDF sem perda: confere resolução e bytes das imagens dentro dos PDFs gerados pelo app."""
import subprocess, time, os
PKG = "com.eduberigo.estante"
D = f"/sdcard/Android/data/{PKG}/files/semperda"


def adb(*a, timeout=120):
    return subprocess.run(["adb", *a], capture_output=True, timeout=timeout)


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


print("==== SEM PERDA")
# Imagens "de verdade" de partitura digitalizada: JPEG em cinza (1 cor), JPEG CMYK, PNG colorido, PNG preto e branco.
from PIL import Image, ImageDraw
os.makedirs("out/in", exist_ok=True)
def score(mode, size, fill):
    im = Image.new(mode, size, fill)
    d = ImageDraw.Draw(im)
    for i in range(12):
        y = 80 + i * (size[1] - 160) // 12
        for k in range(5):
            d.line([(60, y + k * 8), (size[0] - 60, y + k * 8)], fill=0 if mode in ("L", "1") else (0, 0, 0) if mode == "RGB" else (0, 0, 0, 255), width=2)
    return im
score("L", (1240, 1754), 255).save("out/in/1-cinza.jpg", quality=80)
score("RGB", (1240, 1754), (255, 255, 255)).convert("CMYK").save("out/in/2-cmyk.jpg", quality=85)
score("RGB", (1000, 1400), (250, 245, 230)).save("out/in/3-cor.png")
score("1", (1240, 1754), 1).save("out/in/4-pb.png")
adb("shell", "rm -rf /sdcard/Partituras/semperda-in; mkdir -p /sdcard/Partituras/semperda-in")
for f in sorted(os.listdir("out/in")):
    adb("push", f"out/in/{f}", f"/sdcard/Partituras/semperda-in/{f}")
adb("shell", "logcat", "-c")
adb("shell", f"am force-stop {PKG}")
adb("shell", f"am start -n {PKG}/.MainActivity --ez semperda true")
done = False
for _ in range(60):
    time.sleep(3)
    log = adb("shell", "logcat", "-d", "-s", "ESTANTE_SEMPERDA").stdout.decode(errors="ignore")
    if "PRONTO" in log or "FALHOU" in log:
        done = True
        break
print(log[-1500:])
os.makedirs("out/sp", exist_ok=True)
for f in ["a.jpg", "b.png", "c.jpg", "salvar.pdf", "exportar.pdf", "juntar.pdf", "extras.pdf"]:
    adb("pull", f"{D}/{f}", f"out/sp/{f}")
from pypdf import PdfReader


def imgs(path):
    out = []
    r = PdfReader(path)
    for pg in r.pages:
        xo = pg["/Resources"].get("/XObject", {})
        for k in xo:
            o = xo[k].get_object()
            if o.get("/Subtype") == "/Image":
                out.append(o)
    return out


a = open("out/sp/a.jpg", "rb").read()
try:
    s = imgs("out/sp/salvar.pdf")
    check("Salvar PDF: JPEG entra com os mesmos bytes", s[0].get("/Filter") == "/DCTDecode" and s[0]._data == a, f"{s[0].get('/Width')}x{s[0].get('/Height')} {len(s[0]._data)} vs {len(a)} bytes")
    check("Salvar PDF: PNG cinza na resolução original, sem perda", (s[1]["/Width"], s[1]["/Height"]) == (2480, 3508) and s[1].get("/ColorSpace") == "/DeviceGray" and s[1].get("/Filter") == "/FlateDecode", f"{s[1]['/Width']}x{s[1]['/Height']} {s[1].get('/ColorSpace')} {s[1].get('/Filter')}")
    check("Salvar PDF: JPEG girado fica em pé e na resolução original", (s[2]["/Width"], s[2]["/Height"]) == (4000, 3000), f"{s[2]['/Width']}x{s[2]['/Height']}")
except Exception as e:
    check("Salvar PDF", False, str(e))
try:
    e = imgs("out/sp/exportar.pdf")
    check("Exportar (com recorte): imagem original intacta", e[0]._data == a, f"{e[0].get('/Width')}x{e[0].get('/Height')}")
except Exception as ex:
    check("Exportar", False, str(ex))
try:
    j = imgs("out/sp/juntar.pdf")
    check("Juntar em um PDF: JPEG intacto e PNG na resolução original", j[0]._data == a and (j[1]["/Width"], j[1]["/Height"]) == (2480, 3508), f"{len(j)} imagens")
    sz = os.path.getsize("out/sp/juntar.pdf"); orig = len(a) + os.path.getsize("out/sp/b.png")
    check("tamanho do PDF parecido com o das imagens", sz < orig * 2.5, f"PDF {sz // 1024} KB, imagens {orig // 1024} KB")
except Exception as ex:
    check("Juntar", False, str(ex))
# Desenha as páginas com o pdfium (o mesmo motor do leitor de PDF do Android): nenhuma pode sair em branco.
try:
    import pypdfium2 as pdfium
    for name in ["salvar.pdf", "juntar.pdf", "extras.pdf"]:
        doc = pdfium.PdfDocument(f"out/sp/{name}")
        res = []
        for i in range(len(doc)):
            # (página em branco = tudo branco; linhas finas ficam cinza-claro na redução, por isso < 245)
            img = doc[i].render(scale=1.0).to_pil().convert("L")
            px = list(img.getdata())
            dark = sum(1 for p in px if p < 245) / len(px)
            res.append(dark)
        check(f"{name}: todas as páginas aparecem (nada em branco)", all(d > 0.005 for d in res), " ".join(f"{d:.1%}" for d in res))
except Exception as e:
    check("desenhar as páginas", False, str(e))
print("==== FIM SEM PERDA")
