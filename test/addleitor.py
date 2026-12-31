"""Adicionar a partitura aberta a um setlist, direto do leitor."""
exec(open("test/lupasets.py", encoding="utf8").read().split('t = busca("perfect"); snap')[0].replace("LUPA SETLISTS", "ADICIONAR NO LEITOR"))


def sets():
    return {s["name"]: [i["path"] for i in s["items"]] for s in json.loads(sh(f"cat {FILES}/setlists.json"))}


def abre(p):
    sh(f"am force-stop {PKG}"); sh(f'am start -n {PKG}/.MainActivity --es abrir "{p}"'); time.sleep(8)


busca("friendship"); tap("Friendship", exact=True, wait=3)
abre(P); snap("add-1")
check("botão sempre à mão", node(dump(), "Adicionar a setlist") is not None, str(texts()))
tap("Adicionar a setlist", exact=True, wait=2.5); t = texts(); snap("add-2")
check("o usado por último é o primeiro", "Friendship" in t and t.index("Friendship") < t.index("Outro setlist ou novo…") and t.index("Friendship") == min(t.index(x) for x in t if x == "Friendship" or x.startswith("Dia ")), str(t))
check("mostra os que já têm", "✓ já está neste setlist" in t, str(t))
antes = sets()
tap("Friendship", exact=True, wait=1.2); t = texts(); snap("add-3")
check("um toque adiciona", sets()["Friendship"] == [G, P], str(sets()["Friendship"]))
check("aviso com desfazer, partitura continua aberta", 'Adicionada a "Friendship"' in " ".join(t) and "Desfazer" in t and node(dump(), "Buscar outra música") is not None, str(t))
time.sleep(8); check("aviso some sozinho", "Desfazer" not in texts(), "")
tap("Adicionar a setlist", exact=True, wait=2.5); tap("Friendship", exact=True, wait=1.5)
check("não repete", sets()["Friendship"] == [G, P], "")
tap("Outro setlist ou novo…", exact=True, wait=2.5); t = texts(); snap("add-4")
check("lista completa", "+ Novo setlist" in t and "Arquivos" in t, str(t))
tap("+ Novo setlist", exact=True, wait=2.5); type_text("Pedidos"); time.sleep(1); hide_ime()
tap("OK", exact=True, wait=1) or tap("Salvar", exact=True, wait=1); t = texts(); snap("add-5")
check("novo setlist na hora", sets().get("Pedidos") == [P], str(t))
if "Desfazer" in texts():
    tap("Desfazer", exact=True, wait=1.5); check("desfazer tira a música", sets().get("Pedidos") == [], str(sets().get("Pedidos")))
else: check("desfazer tira a música", False, "aviso não apareceu a tempo")
abre(G); tap("Adicionar a setlist", exact=True, wait=2.5); t = texts()
check("o recém-usado vai para o topo", "Pedidos" in t and t.index("Pedidos") < t.index("Friendship"), str(t))
tap("Pedidos", exact=True, wait=0.6); tap("Desfazer", exact=True, wait=1.5); check("desfazer depois do toque rápido", sets().get("Pedidos") == [], str(sets().get("Pedidos")))
sh(f"input tap {W // 2} {H // 2}"); time.sleep(2); t = texts(); snap("add-6")
check("também na barra", "＋ Setlist" in t, str(t))
tap("☰ Setlists (", wait=2.5); check("e na lista de setlists", "+ Adicionar a setlist" in texts(), str(texts()))
tap("+ Adicionar a setlist", exact=True, wait=2.5); check("abre a escolha", "Outro setlist ou novo…" in texts(), str(texts()))
crash = adb("logcat", "-d", "-b", "crash"); check("sem travamento", "com.eduberigo" not in crash, crash[:500])
print("==== FIM ADICIONAR NO LEITOR")
