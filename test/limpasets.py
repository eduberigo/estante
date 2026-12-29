"""Plano que exclui, junta e renomeia setlists, com desfazer."""
exec(open("test/plano.py", encoding="utf8").read().split('print("==== PLANO")')[0])
print("==== LIMPASETS")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
K = "Pastas (cópias separadas)"
G2 = f"{C}/Garota de Ipanema - Tom Jobim - X - brasil bossa - F - 130.pdf"


def st(i, n, f, *p):
    d = {"id": f"id{i}", "name": n, "items": [{"path": x} for x in p]}
    if f: d["folder"] = f
    return d


S0 = [st(1, "Meu set", None, P), st(2, "adele", K, P), st(3, "coldplay", K, G2), st(4, "jazz (sax)", K, P), st(5, "mpb", K, P), st(6, "mpb (2)", K, G2, P), st(7, "Gala", K, G2), st(8, "mpb antiga", K, G2)]


def sets():
    s = json.loads(sh(f"cat {FILES}/setlists.json")); return s if isinstance(s, list) else s.get("setlists", [])


sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{A}"'); time.sleep(8); sh(f"am force-stop {PKG}")
os.makedirs("out", exist_ok=True); open("out/setlists.json", "w", encoding="utf8").write(json.dumps(S0))
own = sh(f"stat -c %U:%G {FILES}").strip()
adb("push", "out/setlists.json", f"{FILES}/setlists.json"); sh(f"chown {own} {FILES}/setlists.json; chmod 600 {FILES}/setlists.json; restorecon {FILES}/setlists.json")
plano = "\n".join("\t".join(x) for x in (
    ("ESTANTE-PLANO", "1", "Limpar setlists"), ("raiz", A),
    ("apagar-setlist", K, "adele", "coldplay", "jazz (sax)", "nao tem"),
    ("juntar-setlist", K, "Piano trio - MPB", "Formações", "mpb"),
    ("juntar-setlist", K, "Gala - piano solo", "Piano solo", "Gala"),
)) + "\n"
open("out/plano.txt", "w", encoding="utf8").write(plano); adb("push", "out/plano.txt", "/sdcard/Download/plano.txt")
sh(f'am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -t text/plain -d "file:///sdcard/Download/plano.txt"'); time.sleep(8)
t = texts(); shot("sets-resumo")
check("resumo", any(v.startswith("Setlists: 3 saem e 3 viram 2") for v in t) and any(v.startswith("1 nomes de setlist") for v in t), str(t[:14]))
tap("Saem", wait=2); tap("Ficam", wait=2); t = texts(); shot("sets-aberto")
check("mostra quais", any(v.startswith("adele") for v in t) and any(v.startswith("Formações › Piano trio - MPB  (2)") for v in t), str(t[:24]))
check("nada mudou antes", len(sets()) == 8)
tap("Aplicar nos setlists", exact=True, wait=5); t = texts(); shot("sets-pronto")
check("aplicou", any("6 saíram e 2 ficaram" in v for v in t), str(t[:8]))
s = {x["name"]: x for x in sets()}
check("ficaram os certos", set(s) == {"Meu set", "mpb antiga", "Piano trio - MPB", "Gala - piano solo"}, str(list(s)))
check("juntou sem repetir, na pasta nova", [i["path"] for i in s["Piano trio - MPB"]["items"]] == [P, G2] and s["Piano trio - MPB"]["folder"] == "Formações")
tap("OK", exact=True, wait=2); shot("sets-antes-desfazer")
tap("Desfazer", exact=True, wait=2); tap("Desfazer plano", exact=True, wait=5); t = texts()
check("desfazer: tudo de volta", sorted((x["name"], x.get("folder"), len(x["items"])) for x in sets()) == sorted((x["name"], x.get("folder"), len(x["items"])) for x in S0) and any("6 setlists voltaram" in v for v in t), str([x["name"] for x in sets()]) + str(t[:6]))
tap("OK", exact=True, wait=2); sh("input keyevent 4"); time.sleep(2)
sh(f"am force-stop {PKG}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(7); shot("sets-inicio")
check("abre depois de reiniciar, com os 8", len(sets()) == 8)
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "com.eduberigo" not in crash, crash[:600])
sh("rm -f /sdcard/Download/plano.txt")
print("==== FIM LIMPASETS")
