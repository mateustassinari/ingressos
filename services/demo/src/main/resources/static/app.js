// A página só lê: os números vêm do serviço demo, que fala com o principal e com os dois Inventários.
"use strict";

const LABELS = ["A", "B", "C"].flatMap((row) => Array.from({ length: 8 }, (_, i) => row + (i + 1)));
const brl = new Intl.NumberFormat("pt-BR", { style: "currency", currency: "BRL" });
const $ = (id) => document.getElementById(id);
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function request(method, url) {
  const response = await fetch(url, { method });
  const body = await response.json().catch(() => null);
  if (!response.ok) throw new Error(body?.detail ?? "Erro " + response.status);
  return body;
}

function element(tag, className, text) {
  const node = document.createElement(tag);
  node.className = className;
  node.textContent = text;
  return node;
}

/** {@code look} recebe o assento e devolve a classe, o texto e, se houver, a nota dele; sem mapa, todos ficam livres. */
function drawSeats(id, map, look) {
  const seats = new Map((map?.sections[0].seats ?? []).map((seat) => [seat.seat, seat]));
  $(id).replaceChildren(...LABELS.map((label) => {
    const seat = seats.get(label);
    const [className, text, note] = seat ? look(seat) : ["", label];
    const cell = element("div", "seat " + className, text);
    if (note) cell.append(element("small", "", note));
    if (text !== label) cell.title = label;
    return cell;
  }));
}

/** Um clique por vez: o botão trava durante a cena, e um erro aparece no lugar da frase. */
function onOpen(buttonId, statusId, run) {
  $(buttonId).addEventListener("click", async () => {
    $(buttonId).disabled = true;
    const say = (text) => { if ($(statusId).textContent !== text) $(statusId).textContent = text; };
    try {
      await run(say);
    } catch (error) {
      say(error.message);
    } finally {
      $(buttonId).disabled = false;
      $(buttonId).textContent = "Repetir";
    }
  });
}

/** O que a cena mostrou e a pergunta que ela deixa; sem texto, some (a cena ainda está rodando). */
function close(id, insight, question) {
  $(id).hidden = !insight;
  $(id).querySelector("strong").textContent = insight ?? "";
  $(id).querySelector("span").textContent = question ?? "";
}

// ---- Cena 1: o mesmo assento para duas pessoas ----------------------------------------------------

function drawInstallation(name, map) {
  drawSeats(name + "-seats", map, (seat) => {
    if (seat.activeHolds > 1) return ["dup", seat.activeHolds + "x"];
    return [seat.activeHolds === 1 ? "sold" : "", seat.seat];
  });
}

function countDuplicates(map) {
  return map.sections[0].seats.filter((seat) => seat.activeHolds > 1).length;
}

function drawResult(name, map) {
  const result = $(name + "-result");
  result.className = "result";
  result.replaceChildren();
  if (!map) return;
  const count = countDuplicates(map);
  result.classList.add(count ? "bad" : "good");
  result.append(element("b", "", count), element("span", "", count === 1
    ? "assento com mais de um dono"
    : "assentos com mais de um dono"));
}

onOpen("open-seat", "seat-status", async (say) => {
  for (const name of ["naive", "correct"]) {
    drawInstallation(name, null);
    drawResult(name, null);
  }
  close("seat-closing");
  say("Preparando a venda…");
  let scene = await request("POST", "/api/scenes/duplicate-seat");
  const base = "/api/scenes/" + scene.eventDayId;
  say("300 pessoas clicando no mesmo instante…");
  while (true) {
    // O estado vem antes dos mapas: quando ele diz DONE, os mapas lidos em seguida já são os finais.
    scene = await request("GET", base);
    const [naive, correct] = await Promise.all(
      ["naive", "correct"].map((name) => request("GET", base + "/seat-maps/" + name)));
    drawInstallation("naive", naive);
    drawInstallation("correct", correct);
    if (scene.status === "DONE") {
      drawResult("naive", naive);
      drawResult("correct", correct);
      if (countDuplicates(naive) > 0) {
        say("As mesmas 300 pessoas, os mesmos cliques. Em vermelho, quantos donos cada assento ganhou.");
        close("seat-closing", "Ninguém clicou errado: cada um deles viu o assento livre.",
          "Você já escolheu um assento e o perdeu na hora de pagar?");
      } else {
        say("Desta vez, nenhum assento repetiu. O defeito depende de quem clica junto: tente de novo.");
      }
      return;
    }
    await sleep(200);
  }
});

// ---- Cena 2: o lote que não volta -----------------------------------------------------------------

// Os preços antes de a venda abrir; depois, valem os que o Inventário devolver.
const OPENING_PRICES = [
  { name: "Lote 1", price: "140.00", status: "CURRENT" },
  { name: "Lote 2", price: "180.00", status: "UPCOMING" },
];

function drawPrices(tiers) {
  const notes = { CLOSED: "Esgotado", CURRENT: "Valendo agora", UPCOMING: "Próximo" };
  $("prices").replaceChildren(...tiers.map((tier) => {
    const box = element("div", "price " + tier.status.toLowerCase(), "");
    box.append(element("span", "", tier.name), element("strong", "", brl.format(Number(tier.price))),
      element("span", "", notes[tier.status]));
    return box;
  }));
}

function drawTierSeats(map) {
  drawSeats("tier-seats", map, (seat) => {
    if (seat.status === "SOLD") return ["sold", seat.seat, "Vendido"];
    if (seat.status === "HELD") return ["held", seat.seat, "Reservado"];
    return seat.returned ? ["back", seat.seat, "Voltou"] : ["", seat.seat];
  });
}

onOpen("open-tier", "tier-status", async (say) => {
  drawTierSeats(null);
  drawPrices(OPENING_PRICES);
  close("tier-closing");
  say("Preparando a venda…");
  let scene = await request("POST", "/api/scenes/tier-does-not-return");
  const base = "/api/scenes/" + scene.eventDayId;
  while (true) {
    scene = await request("GET", base);
    const map = await request("GET", base + "/seat-maps/correct");
    const { tiers, seats } = map.sections[0];
    const current = tiers.find((tier) => tier.status === "CURRENT");
    const price = brl.format(Number(current.price));
    drawTierSeats(map);
    drawPrices(tiers);

    const names = (list) => list.map((seat) => seat.seat).join(" e ");
    const sold = seats.filter((seat) => seat.status === "SOLD");
    const held = seats.filter((seat) => seat.status === "HELD");
    if (scene.status !== "DONE") {
      say(sold.length === 0
        ? held.length + " assentos reservados. Preço agora: " + price + "."
        : "O Lote 1 esgotou e o preço subiu. Agora é a hora de pagar.");
    } else if (!scene.holdsExpireAt) {
      throw new Error("Uma das compras falhou. Clique em Repetir.");
    } else if (held.length > 0) {
      const left = Math.max(0, Math.ceil((Date.parse(scene.holdsExpireAt) - Date.now()) / 1000));
      say(names(held) + " não foram pagos. Daqui a " + left + " s eles voltam. Por qual preço?");
    } else {
      const returned = seats.filter((seat) => seat.returned);
      const promised = tiers[0].maxQuantity;
      say(names(returned) + " voltaram, mas por " + price + ". O preço do Lote 1 não volta.");
      // Só assentos do Lote 1 ficam sem pagar nesta cena: o que voltou é o que faltou vender nele.
      close("tier-closing",
        "O Lote 1 prometeu " + promised + " ingressos e vendeu " + (promised - returned.length) + ".",
        "Justo, porque ninguém paga menos que quem comprou antes? Ou injusto, porque prometeram " + promised + "?");
      return;
    }
    await sleep(300);
  }
});

// ---- Abas -----------------------------------------------------------------------------------------

function show(name) {
  for (const tab of ["seat", "tier"]) {
    $("tab-" + tab).setAttribute("aria-selected", String(tab === name));
    $("scene-" + tab).hidden = tab !== name;
  }
}

$("tab-seat").addEventListener("click", () => show("seat"));
$("tab-tier").addEventListener("click", () => show("tier"));

drawInstallation("naive", null);
drawInstallation("correct", null);
drawTierSeats(null);
drawPrices(OPENING_PRICES);
if (location.hash === "#lote") show("tier");
