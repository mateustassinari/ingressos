#!/usr/bin/env bash
# Um serviço que acabou de ligar aguenta a primeira leva de pedidos? Liga o principal várias vezes e manda cadastros
# todos juntos. Compara o jar único (packed), o desempacotado (unpacked) e o desempacotado com aquecimento (warmed).
#
#   ./gradlew unpack
#   ./simulation/fresh-start.sh          # 6 vezes de cada jeito, com 40 cadastros
#   ./simulation/fresh-start.sh 10 300   # 10 vezes, com 300 cadastros
#
# Só no Linux: tira os jars da memória do sistema antes de cada leva, como num servidor novo. Usa uma infraestrutura
# própria, apagada no fim, nas mesmas portas da de desenvolvimento: pare a outra antes.
set -euo pipefail

cd "$(dirname "$0")/.."
compose=(docker compose -p ingressos-simulation -f infra/compose.yaml)
trap '"${compose[@]}" down -v >/dev/null 2>&1' EXIT
"${compose[@]}" up -d --wait postgres redpanda redis elasticmq >/dev/null 2>&1
mkdir -p simulation/build
"${JAVA_HOME:+$JAVA_HOME/bin/}java" simulation/FreshStart.java "${1:-6}" "${2:-40}"
