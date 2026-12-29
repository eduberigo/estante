#!/bin/bash
# Prepara os arquivos de teste e confere as funções novas pela tela.
PKG=com.eduberigo.estante
mkdir -p out
pip install -q pillow pypdf pypdfium2 2>/dev/null || pip install -q --break-system-packages pillow pypdf pypdfium2 2>/dev/null
adb install -r app/build/outputs/apk/release/app-release.apk >/dev/null 2>&1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global hide_error_dialogs 1
adb shell appops set --uid $PKG MANAGE_EXTERNAL_STORAGE allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell mkdir -p "/sdcard/Partituras/Casamentos"
for f in test/pdfs/*; do adb push "$f" "/sdcard/Partituras/Casamentos/" >/dev/null; done
adb shell "rm -rf /sdcard/Documents/Estante"
adb logcat -b crash -c
# Emulador recém-ligado: espera acomodar e fecha o aviso "Pixel Launcher isn't responding", se houver.
sleep 45
for i in 1 2 3 4; do
  adb shell uiautomator dump /sdcard/a.xml >/dev/null 2>&1
  b=$(adb shell cat /sdcard/a.xml 2>/dev/null | grep -o 'text="Wait"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o 'bounds=.*' | grep -o '[0-9]*' | tr '\n' ' ')
  [ -z "$b" ] && break
  set -- $b; echo "   (fechando aviso do emulador)"; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 15
done
mostra_crash() { c=$(adb logcat -b crash -d | grep -A12 "estante" | head -40); [ -n "$c" ] && { echo "==== CRASH DO APP"; echo "$c"; }; return 0; }
if [ -n "$SO" ]; then for t in ${SO//,/ }; do python3 -u test/$t.py 2>&1 | tee out/$t.txt; done; mostra_crash; exit 0; fi
python3 -u test/semperda.py 2>&1 | tee out/semperda.txt
python3 -u test/novas2.py 2>&1 | tee out/novas2.txt
python3 -u test/novas.py 2>&1 | tee out/novas.txt
python3 -u test/novas4.py 2>&1 | tee out/novas4.txt
python3 -u test/novas5.py 2>&1 | tee out/novas5.txt
python3 -u test/novas3.py 2>&1 | tee out/novas3.txt
python3 -u test/voltar.py 2>&1 | tee out/voltar.txt
python3 -u test/virada.py 2>&1 | tee out/virada.txt
python3 -u test/novas6.py 2>&1 | tee out/novas6.txt
python3 -u test/novas7.py 2>&1 | tee out/novas7.txt
python3 -u test/novas8.py 2>&1 | tee out/novas8.txt
python3 -u test/pedal.py 2>&1 | tee out/pedal.txt
python3 -u test/busca.py 2>&1 | tee out/busca.txt
python3 -u test/novas9.py 2>&1 | tee out/novas9.txt
python3 -u test/pastas.py 2>&1 | tee out/pastas.txt
python3 -u test/biblioteca.py 2>&1 | tee out/biblioteca.txt
python3 -u test/ultimapasta.py 2>&1 | tee out/ultimapasta.txt
python3 -u test/ordem.py 2>&1 | tee out/ordem.txt
python3 -u test/cruzeiro.py 2>&1 | tee out/cruzeiro.txt
python3 -u test/lupa.py 2>&1 | tee out/lupa.txt
python3 -u test/lista.py 2>&1 | tee out/lista.txt
python3 -u test/copias.py 2>&1 | tee out/copias.txt
python3 -u test/plano.py 2>&1 | tee out/plano.log
python3 -u test/tamanho.py 2>&1 | tee out/tamanho.txt
mostra_crash
