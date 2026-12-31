"""Substituir uma música do setlist por outra versão ou outra música."""
exec(open("test/lupasets.py", encoding="utf8").read().split("sh(f'am start -n {PKG}/.MainActivity --ez limpar")[0].replace("LUPA SETLISTS", "SUBSTITUIR"))
V = f"{C}/Perfect (Lorenza, violino) - Ed Sheeran.pdf"
F = f"{C}/Perfect Day - Lou Reed.pdf"
D = f"{C}/Dont Know Why - Norah Jones.pdf"
for x in (V, F, D): sh(f'cp "{P}" "{x}"')
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{C}"'); time.sleep(10); sh(f"am force-stop {PKG}")
own = sh(f"stat -c %U:%G {FILES}").strip()
s = [{"id": "a", "name": "Casamento Teste", "items": [{"path": G}, {"path": P, "name": "Perfect (entrada)"}, {"path": G}]}]
open("out/setlists.json", "w", encoding="utf8").write(json.dumps(s, ensure_ascii=False)); adb("push", "out/setlists.json", f"{FILES}/setlists.json")
sh(f"chown {own} {FILES}/setlists.json; chmod 600 {FILES}/setlists.json; restorecon {FILES}/setlists.json")


def itens():
    return [(i["path"].split("/")[-1], i.get("name")) for i in json.loads(sh(f"cat {FILES}/setlists.json"))[0]["items"]]


def nome(p): return p.split("/")[-1]


def tem(t, x): return any(v == nome(x)[:-4] for v in t)


def usar(p, wait=2):
    """Botão "Usar" da linha desta partitura."""
    r = dump(); n = node(r, nome(p)[:-4], True)
    if n is None: print("   (não achei a linha)", p); return False
    y = center(n)[1]
    b = [m for m in r.iter("node") if (m.get("text") or "") == "Usar"]
    if not b: return False
    m = min(b, key=lambda m: abs(center(m)[1] - y)); x, y = center(m); sh(f"input tap {x} {y}"); time.sleep(wait); return True


def limpa(txt):
    tap("Apagar a busca", exact=True, wait=1); tap("Nome da música…", wait=1); sh(f'input text "{txt}"'); time.sleep(3); hide_ime()


busca("casamento teste"); tap("Casamento Teste", exact=True, wait=3)
n = node(dump(), "Perfect (entrada)", True); x, y = center(n); sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(2); t = texts(); snap("sub-1")
check("um toque na barra da seleção", "Substituir" in t, str(t))
tap("Substituir", exact=True, wait=5); t = texts(); snap("sub-2")
check("abre com o nome da música já escrito", "Substituir: Perfect (entrada)" in t and "Perfect" in t and 'Música 2 de "Casamento Teste"' in t, str(t))
check("todas as versões, título igual antes", tem(t, V) and tem(t, P) and tem(t, F) and max(t.index(nome(V)[:-4]), t.index(nome(P)[:-4])) < t.index(nome(F)[:-4]), str(t))
check("a atual marcada", "✓ atual" in t, str(t))
tap(nome(V)[:-4], exact=True, wait=3); t = texts(); snap("sub-3")
check("ver antes de trocar", "Usar esta" in t and itens()[1][0] == nome(P), str(t))
tap("Usar esta", exact=True, wait=1.5); t = texts(); snap("sub-4")
check("troca na mesma posição; mesmo título mantém o nome dado", itens() == [(nome(G), None), (nome(V), "Perfect (entrada)"), (nome(G), None)], str(itens()))
check("aviso com desfazer, no setlist", "Desfazer" in t and "Perfect (entrada)" in t, str(t))
tap("Desfazer", exact=True, wait=2); check("desfazer", itens()[1] == (nome(P), "Perfect (entrada)"), str(itens()))
n = node(dump(), "Perfect (entrada)", True); x, y = center(n); sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(2); tap("Substituir", exact=True, wait=4)
limpa("don%st"); t = texts(); check("busca mudada (apóstrofo não atrapalha)", tem(t, D), str(t))
limpa("garota%sipanemma"); t = texts(); snap("sub-5"); check("nome com erro: mostra parecidas", tem(t, G) and any("parecidas" in v for v in t), str(t))
limpa("know"); ok = usar(D); check("música totalmente diferente: sai o nome antigo", ok and itens()[1] == (nome(D), None), str(itens()))
# Tocando: troca sem sair da partitura
time.sleep(9); tap("▶ Tocar", wait=5)
sh(f"input tap {W // 2} {H // 2}"); time.sleep(2); t = texts(); snap("sub-6")
check("no leitor: botão na barra", "⇄ Substituir" in t, str(t))


def barras():
    if node(dump(), "Âncoras") is None: sh(f"input tap {W // 2} {H // 2}"); time.sleep(2)


barras(); tap("⏭", exact=True, wait=3); barras()
tap("⇄ Substituir", exact=True, wait=5); t = texts(); check("busca abre com o título, não com o artista", "Dont Know Why" in t and "Norah Jones" not in t, str(t)); tap("Cancelar a troca", exact=True, wait=2)
barras(); tap("⏭", exact=True, wait=3); barras()
t = texts(); check("na terceira música", any(v.startswith("Casamento Teste • música 3 de 3") for v in t), str(t))
tap("⇄ Substituir", exact=True, wait=5); t = texts(); check("leitor: já procurando", "Substituir: " + nome(G)[:-4] in t and 'Música 3 de "Casamento Teste"' in t, str(t))
limpa("perfect"); usar(V, 1.5); t = texts(); snap("sub-7")
check("troca só a que está tocando", [i[0] for i in itens()] == [nome(G), nome(D), nome(V)], str(itens()))
check("a nova abre na hora, com desfazer", "Desfazer" in t and any(v.startswith("3/3") for v in t), str(t))
tap("Desfazer", exact=True, wait=2); check("desfazer no leitor", [i[0] for i in itens()] == [nome(G), nome(D), nome(G)], str(itens()))
sh(f"input tap {W // 2} {H // 2}"); time.sleep(2); t = texts(); check("volta a anterior", nome(G)[:-4] in t, str(t))
sh(f'am force-stop {PKG}'); sh(f'am start -n {PKG}/.MainActivity --es abrir "{P}"'); time.sleep(7); sh(f"input tap {W // 2} {H // 2}"); time.sleep(2)
check("fora de setlist não aparece", "⇄ Substituir" not in texts() and "＋ Setlist" in texts(), str(texts()))
# Celular: a partitura abre por cima da lista
sh(f"am force-stop {PKG}"); sh("wm size 1080x2340"); sh("wm density 420"); time.sleep(4)
busca("casamento teste"); tap("Casamento Teste", exact=True, wait=3)
n = node(dump(), nome(D)[:-4], False); x, y = center(n); sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(2); snap("sub-8")
ok = tap("Substituir", exact=True, wait=5); limpa("perfect"); snap("sub-9"); tap(nome(V)[:-4], exact=True, wait=3); t = texts(); snap("sub-10")
check("celular: ver por cima", ok and "Voltar aos resultados" in t and "Usar esta" in t, str(t))
sh("input keyevent 4"); time.sleep(2); t = texts(); check("celular: voltar mostra a lista", "Voltar aos resultados" not in t and tem(t, V), str(t))
usar(V); check("celular: troca", itens()[1][0] == nome(V), str(itens()))
sh("wm size reset"); sh("wm density reset")
crash = adb("logcat", "-d", "-b", "crash"); check("sem travamento", "com.eduberigo" not in crash, crash[:500])
print("==== FIM SUBSTITUIR")
