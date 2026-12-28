// Uma venda inteira, com robôs e pessoas disputando os mesmos ingressos. O que cada um faz está em README.md.
import http from 'k6/http';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { Counter, Gauge } from 'k6/metrics';

const HOST = __ENV.HOST || 'localhost';
const PRINCIPAL = `http://${HOST}:8080`;
const QUEUE = `http://${HOST}:8085`;
const INVENTORY = `http://${HOST}:8081`;

const SEATS = Number(__ENV.SEATS || 500);
const PEOPLE = Number(__ENV.PEOPLE || 1000);
const ROBOTS = Number(__ENV.ROBOTS || 50);
/** Quantos por cento das contas de robô a verificação humana deixa passar. */
const ROBOTS_VERIFIED = Number(__ENV.ROBOTS_VERIFIED || 100);

const SEATS_PER_ROW = 50;
const SEATS_PER_REQUEST = 6;
const REQUESTS_AT_ONCE = 20;
const SEATS_PER_PERSON = 2;
const PEOPLE_ARRIVE_IN = 10;
const ROOM_OPENS_IN = 12;
const SALE_OPENS_AFTER_ROOM = 15;

const robotSeats = new Counter('robot_seats');
const peopleSeats = new Counter('people_seats');
const failures = new Counter('failures');
const heldSeats = new Gauge('held_seats');
const duplicatedSeats = new Gauge('duplicated_seats');
const soldOutAfter = new Gauge('sold_out_after');

const once = (vus, run) => ({ executor: 'per-vu-iterations', vus, iterations: 1, maxDuration: '8m', exec: run });

export const options = {
  setupTimeout: '5m',
  scenarios: { robots: once(ROBOTS, 'robot'), people: once(PEOPLE, 'person'), watcher: once(1, 'watcher') },
};

export function setup() {
  const eventDay = publishSale();
  const accounts = createAccounts(ROBOTS + PEOPLE);
  const roomOpensAt = Date.now() + ROOM_OPENS_IN * 1000;
  const salesOpenAt = roomOpensAt + SALE_OPENS_AFTER_ROOM * 1000;
  post(`${PRINCIPAL}/event-days/${eventDay}/publication`, {
    waitingRoomOpensAt: new Date(roomOpensAt).toISOString(),
    salesOpenAt: new Date(salesOpenAt).toISOString(),
  });
  return { eventDay, roomOpensAt, salesOpenAt, robots: accounts.slice(0, ROBOTS), people: accounts.slice(ROBOTS) };
}

/** Entra no instante da abertura, confirma na hora e pede tudo o que consegue, até ninguém mais deixar. */
export function robot(sale) {
  const number = exec.scenario.iterationInTest;
  const verified = number < Math.round((ROBOTS * ROBOTS_VERIFIED) / 100);
  sleepUntil(sale.roomOpensAt);
  enterQueue(sale, sale.robots[number], `${verified ? 'human' : 'robot'}-${uuid()}`);
  const admission = waitForTurn(sale, sale.robots[number], () => 1.2, () => 0);
  if (admission === null) {
    return;
  }
  let size = SEATS_PER_REQUEST;
  for (;;) {
    const free = freeSeats(sale);
    if (free.length === 0) {
      return;
    }
    const requests = shuffled(blocks(free, size)).slice(0, REQUESTS_AT_ONCE);
    const answers = http.batch(requests.map((seats) => ['POST', ...holdRequest(sale, admission, seats)]));
    let wait = 0;
    for (const answer of answers) {
      if (answer.status === 201) {
        robotSeats.add(answer.json('obtained').length);
      } else if (answer.status === 422) {
        size = answer.json('remaining');
      } else if (answer.status === 429) {
        wait = Math.max(wait, Number(answer.headers['Retry-After']));
      } else if (answer.status !== 409) {
        failed(answer);
      }
    }
    if (size === 0) {
      return;
    }
    sleep(wait);
  }
}

/** Chega nos primeiros segundos, demora para confirmar e para escolher, e quer lugares juntos. */
export function person(sale) {
  const login = sale.people[exec.scenario.iterationInTest];
  sleepUntil(sale.roomOpensAt + between(0, PEOPLE_ARRIVE_IN) * 1000);
  enterQueue(sale, login, `human-${uuid()}`);
  const admission = waitForTurn(sale, login, (place) => place.askAgainInSeconds, () => between(2, 10));
  let missing = SEATS_PER_PERSON;
  let thinking = between(5, 20);
  while (admission !== null && missing > 0) {
    const free = freeSeats(sale);
    if (free.length === 0) {
      return;
    }
    const choices = blocks(free, missing);
    const seats = choices[Math.floor(Math.random() * choices.length)];
    sleep(thinking);
    const answer = http.post(...holdRequest(sale, admission, seats));
    if (answer.status === 201) {
      const obtained = answer.json('obtained').length;
      peopleSeats.add(obtained);
      missing -= obtained;
    } else if (answer.status === 429) {
      sleep(Number(answer.headers['Retry-After']));
    } else if (answer.status !== 409) {
      failed(answer);
    }
    // Alguém pegou antes: escolher de novo é mais rápido.
    thinking = between(2, 6);
  }
}

/** Encerra quando os ingressos acabam: quem ainda está na fila não muda mais o resultado. */
export function watcher(sale) {
  sleepUntil(sale.salesOpenAt);
  while (freeSeats(sale).length > 0) {
    sleep(0.5);
  }
  soldOutAfter.add((Date.now() - sale.salesOpenAt) / 1000);
  // Tempo para chegarem as respostas de quem pegou os últimos.
  sleep(3);
  exec.test.abort('Ingressos esgotados');
}

export function teardown(sale) {
  const seats = seatMap(sale);
  heldSeats.add(seats.filter((seat) => seat.status !== 'FREE').length);
  duplicatedSeats.add(seats.filter((seat) => seat.activeHolds > 1).length);
}

export function handleSummary(data) {
  const value = (name, field) => (data.metrics[name] ? data.metrics[name].values[field] : 0);
  const robots = value('robot_seats', 'count');
  const people = value('people_seats', 'count');
  const line = [__ENV.ROUND, __ENV.DEFENSES, ROBOTS, ROBOTS_VERIFIED, robots, people, SEATS - robots - people,
    value('duplicated_seats', 'value'), value('sold_out_after', 'value').toFixed(1), value('failures', 'count')];
  // Se a preparação falhou, ou a conta de quem levou não bate com a do Inventário, a rodada não vale.
  const consistent = data.metrics.held_seats !== undefined && robots + people === value('held_seats', 'value');
  return {
    stdout: `${line.join(',')}${consistent ? '' : ' INCONSISTENTE: ' + value('held_seats', 'value')}\n`,
    '/results/last.csv': consistent ? `${line.join(',')}\n` : '',
  };
}

function enterQueue(sale, login, verificationToken) {
  const url = `${QUEUE}/event-days/${sale.eventDay}/queue-position`;
  for (;;) {
    const answer = http.post(url, JSON.stringify({ verificationToken }), headers({ Authorization: login }));
    if (answer.status === 201 || answer.status === 200) {
      return;
    }
    if (answer.status !== 409) {
      failed(answer);
      sleep(1);
    }
    sleep(0.05);
  }
}

/** O token da fila, ou null para quem perdeu o lugar. */
function waitForTurn(sale, login, pollEvery, confirmIn) {
  const url = `${QUEUE}/event-days/${sale.eventDay}/queue-position`;
  for (;;) {
    const answer = http.get(url, headers({ Authorization: login }));
    if (answer.status === 429) {
      sleep(Number(answer.headers['Retry-After']));
      continue;
    }
    if (answer.status !== 200) {
      failed(answer);
      sleep(1);
      continue;
    }
    const place = answer.json();
    if (place.status === 'DROPPED') {
      return null;
    }
    if (place.status === 'CALLED') {
      sleep(confirmIn());
      const confirmed = http.post(`${url}/presence`, null, headers({ Authorization: login }));
      if (confirmed.status === 200) {
        return confirmed.json('admissionToken');
      }
      failed(confirmed);
    }
    sleep(pollEvery(place));
  }
}

function holdRequest(sale, admission, seats) {
  return [`${INVENTORY}/event-days/${sale.eventDay}/holds`, JSON.stringify({ section: 'Plateia', seats }),
    headers({ 'X-Admission-Token': admission, 'Idempotency-Key': uuid() })];
}

function seatMap(sale) {
  const answer = http.get(`${INVENTORY}/event-days/${sale.eventDay}/seat-map`);
  if (answer.status !== 200) {
    failed(answer);
    sleep(1);
    return seatMap(sale);
  }
  return answer.json('sections')[0].seats;
}

function freeSeats(sale) {
  return seatMap(sale).filter((seat) => seat.status === 'FREE').map((seat) => seat.seat);
}

/** Os assentos livres em grupos, na ordem do mapa: quase sempre vizinhos. */
function blocks(seats, size) {
  const result = [];
  for (let i = 0; i < seats.length; i += size) {
    result.push(seats.slice(i, i + size));
  }
  return result;
}

function publishSale() {
  const event = post(`${PRINCIPAL}/events`, { organizationId: uuid(), name: 'Venda simulada' });
  post(`${PRINCIPAL}/events/${event.id}/submission`);
  post(`${PRINCIPAL}/events/${event.id}/approval`);
  const day = post(`${PRINCIPAL}/events/${event.id}/days`,
    { startsAt: new Date(Date.now() + 90 * 24 * 3600 * 1000).toISOString() });
  const seatRows = Array.from({ length: SEATS / SEATS_PER_ROW },
    (_, row) => ({ label: String.fromCharCode(65 + row), seats: SEATS_PER_ROW }));
  post(`${PRINCIPAL}/event-days/${day.id}/sections`, { name: 'Plateia', mode: 'RESERVED_SEATING', seatRows,
    priceTiers: [{ name: 'Lote único', price: '140.00' }] });
  return day.id;
}

/** Contas de verdade, criadas pela API. A senha existe só durante a simulação. */
function createAccounts(quantity) {
  const accounts = Array.from({ length: quantity },
    () => ({ name: 'Conta Simulada', email: `${uuid()}@exemplo.com`, password: `Aa!${uuid()}`, cpf: cpf() }));
  const tokens = [];
  for (let i = 0; i < quantity; i += 50) {
    const group = accounts.slice(i, i + 50);
    batchPost(`${PRINCIPAL}/accounts`, group);
    batchPost(`${PRINCIPAL}/accounts/login`, group.map(({ email, password }) => ({ email, password })))
      .forEach((answer) => tokens.push(`Bearer ${answer.json('accessToken')}`));
  }
  return tokens;
}

function batchPost(url, bodies) {
  return http.batch(bodies.map((body) => ['POST', url, JSON.stringify(body), headers()])).map(accepted);
}

function post(url, body) {
  const answer = accepted(http.post(url, body ? JSON.stringify(body) : null, headers()));
  return answer.body ? answer.json() : null;
}

/** Na preparação, qualquer erro cancela a rodada. */
function accepted(answer) {
  if (answer.status < 200 || answer.status > 299) {
    throw new Error(`${answer.request.method} ${answer.url}: ${answer.status} ${answer.error} ${answer.body}`);
  }
  return answer;
}

function failed(answer) {
  failures.add(1);
  console.warn(`${answer.request.method} ${answer.url}: ${answer.status} ${answer.error}`);
}

function headers(extra) {
  return { headers: { 'Content-Type': 'application/json', ...extra } };
}

function sleepUntil(instant) {
  sleep(Math.max(0, instant - Date.now()) / 1000);
}

function between(min, max) {
  return min + Math.random() * (max - min);
}

function shuffled(items) {
  return items.map((item) => [Math.random(), item]).sort((a, b) => a[0] - b[0]).map(([, item]) => item);
}

function uuid() {
  return crypto.randomUUID();
}

/** Um CPF com os dígitos certos. Não começa com 999, que a verificação falsa recusa. */
function cpf() {
  const digits = Array.from({ length: 9 }, () => Math.floor(Math.random() * 9));
  for (let i = 0; i < 2; i++) {
    const sum = digits.reduce((total, digit, index) => total + digit * (digits.length + 1 - index), 0);
    digits.push(((sum * 10) % 11) % 10);
  }
  return digits.join('');
}
