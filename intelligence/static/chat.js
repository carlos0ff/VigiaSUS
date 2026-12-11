"use strict";
// Chat com a equipe de agentes. Todo texto da API entra por textContent (nunca innerHTML).

const BASE = location.pathname.replace(/\/ia\/chat\/?$/, "");
const PARAMS = new URLSearchParams(location.search);
const AGENTES = [
  { id: "relator", n: 6, nome: "Sherlock · Relator (fala pela equipe)", curto: "Sherlock", cor: "#6f8cff",
    ola: "Sherlock aqui, o relator. Junto o que a equipe encontrou e respondo por todos: achados, padrões, lacunas e recomendações." },
  { id: "financeiro", n: 1, nome: "Lisbeth · Auditora financeira", curto: "Lisbeth", cor: "#34d399",
    ola: "Lisbeth. Eu sigo o dinheiro: orçamento, empenhos, liquidações, pagamentos e o que não fecha nas contas." },
  { id: "contratos", n: 2, nome: "Monk · Auditor de contratos", curto: "Monk", cor: "#f5a524",
    ola: "Monk. Nenhuma cláusula fora do lugar me escapa: licitações, contratos, aditivos, preços e execução." },
  { id: "societario", n: 3, nome: "Mulder · Analista societário", curto: "Mulder", cor: "#a78bfa",
    ola: "Mulder. A verdade está nos vínculos: monto a rede de empresas, sócios, administradores e endereços." },
  { id: "lavagem", n: 4, nome: "Conan · Analista de lavagem", curto: "Conan", cor: "#f87171",
    ola: "Conan. Sigo cada pista do dinheiro atrás de tipologias de lavagem e ocultação. Só existe uma verdade, e ela precisa de prova." },
  { id: "evidencias", n: 5, nome: "L · Analista de evidências", curto: "L", cor: "#22d3ee",
    ola: "L. Não aceito nada sem prova: confiro o lastro de cada achado, as contradições e as lacunas." },
];
const SUGESTOES = {
  "": ["Como a equipe de agentes trabalha?", "O que é um indício e o que é um fato?", "Por que os nomes aparecem como PESSOA_001?"],
  relator: ["Quais são os achados mais graves?", "Resuma a análise em 5 linhas.", "O que falta investigar?"],
  financeiro: ["Os pagamentos superam o contratado?", "Explique os cálculos dos valores apontados.", "Há pagamentos duplicados?"],
  contratos: ["Há sinais de fracionamento ou sobrepreço?", "Quais contratos têm mais aditivos?", "Há concentração em algum fornecedor?"],
  societario: ["Quais empresas compartilham sócios ou endereço?", "Há agentes públicos ligados a fornecedores?", "Explique a rede de relacionamentos."],
  lavagem: ["Há fluxos circulares de dinheiro?", "Existe interposição de empresas?", "Que dados faltam para avaliar lavagem?"],
  evidencias: ["Quais achados têm lastro mais fraco?", "Há contradições entre os agentes?", "Quais diligências você recomenda?"],
};
const estado = { modo: "publico", agente: PARAMS.get("agente") || "relator", analise: PARAMS.get("analise") || "", ocupado: false };

function el(tag, cls, texto) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (texto !== undefined && texto !== null) e.textContent = String(texto);
  return e;
}
const $ = id => document.getElementById(id);
const agenteAtual = () => AGENTES.find(a => a.id === estado.agente) || AGENTES[0];
const chave = () => `vigiasus-chat|${estado.analise}|${estado.agente}`;
const historico = () => { try { return JSON.parse(sessionStorage.getItem(chave()) || "[]"); } catch (e) { return []; } };
const guardar = h => sessionStorage.setItem(chave(), JSON.stringify(h.slice(-30)));

async function api(caminho, opcoes = {}) {
  const r = await fetch(BASE + caminho, { credentials: "same-origin", ...opcoes,
    headers: { "X-Requested-With": "VigiaSUS", ...(opcoes.body ? { "Content-Type": "application/json" } : {}) } });
  const corpo = await r.json().catch(() => ({}));
  if (!r.ok) { const e = new Error(corpo.erro || `Erro ${r.status}`); e.status = r.status; throw e; }
  return corpo;
}

// Destaca referências a achados [FIN-abc] e rótulos PESSOA_001 sem usar innerHTML.
function textoRico(texto) {
  const frag = document.createDocumentFragment();
  const re = /(\[[A-Z]{3}-[a-f0-9]{6,16}\])|\b((?:PESSOA|EMPRESA|ENDERECO)_\d{3}(?:\.E\d+)?)\b/g;
  let fim = 0, m;
  while ((m = re.exec(texto))) {
    frag.append(texto.slice(fim, m.index));
    frag.append(el("span", m[1] ? "ref" : "rotulo", m[0]));
    fim = re.lastIndex;
  }
  frag.append(texto.slice(fim));
  return frag;
}

function avatar(a) {
  const v = el("span", "avatar", a.n === 6 ? "★" : String(a.n));
  v.style.setProperty("--cor", a.cor);
  return v;
}

function desenharAgentes() {
  $("agentes").replaceChildren(...AGENTES.map(a => {
    const b = el("button", "agente");
    b.type = "button";
    b.setAttribute("role", "radio");
    b.setAttribute("aria-checked", String(a.id === estado.agente));
    b.title = `${a.nome}: ${a.ola}`;
    b.style.setProperty("--cor", a.cor);
    b.append(avatar(a), el("span", "nome", a.curto));
    b.addEventListener("click", () => { estado.agente = a.id; desenharAgentes(); desenharConversa(); });
    return b;
  }));
}

function bolha(m) {
  const a = AGENTES.find(x => x.id === m.agente) || agenteAtual();
  const caixa = el("div", "msg " + (m.papel === "usuario" ? "usuario" : "agente-msg") + (m.classe ? " " + m.classe : ""));
  if (m.papel !== "usuario") caixa.append(avatar(a));
  const corpo = el("div");
  if (m.papel !== "usuario") corpo.append(el("div", "quem", a.nome));
  const b = el("div", "balao");
  b.append(textoRico(m.texto));
  corpo.append(b);
  caixa.append(corpo);
  return caixa;
}

function desenharConversa() {
  const h = historico();
  const a = agenteAtual();
  const conversa = $("conversa");
  if (!h.length) {
    const boas = el("div", "boas-vindas");
    boas.append(avatar(a), el("h2", null, a.nome), el("p", null, a.ola),
      el("p", null, estado.analise ? "Pergunte sobre a análise escolhida. As respostas citam os achados entre colchetes."
        : "Nenhuma análise escolhida: posso explicar como a equipe trabalha. Escolha uma análise concluída para falar do caso."));
    conversa.replaceChildren(boas);
  } else {
    conversa.replaceChildren(...h.map(bolha));
  }
  const lista = SUGESTOES[estado.analise ? estado.agente : ""] || [];
  $("sugestoes").replaceChildren(...lista.map(s => {
    const b = el("button", "sugestao", s);
    b.type = "button";
    b.addEventListener("click", () => enviar(s));
    return b;
  }));
  conversa.scrollTop = conversa.scrollHeight;
  atualizarLinks();
}

function atualizarLinks() {
  const q = new URLSearchParams({ agente: estado.agente });
  if (estado.analise) q.set("analise", estado.analise);
  $("tela-cheia").href = BASE + "/ia/chat?" + q.toString();
  if (PARAMS.get("embutido") !== "1") history.replaceState(null, "", "?" + q.toString());
}

async function enviar(texto) {
  texto = (texto || "").trim();
  if (!texto || estado.ocupado) return;
  estado.ocupado = true;
  $("enviar").disabled = true;
  const h = historico();
  h.push({ papel: "usuario", texto });
  guardar(h);
  desenharConversa();
  const a = agenteAtual();
  const pensando = bolha({ papel: "agente", agente: a.id, texto: `${a.curto} está analisando` });
  pensando.classList.add("digitando");
  const pontos = el("span", "pontos"); pontos.append(el("span", null, "."), el("span", null, "."), el("span", null, "."));
  const tempo = el("span", null, "");
  pensando.querySelector(".balao").append(pontos, " ", tempo);
  $("conversa").append(pensando);
  $("conversa").scrollTop = $("conversa").scrollHeight;
  const inicio = Date.now();
  const relogio = setInterval(() => { tempo.textContent = Math.round((Date.now() - inicio) / 1000) + " s"; }, 1000);
  try {
    const caminho = estado.modo === "equipe" ? "/ia/chat" : "/ia/publico/chat";
    const r = await api(caminho, { method: "POST", body: JSON.stringify({
      agente: estado.agente, analise: estado.analise || null,
      mensagens: h.slice(-12).filter(m => !m.classe).map(m => ({ papel: m.papel === "usuario" ? "usuario" : "agente", texto: m.texto })) }) });
    h.push({ papel: "agente", agente: r.agente, texto: r.texto, classe: r.bloqueado ? "bloqueado" : "" });
  } catch (e) {
    h.push({ papel: "agente", agente: a.id, classe: "erro",
      texto: e.status === 429 ? e.message : e.status === 502 ? "O modelo de IA não respondeu agora. Tente de novo em instantes." : e.message });
  } finally {
    clearInterval(relogio);
    guardar(h);
    estado.ocupado = false;
    $("enviar").disabled = false;
    desenharConversa();
    $("texto").focus();
  }
}

async function carregarAnalises() {
  try {
    const lista = await api("/ia/publico/analises");
    const prontas = lista.filter(a => a.status === "concluida" || a.status === "concluida_com_falhas");
    const sel = $("analise");
    sel.replaceChildren(el("option", null, "Sobre a equipe (sem análise)"), ...prontas.map(a => {
      const o = el("option", null, `${String(a.objeto).trim()} · ${new Date((a.finalizadoEm || a.criadoEm) * 1000).toLocaleDateString("pt-BR")}`);
      o.value = a.id;
      return o;
    }));
    sel.firstChild.value = "";
    if (!prontas.some(a => a.id === estado.analise)) estado.analise = prontas.length && !PARAMS.has("analise") ? prontas[0].id : "";
    sel.value = estado.analise;
    if (!prontas.length) sel.title = "Nenhuma análise concluída ainda";
  } catch (e) { /* segue sem análises */ }
}

async function iniciar() {
  if (PARAMS.get("embutido") === "1") document.body.classList.add("embutido");
  try {
    const s = await api("/session");
    estado.modo = "equipe";
    $("modo").textContent = `${s.usuario} · ${s.perfil}` + (s.perfil === "leitor" ? " · dados pseudonimizados" : " · nomes restaurados nas respostas");
  } catch (e) {
    $("modo").textContent = "Visão pública · pessoas e empresas aparecem só por rótulos";
  }
  desenharAgentes();
  await carregarAnalises();
  desenharConversa();
  $("analise").addEventListener("change", ev => { estado.analise = ev.target.value; desenharConversa(); });
  $("form").addEventListener("submit", ev => { ev.preventDefault(); const t = $("texto").value; $("texto").value = ""; enviar(t); });
  $("texto").addEventListener("keydown", ev => {
    if (ev.key === "Enter" && !ev.shiftKey) { ev.preventDefault(); $("form").requestSubmit(); }
  });
  $("texto").addEventListener("input", ev => { ev.target.style.height = "auto"; ev.target.style.height = Math.min(140, ev.target.scrollHeight) + "px"; });
}

iniciar();
