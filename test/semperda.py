"""Imagens → PDF sem perda: confere resolução e bytes das imagens dentro dos PDFs gerados pelo app."""
import subprocess, time, os
PKG = "com.eduberigo.estante"
D = f"/sdcard/Android/data/{PKG}/files/semperda"


def adb(*a, timeout=120):
    return subprocess.run(["adb", *a], capture_output=True, timeout=timeout)


def check(name, ok, extra=""):
    print(f"{'OK   ' if ok else 'FALHA'} {name}{(' — ' + extra) if extra else ''}", flush=True)


print("==== SEM PERDA")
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
for f in ["a.jpg", "b.png", "c.jpg", "salvar.pdf", "exportar.pdf", "juntar.pdf"]:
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
print("==== FIM SEM PERDA")
