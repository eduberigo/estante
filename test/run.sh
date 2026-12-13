#!/bin/bash
# $1 = tudo | botoes | novas ; $2 = segundos para o teste de botões
case "$1" in
  botoes) bash test/botoes.sh "${2:-2400}" ;;
  novas) bash test/novas.sh ;;
  tocadas) SO=novas4 bash test/novas.sh ;;
  unificar) SO=novas5 bash test/novas.sh ;;
  voltar) SO=voltar bash test/novas.sh ;;
  virada) SO=virada bash test/novas.sh ;;
  novas6) SO=novas6 bash test/novas.sh ;;
  novas7) SO=novas7 bash test/novas.sh ;;
  novas8) SO=novas8 bash test/novas.sh ;;
  pedal) SO=pedal bash test/novas.sh ;;
  busca) SO=busca bash test/novas.sh ;;
  novas9) SO=novas9 bash test/novas.sh ;;
  pastas) SO=pastas bash test/novas.sh ;;
  so:*) SO="${1#so:}" bash test/novas.sh ;;   # um teste só, pelo nome do arquivo (ex.: so:novas3)
  *) bash test/smoke.sh; bash test/novas.sh; bash test/botoes.sh "${2:-2400}" ;;
esac
