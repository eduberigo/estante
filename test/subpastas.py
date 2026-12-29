"""Pastas de setlists dentro de pastas: criar, mover, recolher, renomear, apagar, escolher setlist lá dentro, plano antigo."""
exec(open("test/novas6.py", encoding="utf8").read().split('print("==== NOVAS 6")')[0])
import json, os
print("==== SUBPASTAS")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
FILES = f"/data/data/{PKG}/files"


def snap(n):
    os.makedirs("out", exist_ok=True)
    open(f"out/{n}.png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def st(i, n, f, *p):
    d = {"id": f"id{i}", "name": n, "items": [{"path": x} for x in p]}
    if f: d["folder"] = f
    return d


def sets():
    return {x["name"]: x.get("folder") for x in json.loads(sh(f"cat {FILES}/setlists.json"))}


def pastas():
    return json.loads(sh(f"cat {FILES}/setlist-pastas.json"))


def put(name, obj):
    open(f"out/{name}", "w", encoding="utf8").write(json.dumps(obj, ensure_ascii=False))
    adb("push", f"out/{name}", f"{FILES}/{name}")
    sh(f"chown {own} {FILES}/{name}; chmod 600 {FILES}/{name}; restorecon {FILES}/{name}")


def left(want):
    n = node(dump(), want, True)
    return int(re.findall(r"\d+", n.get("bounds"))[0]) if n is not None else -1


def opts(name, item):
    tap(f"Opções da pasta {name}", exact=True, wait=1.5)
    return tap(item, exact=True, wait=2)


sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}"'); time.sleep(8); sh(f"am force-stop {PKG}")
os.makedirs("out", exist_ok=True)
own = sh(f"stat -c %U:%G {FILES}").strip()
put("setlists.json", [st(1, "Todo dia", None, P), st(2, "Noivos A", "Casamentos", P, G), st(3, "Noivos B", "Casamentos", G),
                      st(4, "Cantora X", "Cantoras", P), st(5, "Set 1", "Navio", P)])
put("setlist-pastas.json", ["Navio", "Casamentos", "Cantoras"])
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(8); scroll_top()
t = texts(); snap("sub-0")
check("começa como antes: 3 pastas soltas", all(v in t for v in ("Navio  (1)", "Casamentos  (2)", "Cantoras  (1)")), str(t[:30]))

tap("Casamentos  (2)", exact=True, wait=1.5)
check("Casamentos recolhida", "Noivos A" not in texts())
opts("Casamentos", "Mover para outra pasta…"); t = texts(); snap("sub-mover")
check("mover não oferece a própria pasta", "○ Navio  (1)" in t and not any("Casamentos  (" in v for v in t if v.startswith(("○", "●"))), str(t))
tap("+ Nova pasta…", exact=True, wait=2); type_text("Arquivos"); tap("OK", exact=True, wait=2.5)
check("mover para pasta criada na hora", sets()["Noivos A"] == "Arquivos › Casamentos" and "Arquivos" in pastas(), str(sets()) + str(pastas()))
t = texts(); snap("sub-1")
check("pasta de fora conta os de dentro", "Arquivos  (2)" in t and "Casamentos  (2)" in t, str(t[:30]))
check("a pasta movida continua recolhida", "Noivos A" not in t)
check("recuo da pasta de dentro", left("Casamentos  (2)") > left("Arquivos  (2)") > 0)
opts("Cantoras", "Mover para outra pasta…"); tap("○ Arquivos  (2)", exact=True, wait=2.5)
check("mover para pasta que já existe", sets()["Cantora X"] == "Arquivos › Cantoras", str(sets()))
tap("Arquivos  (3)", exact=True, wait=1.5); t = texts(); snap("sub-2")
check("recolher Arquivos esconde tudo; o resto fica à mão", not any(v.startswith(("Casamentos", "Cantoras", "Cantora X", "Noivos")) for v in t) and "Navio  (1)" in t and "Todo dia" in t, str(t[:30]))
tap("Arquivos  (3)", exact=True, wait=1.5)

opts("Arquivos", "Nova pasta aqui dentro…"); type_text("Eventos"); tap("OK", exact=True, wait=2.5)
check("nova pasta dentro", "Arquivos › Eventos" in pastas() and "Eventos  (0)" in texts(), str(pastas()))
opts("Eventos", "Nova pasta aqui dentro…"); type_text("2026"); tap("OK", exact=True, wait=2.5)
check("terceiro nível", "Arquivos › Eventos › 2026" in pastas(), str(pastas()))
long_tap("Todo dia", exact=True, wait=2); tap("Pasta", exact=True, wait=2); t = texts(); snap("sub-arvore")
check("escolher pasta mostra a árvore", "○ 2026  (0)" in t and "● Sem pasta" in t, str(t))
tap("○ Arquivos  (3)", exact=True, wait=2.5); t = texts(); snap("sub-3")
check("setlist solto dentro de pasta com subpastas", sets()["Todo dia"] == "Arquivos" and 'Soltos em "Arquivos"' in t, str(sets()))

opts("Arquivos", "Mover para outra pasta…"); t = texts()
check("não deixa pôr dentro de si mesma", not any("Eventos" in v for v in t if v.startswith(("○", "●"))), str(t))
tap("Cancelar", exact=True, wait=1.5)
opts("Arquivos", "Renomear pasta…"); sh("input keyevent " + " ".join(["67"] * 12)); time.sleep(0.5); type_text("Guardados"); tap("OK", exact=True, wait=2.5)
check("renomear a de fora leva as de dentro", sets() == {"Todo dia": "Guardados", "Noivos A": "Guardados › Casamentos", "Noivos B": "Guardados › Casamentos", "Cantora X": "Guardados › Cantoras", "Set 1": "Navio"}
      and "Guardados › Eventos › 2026" in pastas() and not any("Arquivos" in p for p in pastas()), str(sets()) + str(pastas()))
opts("Eventos", "Renomear pasta…"); sh("input keyevent " + " ".join(["67"] * 12)); time.sleep(0.5); type_text("Cantoras"); tap("OK", exact=True, wait=2.5)
check("nome repetido no mesmo lugar é recusado", "Guardados › Eventos" in pastas() and "Eventos  (0)" in texts(), str(pastas()))

sh(f"am force-stop {PKG}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(7); scroll_top(); t = texts(); snap("sub-4")
check("continua igual depois de reiniciar", "Guardados  (4)" in t and "Cantoras  (1)" in t and "Noivos A" not in t, str(t[:30]))

# Plano feito com o nome antigo da pasta, antes de ela ir para dentro de outra
plano = "\n".join("\t".join(x) for x in (
    ("ESTANTE-PLANO", "1", "Plano velho"), ("raiz", A), ("juntar-setlist", "Casamentos", "Noivos C", "Casamentos", "Noivos B"),
    ("musica", "Noivos D", "Cantoras", P))) + "\n"
open("out/plano.txt", "w", encoding="utf8").write(plano); adb("push", "out/plano.txt", "/sdcard/Download/plano.txt")
sh(f'am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -t text/plain -d "file:///sdcard/Download/plano.txt"'); time.sleep(8)
tap("Aplicar nos setlists", exact=True, wait=5); snap("sub-plano"); s = sets()
check("plano antigo acha a pasta que mudou de lugar", s.get("Noivos C") == "Guardados › Casamentos" and s.get("Noivos D") == "Guardados › Cantoras" and "Noivos B" not in s, str(s))
tap("OK", exact=True, wait=2); tap("Desfazer", exact=True, wait=2); tap("Desfazer plano", exact=True, wait=5)
check("desfazer o plano", sets().get("Noivos B") == "Guardados › Casamentos" and "Noivos C" not in sets(), str(sets()))
tap("OK", exact=True, wait=2); sh("input keyevent 4"); time.sleep(2)

opts("Cantoras", "Mover para outra pasta…"); tap("○ Fora das pastas", exact=True, wait=2.5)
check("tirar de dentro", sets()["Cantora X"] == "Cantoras", str(sets()))
opts("Guardados", "Apagar pasta…"); tap("Apagar pasta", exact=True, wait=2.5)
s = sets(); t = texts(); snap("sub-5")
check("apagar a de fora: tudo continua, um nível acima", s["Noivos A"] == "Casamentos" and s["Todo dia"] is None and "Eventos › 2026" in pastas() and not any("Guardados" in p for p in pastas()), str(s) + str(pastas()))

# Adicionar partitura a um setlist que está numa pasta dentro de outra
opts("Casamentos", "Mover para outra pasta…"); tap("○ Eventos  (0)", exact=True, wait=2.5)
long_tap("Navio  (1)", exact=True, wait=1.5); tap("Fechar", exact=True, wait=1)
tap("Set 1", exact=True, wait=3); r = dump(); n = node(r, "Perfect")
if n is not None:
    x, y = center(n); sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(2)
tap("Copiar para…", exact=True, wait=2); t = texts(); snap("sub-copiar")
check("copiar para: mostra as pastas de fora", "Eventos" in t and "Casamentos" not in t, str(t))
tap("Eventos", exact=True, wait=1.5); tap("Casamentos", exact=True, wait=1.5); t = texts()
check("entra na pasta de dentro", "Setlists › Eventos › Casamentos" in t and "Noivos B" in t, str(t))
tap("Voltar para Eventos", exact=True, wait=1.5)
check("voltar sobe um nível só", "Setlists › Eventos" in texts())
tap("Casamentos", exact=True, wait=1.5); tap("Noivos B", exact=True, wait=2.5)
b = next(x for x in json.loads(sh(f"cat {FILES}/setlists.json")) if x["name"] == "Noivos B")
check("adicionou lá dentro", [i["path"] for i in b["items"]] == [G, P], str(b))
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "com.eduberigo" not in crash, crash[:600])
sh("rm -f /sdcard/Download/plano.txt")
print("==== FIM SUBPASTAS")
