"use strict";
// Página da equipe de agentes investigativos. Todo texto vindo da API entra por textContent (nunca innerHTML).

const BASE = location.pathname.replace(/\/ia\/painel\/?$/, "");
const CLASSES = { fato: "Fato documentado", indicio: "Indício", hipotese: "Hipótese", inconclusivo: "Inconclusivo" };
const STATUS = { na_fila: "Na fila", processando: "Processando", concluida: "Concluída",
  concluida_com_falhas: "Concluída com falhas", falhou: "Falhou" };
const CORES = { orgao: "#1f5ea0", empresa: "#cd5a1e", pessoa: "#3c8c5a", endereco: "#969696", contrato: "#7878b4",
  indeterminado: "#969696" };
const PARAMS = new URLSearchParams(location.search);
// Modo público: ?analise=<id>&publico=1 mostra só o relatório pseudonimizado, sem login.
const estado = { perfil: null, casos: [], caso: null, timer: null, alvos: [], publico: PARAMS.get("publico") === "1" };
const PREFIXO = estado.publico ? "/ia/publico/analises/" : "/ia/analises/";
// Dentro do frontend (iframe): sem o cabeçalho próprio da página.
if (PARAMS.get("embutido") === "1") document.body.classList.add("embutido");

// ── utilidades ──────────────────────────────────────────────────────────────
function el(tag, attrs = {}, ...filhos) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v === null || v === undefined || v === false) continue;
    if (k === "class") e.className = v;
    else if (k === "text") e.textContent = v;
    else if (k.startsWith("on")) e.addEventListener(k.slice(2), v);
    else e.setAttribute(k, v);
  }
  for (const f of filhos.flat()) if (f !== null && f !== undefined) e.append(f instanceof Node ? f : String(f));
  return e;
}
const svgNS = "http://www.w3.org/2000/svg";
function s(tag, attrs = {}, texto) {
  const e = document.createElementNS(svgNS, tag);
  for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v);
  if (texto !== undefined) e.textContent = texto;
  return e;
}
function $(id) { return document.getElementById(id); }
function mostrar(id, sim = true) { $(id).classList.toggle("oculto", !sim); }
function reais(v) {
  if (v === null || v === undefined || v === "") return "—";
  const n = Number(v);
  return Number.isFinite(n) ? n.toLocaleString("pt-BR", { style: "currency", currency: "BRL" }) : String(v);
}
function data(ts) { return ts ? new Date(ts * 1000).toLocaleString("pt-BR") : "—"; }
function link(url, texto) {
  // Só http(s) vira link; qualquer outra origem fica como texto.
  return /^https?:\/\//i.test(url || "") ? el("a", { href: url, target: "_blank", rel: "noopener noreferrer", text: texto || url })
    : document.createTextNode(texto || url || "—");
}

async function api(caminho, opcoes = {}) {
  const r = await fetch(BASE + caminho, {
    credentials: "same-origin", ...opcoes,
    headers: { "X-Requested-With": "VigiaSUS", ...(opcoes.body ? { "Content-Type": "application/json" } : {}) },
  });
  const corpo = await r.json().catch(() => ({}));
  if (!r.ok) { const e = new Error(corpo.erro || `Erro ${r.status}`); e.status = r.status; throw e; }
  return corpo;
}

function tabela(cabecalho, linhas, numericas = []) {
  if (!linhas.length) return el("p", { class: "sub", text: "Sem dados neste recorte." });
  return el("div", { class: "rolagem" }, el("table", { class: "tabela" },
    el("thead", {}, el("tr", {}, cabecalho.map(c => el("th", { text: c })))),
    el("tbody", {}, linhas.map(l => el("tr", {}, l.map((v, i) =>
      el("td", { class: numericas.includes(i) ? "num" : null }, v instanceof Node ? v : String(v ?? "—"))))))));
}

// ── sessão ──────────────────────────────────────────────────────────────────
async function iniciar() {
  if (estado.publico && /^[a-f0-9]{24}$/.test(PARAMS.get("analise") || "")) {
    estado.perfil = "leitor";
    document.querySelector(".lateral").classList.add("oculto");
    mostrar("vazio", false); mostrar("principal");
    $("principal").classList.add("publico");
    if (PARAMS.get("embutido") === "1") document.body.classList.add("embutido");
    $("sessao").replaceChildren(el("span", { text: "Visão pública · dados pseudonimizados" }));
    return abrirRelatorio(PARAMS.get("analise")).catch(e => {
      $("relatorio").replaceChildren(el("div", { class: "cartao erro", text: e.message })); mostrar("relatorio");
    });
  }
  try {
    const s = await api("/session");
    entrou(s);
  } catch (e) {
    mostrar("entrar"); mostrar("principal", false);
  }
}

function entrou(s) {
  estado.perfil = s.perfil;
  mostrar("entrar", false); mostrar("principal");
  $("sessao").replaceChildren(el("span", { text: `${s.usuario} · ${s.perfil}` }),
    el("button", { class: "secundario", onclick: sair, text: "Sair" }));
  if (s.perfil === "leitor") mostrar("form-pedido", false);
  carregarCasos();
}

async function sair() {
  await api("/logout", { method: "POST", body: "{}" }).catch(() => {});
  location.reload();
}

$("form-entrar").addEventListener("submit", async ev => {
  ev.preventDefault();
  const f = new FormData(ev.target);
  $("erro-entrar").textContent = "";
  try {
    entrou(await api("/login", { method: "POST", body: JSON.stringify({ usuario: f.get("usuario"), senha: f.get("senha") }) }));
  } catch (e) { $("erro-entrar").textContent = e.message; }
});

// ── investigações ───────────────────────────────────────────────────────────
async function carregarCasos() {
  estado.casos = await api("/cases");
  desenharCasos();
  const id = new URLSearchParams(location.search).get("investigacao");
  if (id && estado.casos.some(c => c.id === id)) abrirCaso(id);
}

function desenharCasos() {
  const termo = $("filtro-casos").value.trim().toLowerCase();
  $("casos").replaceChildren(...estado.casos
    .filter(c => !termo || (c.objeto + " " + c.id).toLowerCase().includes(termo))
    .map(c => el("li", { class: c.id === estado.caso ? "ativo" : null, onclick: () => abrirCaso(c.id), tabindex: 0,
      onkeydown: e => { if (e.key === "Enter") abrirCaso(c.id); } },
      c.objeto, el("small", { text: `${c.id} · versão ${c.versao} · ${c.situacao}` }))));
}
$("filtro-casos").addEventListener("input", desenharCasos);

async function abrirCaso(id) {
  estado.caso = id;
  desenharCasos();
  const c = estado.casos.find(x => x.id === id);
  mostrar("vazio", false); mostrar("caso"); mostrar("relatorio", false);
  $("caso-titulo").textContent = c.objeto;
  $("caso-detalhe").textContent = `Investigação ${c.id} · versão ${c.versao} · atualizada em ${data(c.atualizadoEm)}`;
  $("msg-pedido").textContent = "";
  history.replaceState(null, "", "?investigacao=" + encodeURIComponent(id));
  estado.alvos = [];
  if (estado.perfil !== "leitor") {
    api("/ia/alvos?investigacao=" + encodeURIComponent(id)).then(a => { estado.alvos = a; preencherAlvos(); }).catch(() => {});
  }
  carregarHistorico();
}

function preencherAlvos() {
  const tipo = $("alvo-tipo").value;
  mostrar("rotulo-alvo", tipo !== "investigacao");
  $("alvos-lista").replaceChildren(...estado.alvos.filter(a => a.tipo === tipo)
    .map(a => el("option", { value: a.rotulo, text: `${a.registros} registro(s)` })));
}
$("alvo-tipo").addEventListener("change", () => { $("alvo-busca").value = ""; preencherAlvos(); });

$("form-pedido").addEventListener("submit", async ev => {
  ev.preventDefault();
  const tipo = $("alvo-tipo").value;
  let foco = { tipo: "investigacao" };
  if (tipo !== "investigacao") {
    const texto = $("alvo-busca").value.trim();
    const alvo = estado.alvos.find(a => a.tipo === tipo && (a.rotulo === texto || a.valor === texto));
    foco = { tipo, valor: alvo ? alvo.valor : texto };
    if (!foco.valor) { $("msg-pedido").textContent = "Escolha o alvo na lista."; return; }
  }
  $("botao-pedir").disabled = true;
  try {
    const p = await api("/ia/analises", { method: "POST", body: JSON.stringify({ investigacao: estado.caso, foco }) });
    $("msg-pedido").textContent = `Análise ${p.id.slice(0, 8)} na fila. O andamento aparece no histórico.`;
    carregarHistorico();
  } catch (e) { $("msg-pedido").textContent = e.message; }
  finally { $("botao-pedir").disabled = false; }
});

// ── histórico e acompanhamento ──────────────────────────────────────────────
async function carregarHistorico() {
  clearTimeout(estado.timer);
  const caso = estado.caso;
  let lista = [];
  try { lista = await api("/ia/analises?investigacao=" + encodeURIComponent(caso)); } catch (e) { /* mantém vazio */ }
  if (caso !== estado.caso) return;
  $("historico").replaceChildren(...(lista.length ? lista.map(linhaHistorico)
    : [el("tr", {}, el("td", { colspan: 5, class: "sub", text: "Nenhuma análise solicitada ainda." }))]));
  if (lista.some(a => a.status === "na_fila" || a.status === "processando")) {
    estado.timer = setTimeout(carregarHistorico, 3000);
  }
}

function descreverFoco(f) {
  if (f.tipo === "investigacao") return "Investigação inteira";
  // CPF nunca aparece inteiro na tela, mesmo para a equipe (como em dossie.formatar_documento).
  const v = /^\d{11}$/.test(f.valor || "") ? `***.${f.valor.slice(3, 6)}.${f.valor.slice(6, 9)}-**` : f.valor;
  return `${f.tipo}: ${v ?? ""}`;
}

function linhaHistorico(a) {
  const pronta = a.status === "concluida" || a.status === "concluida_com_falhas";
  const andamento = a.status === "processando"
    ? el("span", {}, el("progress", { max: 100, value: a.progresso }), " ", a.etapa || "")
    : (a.erro ? el("span", { class: "erro", text: a.erro }) : (a.etapa || ""));
  return el("tr", {},
    el("td", { text: `${data(a.criadoEm)} · ${a.solicitante || ""}` }),
    el("td", { text: descreverFoco(a.foco) }),
    el("td", {}, el("span", { class: "selo " + a.status, text: STATUS[a.status] || a.status })),
    el("td", {}, andamento),
    el("td", {}, pronta ? el("button", { class: "secundario", onclick: () => abrirRelatorio(a.id), text: "Abrir relatório" }) : ""));
}

// ── relatório ───────────────────────────────────────────────────────────────
async function abrirRelatorio(id) {
  const r = await api(PREFIXO + id);
  const rel = r.relatorio;
  const achados = Object.fromEntries(rel.achados.map(a => [a.id, a]));
  const art = $("relatorio");
  const secoes = Object.fromEntries(rel.secoes.map(x => [x.numero, x]));
  art.replaceChildren(
    el("div", { class: "secao" },
      el("h2", { text: "Relatório investigativo" }),
      estado.publico ? el("p", { class: "aviso", text: "Visão pública: pessoas e empresas aparecem só por rótulos (PESSOA_001, EMPRESA_002). Documentos, nomes e a origem das evidências ficam restritos à equipe de análise." }) : null,
      el("p", { class: "sub", text: `${rel.objeto} · ${descreverFoco(rel.foco)} · versão ${rel.versao} · modelo ${rel.modelo} · ${STATUS[r.status]}` }),
      el("p", { class: "aviso", text: rel.aviso }),
      el("div", { class: "acoes" },
        el("a", { class: "botao", href: BASE + PREFIXO + id + "/pdf", text: "Exportar PDF" }),
        !estado.publico && estado.perfil !== "leitor" ? el("a", { class: "botao secundario", href: BASE + "/ia/analises/" + id + "/envio",
          target: "_blank", rel: "noopener", text: "Ver o que foi enviado à IA" }) : null,
        el("button", { class: "secundario", onclick: () => window.print(), text: "Imprimir" })),
      el("h3", { text: "Equipe de agentes" }),
      tabela(["Agente", "Situação", "Detalhe"], rel.agentes.map(e => [e.nome, e.situacao,
        Object.entries(e).filter(([k]) => !["agente", "nome", "situacao"].includes(k)).map(([k, v]) => `${k}: ${v}`).join(", ")])),
      el("h3", { text: "Seções" }),
      el("ol", { class: "indice" }, rel.secoes.map(x => el("li", {}, el("a", { href: "#secao-" + x.numero, text: x.titulo }))))),
    ...rel.secoes.map(x => secao(x, achados)),
    anexos(rel));
  mostrar("relatorio");
  art.scrollIntoView({ behavior: "smooth" });
}

function cartaoAchado(a) {
  return el("div", { class: "achado " + a.classe, id: "achado-" + a.id },
    el("span", { class: "selo " + a.classe, text: CLASSES[a.classe] }),
    el("span", { class: "selo " + a.criticidade, text: "criticidade " + a.criticidade }),
    el("span", { class: "meta", text: ` ${a.agenteNome} · ${a.tipologia} · ${a.id}` }),
    el("h4", { text: a.titulo }),
    el("p", { text: a.texto }),
    a.justificativa ? el("p", { class: "just", text: "Justificativa técnica: " + a.justificativa }) : null,
    a.classe !== a.classeOriginal ? el("p", { class: "meta", text: `Classe proposta: ${CLASSES[a.classeOriginal] || "—"}; ajustada na validação.` }) : null,
    a.parecerEvidencias ? el("p", { class: "meta", text: `Analista de evidências: ${a.parecerEvidencias.parecer} — ${a.parecerEvidencias.motivo}` }) : null,
    a.checagem && a.checagem.notas.length ? el("p", { class: "meta", text: "Checagens: " + a.checagem.notas.join("; ") }) : null,
    el("p", { class: "refs", text: "Referências: " + (a.referencias.join(", ") || "nenhuma") +
      (a.entidades && a.entidades.length ? " · Entidades: " + a.entidades.join(", ") : "") }));
}

function listaAchados(ids, achados) {
  const validos = (ids || []).filter(i => achados[i]);
  return validos.length ? el("div", {}, el("h3", { text: "Achados dos agentes" }), validos.map(i => cartaoAchado(achados[i]))) : null;
}

function secao(x, achados) {
  const d = x.dados || {};
  const corpo = [];
  if (x.texto) corpo.push(el("p", { class: "texto", text: x.texto }));
  switch (x.numero) {
    case 1:
      corpo.push(tabela(["Registros", "Alertas calculados", "Achados", "Fatos", "Indícios", "Hipóteses", "Inconclusivos"],
        [[d.registros, d.alertas, d.achados, d.porClasse.fato, d.porClasse.indicio, d.porClasse.hipotese, d.porClasse.inconclusivo]]));
      break;
    case 2:
      corpo.push(tabela(["Entidade", "Natureza", "Papéis", "Registros", "Valor", "Sanções", "PEP"],
        d.entidades.map(e => [e.documento || e.pseudonimo, e.natureza, Object.entries(e.papeis).map(([k, v]) => `${k} (${v})`).join(", "),
          e.quantidadeRegistros, reais(e.valor), e.sancoes, e.pep ? "sim" : "—"]), [3, 4, 5]));
      corpo.push(el("h3", { text: "Órgãos públicos" }),
        tabela(["Órgão", "Nome", "Registros", "Valor"], d.orgaos.map(o => [o.orgao, o.nome || "—", o.registros, reais(o.valor)]), [2, 3]));
      break;
    case 3:
      corpo.push(el("p", { class: "sub", text: "Objeto: " + d.objeto }));
      break;
    case 4:
      corpo.push(el("h3", { text: "Consultas realizadas" }),
        tabela(["Fonte", "Filtros", "Registros"], d.consultas.map(c => [c.fonte,
          Object.entries(c.filtros || {}).map(([k, v]) => `${k}=${v}`).join(", ") || "—", c.quantidade ?? "—"]), [2]),
        el("h3", { text: "Evidências" }),
        tabela(["Referência", "Origem", "SHA-256", "Coletado em"], d.evidencias.map(e => [e.id.slice(0, 16), link(e.origem),
          (e.sha256 || "—").slice(0, 24) + "…", data(e.coletadoEm)])));
      if (d.plataforma && d.plataforma.consultada) corpo.push(el("h3", { text: "Fontes da plataforma cruzadas" }),
        el("p", { class: "sub", text: `${d.plataforma.registrosEncontrados} ocorrência(s) dos ${d.plataforma.cnpjsConsultados} CNPJs da investigação em ${d.plataforma.fontesComOcorrencia} de ${d.plataforma.fontesComDados} fontes com dados (/app/fontes).` }),
        tabela(["Fonte", "Categoria", "Ocorrências", "Empresas"], d.plataforma.porFonte.map(f => [f.nome, (f.categoria || "—").replace(/_/g, " ").toLowerCase(), f.registros, f.entidades]), [2, 3]));
      if (d.cadastros && d.cadastros.length) corpo.push(el("h3", { text: "Cadastros oficiais cruzados" }),
        tabela(["Cadastro", "Arquivo", "Referência"], d.cadastros.map(c => [c[0], link(c[1]), c[2] || "—"])));
      break;
    case 5:
      corpo.push(tabela(["Rubrica", "Registros", "Total", "Cálculo"], d.totais.map(t => [t.tipo, t.quantidade, reais(t.total), t.calculo]), [1, 2]));
      if (d.orcamento.length) corpo.push(el("h3", { text: "Execução orçamentária" }), tabela(
        ["Órgão", "Exercício", "Dotação atualizada", "Empenhado", "Pago", "% pago/dotação"],
        d.orcamento.map(b => [b.orgao, b.exercicio, reais(b.indicadores.ORCAMENTO_ATUALIZADO), reais(b.indicadores.EMPENHO),
          reais(b.indicadores.PAGAMENTO), b.indicadores.EXECUCAO_FINANCEIRA_PERCENTUAL ?? "—"]), [2, 3, 4, 5]));
      corpo.push(barras("Valores por mês", d.serieMensal.slice(-24).map(m => m.mes),
        [["Empenho", "#96aac8", d.serieMensal.slice(-24).map(m => +m.EMPENHO || 0)],
         ["Liquidação", "#e6aa50", d.serieMensal.slice(-24).map(m => +m.LIQUIDACAO || 0)],
         ["Pagamento", "#1f5ea0", d.serieMensal.slice(-24).map(m => +m.PAGAMENTO || 0)]]));
      break;
    case 6: {
      const top = d.contratoVersusPago.slice(0, 12);
      corpo.push(barras("Contratado × pago (maiores contratos)", top.map(c => c.contrato.slice(-12)),
        [["Contratado", "#96aac8", top.map(c => +c.contratado || 0)], ["Pago", "#cd5a1e", top.map(c => +c.pago || 0)]]));
      corpo.push(tabela(["Contrato", "Fornecedor", "Contratado", "Aditivos", "Empenhado", "Pago", "Pago − contratado", "Cálculo"],
        d.contratoVersusPago.map(c => [c.contrato, c.fornecedor || "—", reais(c.contratado), reais(c.aditivos), reais(c.empenhado),
          reais(c.pago), c.diferencaPagoContratado ? reais(c.diferencaPagoContratado) : "—", c.calculo]), [2, 3, 4, 5, 6]));
      if (d.concentracao.length) corpo.push(el("h3", { text: "Concentração de pagamentos" }), tabela(
        ["Órgão", "Fornecedor", "%", "Pagamentos", "Valor"],
        [...d.concentracao].sort((a, b) => b.percentual - a.percentual).map(c => [c.orgao, c.fornecedor, c.percentual + "%", c.pagamentos, reais(c.valor)]), [2, 3, 4]));
      break;
    }
    case 7:
      corpo.push(rede(d));
      break;
    case 8:
      corpo.push(...(x.achados.length ? x.achados.filter(i => achados[i]).map(i => cartaoAchado(achados[i]))
        : [el("p", { class: "sub", text: "Nenhum fato ou indício sustentado por referência verificável." })]));
      corpo.push(el("h3", { text: "Alertas calculados pelo sistema" }), tabela(["Alerta", "Tipo", "Categoria", "Confiança", "Valor", "Descrição"],
        d.alertasCalculados.map(a => [a.id.slice(0, 12), a.tipo, a.categoria, a.confianca, a.valor ? reais(a.valor) : "—", a.descricao]), [4]));
      return montarSecao(x, corpo);
    case 9:
      corpo.push(...(d.padroes.length ? d.padroes.map(p => el("div", { class: "achado" }, el("h4", { text: p.titulo }),
        el("p", { text: p.descricao }), el("p", { class: "refs" }, "Sustentado por: ",
          ...p.achados.map(i => el("a", { href: "#achado-" + i, text: i + " " })))))
        : [el("p", { class: "sub", text: "Nenhum padrão sustentado por achado validado." })]));
      break;
    case 10:
      corpo.push(linhaDoTempo(d.eventos), tabela(["Data", "Evento", "Valor", "Contrato", "Fonte", "Referência"],
        d.eventos.slice(0, 200).map(e => [e.data, e.evento, e.valor ? reais(e.valor) : "—", e.contrato || "—", e.fonte, e.referencia.slice(0, 12)]), [2]));
      break;
    case 11:
      corpo.push(tabela(["Alerta", "Tipo", "Valor", "Como foi calculado"],
        d.alertasComValor.map(a => [a.alerta.slice(0, 12), a.tipo, reais(a.valor), a.calculo || "ver descrição do alerta"]), [2]));
      if (d.somaDosValoresApontados) corpo.push(el("p", {}, el("strong", { text: "Soma dos valores apontados: " + reais(d.somaDosValoresApontados) })));
      corpo.push(el("p", { class: "sub", text: d.observacao }));
      break;
    case 12:
      corpo.push(...d.porAchado.map(item => el("div", { class: "achado " + item.classe },
        el("h4", {}, el("a", { href: "#achado-" + item.achado, text: item.achado }), " — " + item.titulo),
        item.evidencias.length ? el("ul", {}, item.evidencias.map(e => el("li", {},
          `${e.natureza} ${e.referencia.slice(0, 16)} · ${e.tipo}` + (e.fonte ? ` · ${e.fonte}` : "") + (e.data ? ` · ${e.data}` : "")
          + (e.valor ? ` · ${reais(e.valor)}` : "") + (e.calculo ? ` · cálculo: ${e.calculo}` : "")
          + (e.sha256 ? ` · SHA-256 ${e.sha256.slice(0, 16)}…` : "") + " ", e.origem ? link(e.origem, "fonte original") : "")))
          : el("p", { class: "sub", text: "Sem evidência verificável." }))));
      break;
    case 13: {
      const crit = d.criticidade;
      corpo.push(barras("Achados por criticidade", ["baixa", "média", "alta", "crítica"],
        [["Achados", "#cd5a1e", [crit.baixa, crit.media, crit.alta, crit.critica]]], v => String(Math.round(v))));
      corpo.push(tabela(["Entidade", "Pontuação (0–100)", "Nível", "Sinais"], d.entidades.filter(r => r.pontuacao)
        .map(r => [r.entidade, r.pontuacao, r.nivel, r.sinais.slice(0, 6).map(s => s.sinal).join(", ")]), [1]));
      corpo.push(el("p", { class: "sub", text: d.metodo }));
      break;
    }
    case 14:
      corpo.push(el("h3", { text: "Lacunas de informação" }), el("ul", {}, (d.lacunas.length ? d.lacunas : ["Nenhuma registrada."]).map(t => el("li", { text: t }))),
        el("h3", { text: "Diligências complementares" }), el("ul", {}, (d.diligencias.length ? d.diligencias : ["Nenhuma proposta."]).map(t => el("li", { text: t }))));
      if (d.contradicoes.length) corpo.push(el("h3", { text: "Contradições entre achados" }),
        el("ul", {}, d.contradicoes.map(c => el("li", { text: `${c.descricao} (${c.achados.join(", ")})` }))));
      break;
    case 15:
      corpo.push(el("ol", {}, d.recomendacoes.map(r => el("li", { text: r }))));
      break;
  }
  if (x.achados && x.numero !== 8) corpo.push(listaAchados(x.achados, achados));
  return montarSecao(x, corpo);
}

function montarSecao(x, corpo) {
  return el("section", { class: "secao", id: "secao-" + x.numero }, el("h2", { text: `${x.numero}. ${x.titulo}` }), ...corpo);
}

function anexos(rel) {
  const demais = rel.achados.filter(a => a.classe === "hipotese" || a.classe === "inconclusivo");
  return el("section", { class: "secao" }, el("h2", { text: "Anexos" }),
    el("h3", { text: "A. Hipóteses e pontos inconclusivos" }),
    ...(demais.length ? demais.map(cartaoAchado) : [el("p", { class: "sub", text: "Nenhum." })]),
    el("h3", { text: "B. Afirmações descartadas na validação" }),
    tabela(["Agente", "Motivo", "Texto"], (rel.descartes || []).map(x => [x.agente || "—", x.motivo || "—", x.texto || "—"])));
}

// ── gráficos (SVG) ──────────────────────────────────────────────────────────
function barras(titulo, rotulos, series, formato = v => reais(v)) {
  if (!rotulos.length || !series.some(([, , v]) => v.some(Boolean))) return null;
  const L = 760, A = 220, m = { e: 80, d: 10, t: 10, b: 30 };
  const max = Math.max(...series.flatMap(([, , v]) => v), 1);
  const g = s("svg", { viewBox: `0 0 ${L} ${A}`, class: "grafico", role: "img", "aria-label": titulo });
  const largura = (L - m.e - m.d) / rotulos.length, barra = Math.max(1, largura * 0.8 / series.length);
  for (const f of [0, 0.5, 1]) {
    const y = m.t + (A - m.t - m.b) * (1 - f);
    g.append(s("line", { x1: m.e, x2: L - m.d, y1: y, y2: y, stroke: "currentColor", "stroke-opacity": 0.15 }),
      s("text", { x: m.e - 6, y: y + 3, "text-anchor": "end" }, formato(max * f)));
  }
  rotulos.forEach((r, i) => {
    series.forEach(([nome, cor, v], j) => {
      const h = (A - m.t - m.b) * (v[i] / max);
      const ret = s("rect", { x: m.e + i * largura + largura * 0.1 + j * barra, y: A - m.b - h, width: barra, height: h, fill: cor });
      ret.append(s("title", {}, `${nome} · ${r}: ${formato(v[i])}`));
      g.append(ret);
    });
    if (rotulos.length <= 14 || i % Math.ceil(rotulos.length / 14) === 0)
      g.append(s("text", { x: m.e + i * largura + largura / 2, y: A - m.b + 14, "text-anchor": "middle" }, r));
  });
  const leg = el("div", { class: "legenda" }, series.map(([nome, cor]) => { const i = el("i"); i.style.background = cor; return el("span", {}, i, nome); }));
  return el("figure", {}, el("figcaption", { class: "sub", text: titulo }), g, series.length > 1 ? leg : null);
}

function linhaDoTempo(eventos) {
  if (!eventos.length) return el("p", { class: "sub", text: "Sem eventos datados." });
  const conta = {};
  for (const e of eventos) conta[e.data.slice(0, 7)] = (conta[e.data.slice(0, 7)] || 0) + 1;
  const meses = Object.keys(conta).sort().slice(-36);
  return barras("Eventos por mês", meses, [["Eventos", "#1f5ea0", meses.map(m => conta[m])]], v => String(Math.round(v)));
}

function rede(d) {
  if (!d.nos.length) return el("p", { class: "sub", text: "Sem relacionamentos neste recorte." });
  const nos = [...d.nos].sort((a, b) => b.grau - a.grau).slice(0, 80);
  const ids = new Set(nos.map(n => n.id));
  const arestas = d.arestas.filter(a => ids.has(a.de) && ids.has(a.para));
  const L = 760, A = 520;
  // Layout por forças (determinístico): parte de um círculo e itera repulsão + molas.
  const p = {};
  nos.forEach((n, i) => { const t = 2 * Math.PI * i / nos.length; p[n.id] = { x: L / 2 + 200 * Math.cos(t), y: A / 2 + 200 * Math.sin(t) }; });
  for (let it = 0; it < 250; it++) {
    const f = Object.fromEntries(nos.map(n => [n.id, { x: 0, y: 0 }]));
    for (let i = 0; i < nos.length; i++) for (let j = i + 1; j < nos.length; j++) {
      const a = p[nos[i].id], b = p[nos[j].id];
      let dx = a.x - b.x, dy = a.y - b.y, d2 = dx * dx + dy * dy || 0.01;
      const k = 2200 / d2, dist = Math.sqrt(d2);
      f[nos[i].id].x += k * dx / dist; f[nos[i].id].y += k * dy / dist;
      f[nos[j].id].x -= k * dx / dist; f[nos[j].id].y -= k * dy / dist;
    }
    for (const a of arestas) {
      const u = p[a.de], v = p[a.para], dx = v.x - u.x, dy = v.y - u.y;
      f[a.de].x += dx * 0.02; f[a.de].y += dy * 0.02; f[a.para].x -= dx * 0.02; f[a.para].y -= dy * 0.02;
    }
    for (const n of nos) {
      f[n.id].x += (L / 2 - p[n.id].x) * 0.01; f[n.id].y += (A / 2 - p[n.id].y) * 0.01;
      p[n.id].x = Math.min(L - 30, Math.max(30, p[n.id].x + Math.max(-10, Math.min(10, f[n.id].x))));
      p[n.id].y = Math.min(A - 20, Math.max(20, p[n.id].y + Math.max(-10, Math.min(10, f[n.id].y))));
    }
  }
  const g = s("svg", { viewBox: `0 0 ${L} ${A}`, class: "grafico", role: "img", "aria-label": "Rede de conexões" });
  for (const a of arestas) {
    const l = s("line", { x1: p[a.de].x, y1: p[a.de].y, x2: p[a.para].x, y2: p[a.para].y, stroke: "currentColor", "stroke-opacity": 0.3 });
    l.append(s("title", {}, `${a.tipo}${a.data ? " · " + a.data : ""}${a.fonte ? " · " + a.fonte : ""}`));
    g.append(l);
  }
  for (const n of nos) {
    const c = s("circle", { cx: p[n.id].x, cy: p[n.id].y, r: 4 + Math.min(8, n.grau), fill: CORES[n.tipo] || "#969696" });
    c.append(s("title", {}, `${n.rotulo} (${n.tipo}) · ${n.grau} vínculo(s)`));
    g.append(c, s("text", { x: p[n.id].x, y: p[n.id].y - 8 - Math.min(8, n.grau), "text-anchor": "middle" }, String(n.rotulo).slice(0, 30)));
  }
  const rot = Object.fromEntries(d.nos.map(n => [n.id, n.rotulo]));
  const leg = el("div", { class: "legenda" }, Object.entries(CORES).filter(([k]) => nos.some(n => n.tipo === k))
    .map(([k, cor]) => { const i = el("i"); i.style.background = cor; return el("span", {}, i, k); }));
  return el("div", {},
    el("p", { class: "sub", text: `${d.totalNos} nós e ${d.totalArestas} vínculos; o diagrama mostra os ${nos.length} mais conectados.` }),
    g, leg,
    tabela(["De", "Vínculo", "Para", "Data", "Fonte"], d.arestas.slice(0, 200).map(a => [rot[a.de] || a.de, a.tipo, rot[a.para] || a.para, a.data || "—", a.fonte || "—"])));
}

iniciar();
