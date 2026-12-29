"""A leitura continua com o tablet bloqueado e dormindo, com notificação e outro app na frente; e volta sozinha se o Android fechar o app."""
exec(open("test/leitura.py", encoding="utf8").read().split('print("==== LEITURA")')[0])
print("==== BLOQUEADO")
time.sleep(5)
adb("root"); time.sleep(4); adb("wait-for-device")
adb("logcat", "-c", "-b", "crash")
src = open("test/leitura.py", encoding="utf8").read()
exec(src[src.index("def font(n):"):src.index('save("out/le/jazz')])
T = f"{A}/teste leitura"; shutil.rmtree("out/le", ignore_errors=True)
N = 100
for i in range(N): save(f"out/le/lote/Musica {i:03d}.pdf", page(f"Musica {i:03d}"), page(None, foot="2"))
sh(f'rm -rf "{T}"'); adb("push", "out/le/.", T, timeout=300)
TSV = f"{FILES}/leitura-paginas.tsv"
sh(f"rm -f {FILES}/leitura-* {FILES}/../databases/textos.db*")


def n(): return int(sh(f"cat {TSV} 2>/dev/null | wc -l").strip() or 0)


def servico(): return "ReadService" in sh(f"dumpsys activity services {PKG}") and "isForeground=true" in sh(f"dumpsys activity services {PKG}")


def anda(nome, seg=25):
    a = n(); time.sleep(seg); b = n()
    check(nome, b > a or b >= N, f"{a} -> {b}")


sh(f"am force-stop {PKG}"); sh(f"pm revoke {PKG} android.permission.POST_NOTIFICATIONS")
sh(f'am start -n {PKG}/.MainActivity --ez limpar true --es fixar "{T}"'); time.sleep(10)
check("abre", cfg("Ler as páginas"))
tap("Começar a ler", exact=True, wait=4); t = texts(); shot("bloq-permissao")
check("pede para mostrar o aviso", any(v in ("Allow", "Permitir") for v in t), str(t))
tap("Allow", exact=True, wait=3)
for _ in range(30):
    if n() > 5: break
    time.sleep(1)
t = texts(); shot("bloq-lendo")
check("diz que pode bloquear", any(v.startswith("Pode bloquear o tablet") for v in t), str(t))
check("serviço em primeiro plano, processador acordado", servico() and "estante:leitura" in sh("dumpsys power"))

sh("dumpsys battery unplug"); sh("input keyevent 223"); time.sleep(3)
check("tela apagada", "mWakefulness=Awake" not in sh("dumpsys power"))
anda("continua com o tablet bloqueado")
r = sh("dumpsys deviceidle force-idle"); print("   sono profundo:", r.strip()[:80])
anda("continua no sono profundo, sem tomada", 30)
sh("cmd notification post -t Teste aviso 'mensagem nova'"); anda("continua depois de chegar uma notificação")
sh("dumpsys deviceidle unforce"); sh("dumpsys battery reset"); sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(2)
sh("cmd statusbar expand-notifications"); time.sleep(3); t = texts(); shot("bloq-aviso"); sh("cmd statusbar collapse"); time.sleep(1)
check("aviso com o andamento", any(re.search(rf"\d+ de {N}", v) for v in t), str(t[:40]))

sh("am start -a android.settings.SETTINGS"); time.sleep(4); anda("continua com outro app na frente", 12)
antes = n()
pid = sh(f"pidof {PKG}").strip(); sh(f"kill -9 {pid}"); time.sleep(3)
for _ in range(40):
    if servico() and n() > antes + 3: break
    time.sleep(2)
check("o Android fechou o app: volta a ler sozinho", sh(f"pidof {PKG}").strip() not in ("", pid) and n() > antes, f"{antes} -> {n()}")
for _ in range(300):
    if not servico(): break
    time.sleep(2)
alto = [re.search(r"Musica (\d+)", l) for l in sh(f"cat {TSV}").split("\n") if l.strip()]; ks = [m.group(1) for m in alto if m]
sh(f"am start -n {PKG}/.MainActivity"); time.sleep(4); t = texts(); shot("bloq-pronto")
check("leu tudo, sem repetir", len(ks) == len(set(ks)) and any(v.startswith(f"{N} arquivos lidos") for v in t), f"{len(ks)} {len(set(ks))} {t[:8]}")
time.sleep(4); check("no fim o serviço para", not servico() and "estante:leitura" not in sh("dumpsys power | grep -A20 'Wake Locks'"))

# Fechado à força no meio: a tela oferece continuar e diz por quê
sh(f"rm -f {TSV}"); sh(f"am start -n {PKG}/.MainActivity"); time.sleep(2); sh(f"am force-stop {PKG}")
sh(f'am start -n {PKG}/.MainActivity'); time.sleep(9); cfg("Ler as páginas"); tap("Começar a ler", exact=True, wait=15)
sh(f"am force-stop {PKG}"); m = n(); time.sleep(4); check("fechado à força: não volta sem a pessoa", sh(f"pidof {PKG}").strip() == "")
sh(f'am start -n {PKG}/.MainActivity'); time.sleep(9); cfg("Ler as páginas"); t = texts(); shot("bloq-continuar")
check("oferece continuar, com o motivo", "Continuar a leitura" in t and any("O app fechou em" in v for v in t), str(t))
tap("Continuar a leitura", exact=True, wait=12); check("continua de onde estava", n() > m > 0, f"{m} -> {n()}")
tap("Parar", exact=True, wait=6); t = texts()
check("parar pelo botão: não oferece continuar", "Começar a ler" in t and "Continuar a leitura" not in t and not servico(), str(t))
tap("Enviar o que já foi lido…", exact=True, wait=6); sh("input keyevent 4"); adb("pull", "/sdcard/Documents/Estante/Estante - leitura das paginas.zip", "out/l.zip")
p = zipfile.ZipFile("out/l.zip").read("paradas.txt").decode("utf8"); print(p[:900])
check("zip leva o registro das paradas", p.count("\n") > 2 and "importancia" in p)
crash = adb("logcat", "-d", "-b", "crash")
check("sem travamento", "com.eduberigo" not in crash, crash[:600])
sh(f'rm -rf "{T}"')
print("==== FIM BLOQUEADO")
