#!/usr/bin/env bash
# Roda a venda simulada com cada conjunto de defesas e grava uma linha por rodada em simulation/build/results.csv.
#
#   ./gradlew bootJar
#   ./simulation/run.sh            # 3 rodadas de cada situação
#   ./simulation/run.sh 1 limit    # 1 rodada, só com todas as defesas (none, queue ou limit)
#
# Usa uma infraestrutura própria, apagada no fim, nas mesmas portas da de desenvolvimento: pare a outra antes.
set -euo pipefail

cd "$(dirname "$0")/.."
rounds=${1:-3}
only=${2:-}
output=simulation/build
# Só IPv4: é assim que o Docker Desktop encontra um serviço que ouve no localhost do WSL.
java=("${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx512m -Djava.net.preferIPv4Stack=true)
k6_image=grafana/k6:2.4.0
compose=(docker compose -p ingressos-simulation -f infra/compose.yaml)
mkdir -p "$output"
# O k6 roda com outro usuário dentro do container.
chmod 777 "$output"

# No Docker Desktop, o container não alcança o localhost da máquina.
if [[ $(docker info --format '{{.OperatingSystem}}') == "Docker Desktop" ]]; then
  k6=(docker run --rm -e HOST=host.docker.internal)
else
  k6=(docker run --rm --network host -e HOST=localhost)
fi

pids=()
stop_services() {
  if ((${#pids[@]})); then
    kill "${pids[@]}" 2>/dev/null || true
    wait "${pids[@]}" 2>/dev/null || true
    pids=()
  fi
}
finish() {
  stop_services
  [[ -z ${principal:-} ]] || kill "$principal" 2>/dev/null || true
  "${compose[@]}" down -v >/dev/null 2>&1
}
trap finish EXIT

wait_for() {
  for _ in $(seq 120); do
    # Qualquer resposta HTTP serve: o serviço está no ar.
    if curl -s -o /dev/null "$1"; then return; fi
    sleep 0.5
  done
  echo "Não subiu: $1" >&2
  exit 1
}

# As defesas são só configuração: o código é o mesmo em todas as situações.
start_services() {
  local env=()
  case $1 in
    none) env=(QUEUE_CALLING_PEOPLEPERSECOND=1000 QUEUE_LIMITS_QUEUEPOSITION_LIMIT=1000000
      INVENTORY_LIMITS_HOLDS_LIMIT=1000000 INVENTORY_PURCHASELIMIT=1000000) ;;
    queue) env=(INVENTORY_PURCHASELIMIT=1000000) ;;
    limit) ;;
  esac
  env "${env[@]}" "${java[@]}" -jar services/queue/build/libs/queue.jar --spring.profiles.active=dev \
    >"$output/queue.log" 2>&1 &
  pids+=($!)
  env "${env[@]}" "${java[@]}" -jar services/inventory/build/libs/inventory.jar >"$output/inventory.log" 2>&1 &
  pids+=($!)
  wait_for http://localhost:8085/.well-known/queue-keys.json
  wait_for http://localhost:8081/
}

# round, defesas, contas de robô, quantos por cento passam pela verificação humana
sale() {
  rm -f "$output/last.csv"
  "${k6[@]}" -e ROUND="$1" -e DEFENSES="$2" -e ROBOTS="$3" -e ROBOTS_VERIFIED="$4" \
    ${SEATS:+-e SEATS="$SEATS"} ${PEOPLE:+-e PEOPLE="$PEOPLE"} \
    -v "$PWD/simulation/sale.js:/sale.js:ro" -v "$PWD/$output:/results" \
    "$k6_image" run --quiet /sale.js 2>"$output/k6.log" || true
  if [[ -s $output/last.csv ]]; then
    cat "$output/last.csv" >>"$output/results.csv"
  else
    echo "Rodada perdida: veja $output/k6.log" >&2
  fi
}

"${compose[@]}" up -d --wait postgres redpanda redis elasticmq >/dev/null 2>&1
# Mais de mil contas saem do mesmo endereço: só na preparação, o limite de cadastros é maior.
IDENTITY_LIMITS_REGISTRATIONS_LIMIT=1000000 "${java[@]}" -jar services/principal/build/libs/principal.jar \
  --spring.profiles.active=dev >"$output/principal.log" 2>&1 &
principal=$!
wait_for http://localhost:8080/v3/api-docs

header=round,defenses,robots,verified_percent,robot_seats,people_seats,left,duplicated,sold_out_after_s,failures
[[ -s $output/results.csv ]] || echo "$header" >"$output/results.csv"
echo "$header"
# Rodar de novo soma rodadas às que já estão no arquivo.
last=$(tail -n +2 "$output/results.csv" | cut -d, -f1 | sort -n | tail -1)
for round in $(seq $((${last:-0} + 1)) $((${last:-0} + rounds))); do
  for defenses in ${only:-none queue limit}; do
    start_services "$defenses"
    if [[ $defenses == none ]]; then
      sale "$round" none "${ROBOTS:-50}" 100
    else
      for verified in 10 30 100; do
        sale "$round" "$defenses" "${ROBOTS:-50}" "$verified"
      done
      # O cambista que consegue mais CPFs.
      if [[ $defenses == limit ]]; then sale "$round" limit "${MANY_ROBOTS:-200}" 30; fi
    fi
    stop_services
  done
done
