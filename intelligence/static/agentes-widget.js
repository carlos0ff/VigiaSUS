/* Bloco "Análises dos agentes de IA" na tela /app/agente do frontend publicado.
 *
 * O código-fonte Angular dessa tela não está no repositório, então o nginx do
 * frontend acrescenta este script ao index.html. Ele só age na rota /app/agente:
 * lê a lista pública (pseudonimizada) do serviço intelligence, mostra o
 * andamento de cada análise em tempo real e abre o relatório na própria tela.
 * Todo texto vindo da API entra por textContent.
 */
(function () {
  "use strict";
  var API = new URL("api/intelligence", document.baseURI).href;
  var ID = "vigiasus-analises-ia";
  var RAPIDO = 2000, LENTO = 15000;  // com análise em andamento, consulta a cada 2 s
  var CLASSES = { fato: "fatos", indicio: "indícios", hipotese: "hipóteses", inconclusivo: "inconclusivos" };
  var STATUS = { na_fila: "Na fila", processando: "Em análise", concluida: "Concluída",
    concluida_com_falhas: "Concluída com falhas", falhou: "Não concluída" };
  var ALVO = { investigacao: "Investigação inteira", pessoa: "Pessoa", empresa: "Empresa", orgao: "Órgão", contrato: "Contrato" };
  var EQUIPE = [
    ["Lisbeth", "Auditora financeira: orçamento, empenhos, liquidações e pagamentos"],
    ["Monk", "Auditor de contratos: licitações, aditivos, preços e execução"],
    ["Mulder", "Analista societário: empresas, sócios e vínculos"],
    ["Conan", "Analista de lavagem: caminho do dinheiro e ocultação"],
    ["L", "Analista de evidências: confronta os achados e aponta lacunas"],
    ["Sherlock", "Relator investigativo: redige o relatório final"]
  ];
  var timer = null, lista = null, aberto = null, atualizadoEm = 0, falhou = false;
  var cartoes = {};  // id -> { el, assinatura }

  function el(tag, cls, texto) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (texto !== undefined && texto !== null) e.textContent = String(texto);
    return e;
  }

  function naRota() { return /\/app\/agente\/?$/.test(location.pathname); }

  function duracao(seg) {
    seg = Math.max(0, Math.floor(seg));
    if (seg < 60) return seg + " s";
    var m = Math.floor(seg / 60), s = seg % 60;
    if (m < 60) return m + " min " + (s < 10 ? "0" : "") + s + " s";
    return Math.floor(m / 60) + " h " + (m % 60) + " min";
  }

  function dataHora(ts) { return ts ? new Date(ts * 1000).toLocaleString("pt-BR", { dateStyle: "short", timeStyle: "short" }) : "—"; }

  // O aviso "Desabilitado neste ambiente" do agente de coleta não se aplica à demo: some da tela.
  function ocultarAviso(raiz) {
    var nos = raiz.querySelectorAll("p, span, div, strong, h2, h3");
    for (var i = 0; i < nos.length; i++) {
      var n = nos[i];
      if (n.children.length || n.textContent.trim() !== "Desabilitado neste ambiente") continue;
      // Esconde só o cartão de estado do agente (section.estado), nunca a página inteira.
      var bloco = n.closest("section");
      if (!bloco || !raiz.contains(bloco) || bloco.id === ID || bloco.querySelector("#" + ID) ||
          bloco.textContent.length > 600) continue;
      if (bloco.style.display !== "none") bloco.style.display = "none";
    }
  }

  function ancora(raiz) {
    var titulos = raiz.querySelectorAll("h2, h3");
    for (var i = 0; i < titulos.length; i++) {
      if (titulos[i].textContent.trim() !== "Cobertura nacional") continue;
      var b = titulos[i];
      while (b.parentElement && b.parentElement !== raiz && b.parentElement.children.length < 4) b = b.parentElement;
      return b;
    }
    return null;
  }

  function montar(raiz) {
    var sec = el("section", "vgs");
    sec.id = ID;
    var cab = el("div", "vgs-cab");
    var tit = el("div");
    tit.appendChild(el("h2", "vgs-titulo", "Análises dos agentes de IA"));
    tit.appendChild(el("p", "vgs-sub", "Seis detetives (Lisbeth, Monk, Mulder, Conan, L e Sherlock) cruzam os dados de cada investigação. Visão pública: pessoas e empresas " +
      "aparecem só por rótulos (PESSOA_001, EMPRESA_002). Indícios não são prova; todo apontamento passa por revisão humana."));
    cab.appendChild(tit);
    var vivo = el("span", "vgs-vivo");
    vivo.appendChild(el("i", "vgs-ponto"));
    vivo.appendChild(el("span", "vgs-vivo-txt", "conectando…"));
    cab.appendChild(vivo);
    sec.appendChild(cab);
    sec.appendChild(el("div", "vgs-kpis"));
    sec.appendChild(el("div", "vgs-lista"));
    var a = ancora(raiz);
    if (a && a.parentElement) a.parentElement.insertBefore(sec, a);
    else (raiz.firstElementChild || raiz).appendChild(sec);
    cartoes = {};
    return sec;
  }

  function kpis(sec) {
    var caixa = sec.querySelector(".vgs-kpis");
    var concl = lista.filter(function (a) { return a.porClasse; });
    var soma = function (c) { return concl.reduce(function (t, a) { return t + (a.porClasse[c] || 0); }, 0); };
    var itens = [
      ["Análises", lista.length, "solicitadas"],
      ["Em andamento", lista.filter(function (a) { return a.status === "processando"; }).length,
        lista.filter(function (a) { return a.status === "na_fila"; }).length + " na fila"],
      ["Concluídas", concl.length, lista.filter(function (a) { return a.status === "falhou"; }).length + " não concluídas"],
      ["Achados com lastro", soma("fato") + soma("indicio"), soma("fato") + " fatos · " + soma("indicio") + " indícios"]
    ];
    caixa.replaceChildren.apply(caixa, itens.map(function (k) {
      var c = el("div", "vgs-kpi");
      c.appendChild(el("span", "vgs-kpi-rot", k[0]));
      c.appendChild(el("strong", "vgs-kpi-val", k[1]));
      c.appendChild(el("span", "vgs-kpi-sub", k[2]));
      return c;
    }));
  }

  function esteira(etapa) {
    var m = /Agente (\d)/.exec(etapa || "");
    var atual = m ? Number(m[1]) - 1 : -1;
    var box = el("ol", "vgs-esteira");
    EQUIPE.forEach(function (ag, i) {
      var estado = i < atual ? "feito" : i === atual ? "agora" : "depois";
      var li = el("li", "vgs-passo vgs-" + estado);
      li.title = (i + 1) + ". " + ag[0] + " — " + ag[1];
      li.appendChild(el("span", "vgs-bola", i < atual ? "✓" : String(i + 1)));
      li.appendChild(el("span", "vgs-nome", ag[0]));
      li.appendChild(el("span", "vgs-papel", ag[1].split(":")[0]));
      box.appendChild(li);
    });
    return box;
  }

  function cartao(a, posicaoFila) {
    var c = el("article", "vgs-card vgs-st-" + a.status);
    var topo = el("div", "vgs-card-topo");
    topo.appendChild(el("span", "vgs-badge vgs-b-" + a.status, STATUS[a.status] || a.status));
    var t = el("div", "vgs-card-tit");
    t.appendChild(el("strong", null, String(a.objeto).trim()));
    t.appendChild(el("span", "vgs-meta", (ALVO[a.foco.tipo] || a.foco.tipo) + (a.foco.valor ? ": " + a.foco.valor : "") +
      " · solicitada em " + dataHora(a.criadoEm) + (a.modelo ? " · modelo " + a.modelo : "")));
    topo.appendChild(t);
    c.appendChild(topo);

    if (a.status === "processando") {
      var barra = el("div", "vgs-barra");
      var cheio = el("div", "vgs-barra-cheio");
      cheio.style.width = Math.max(2, a.progresso || 0) + "%";
      barra.appendChild(cheio);
      c.appendChild(barra);
      var linha = el("div", "vgs-linha");
      linha.appendChild(el("span", null, (a.etapa || "Preparando") + " · " + (a.progresso || 0) + "%"));
      var rel = el("span", "vgs-relogio");
      rel.dataset.inicio = a.iniciadoEm || a.criadoEm;
      rel.dataset.prefixo = "rodando há ";
      linha.appendChild(rel);
      c.appendChild(linha);
      c.appendChild(esteira(a.etapa));
    } else if (a.status === "na_fila") {
      var lf = el("div", "vgs-linha");
      lf.appendChild(el("span", null, posicaoFila === 1 ? "Próxima da fila: começa assim que a análise atual terminar."
        : "Posição " + posicaoFila + " na fila."));
      var rf = el("span", "vgs-relogio"); rf.dataset.inicio = a.criadoEm; rf.dataset.prefixo = "aguardando há ";
      lf.appendChild(rf);
      c.appendChild(lf);
    } else if (a.porClasse) {
      var rod = el("div", "vgs-rodape");
      var chips = el("div", "vgs-chips");
      Object.keys(CLASSES).forEach(function (k) {
        chips.appendChild(el("span", "vgs-chip vgs-c-" + k, (a.porClasse[k] || 0) + " " + CLASSES[k]));
      });
      rod.appendChild(chips);
      var info = el("span", "vgs-meta", "concluída em " + dataHora(a.finalizadoEm) +
        (a.iniciadoEm && a.finalizadoEm ? " · levou " + duracao(a.finalizadoEm - a.iniciadoEm) : ""));
      rod.appendChild(info);
      var b = el("button", "vgs-botao" + (aberto === a.id ? " vgs-ativo" : ""), aberto === a.id ? "Fechar relatório" : "Ver relatório");
      b.type = "button";
      b.addEventListener("click", function () { abrir(a); });
      rod.appendChild(b);
      var conv = el("button", "vgs-botao", "Conversar ✦");
      conv.type = "button";
      conv.title = "Perguntar aos agentes sobre esta análise";
      conv.addEventListener("click", function () { abrirChat(a.id); });
      rod.appendChild(conv);
      c.appendChild(rod);
    } else if (a.status === "falhou") {
      c.appendChild(el("div", "vgs-linha", "A análise não pôde ser concluída. A equipe pode solicitá-la novamente."));
    }
    return c;
  }

  function desenhar(sec) {
    kpis(sec);
    var caixa = sec.querySelector(".vgs-lista");
    if (!lista.length) { caixa.replaceChildren(el("p", "vgs-vazio", "Nenhuma análise realizada ainda.")); cartoes = {}; return; }
    var fila = lista.filter(function (a) { return a.status === "na_fila"; })
      .sort(function (x, y) { return x.criadoEm - y.criadoEm; }).map(function (a) { return a.id; });
    // Ordem: em análise, fila, concluídas (mais recentes primeiro).
    var peso = { processando: 0, na_fila: 1 };
    var ordem = lista.slice(0, 20).sort(function (x, y) {
      var px = peso[x.status] === undefined ? 2 : peso[x.status], py = peso[y.status] === undefined ? 2 : peso[y.status];
      return px - py || (y.finalizadoEm || y.criadoEm) - (x.finalizadoEm || x.criadoEm);
    });
    var novos = {};
    var filhos = ordem.map(function (a) {
      var pos = fila.indexOf(a.id) + 1;
      // Só recria o cartão que mudou: a animação e o relógio não reiniciam a cada consulta.
      var assinatura = [a.status, a.etapa, a.progresso, a.porClasse && JSON.stringify(a.porClasse), pos, aberto === a.id].join("|");
      var atual = cartoes[a.id];
      if (atual && atual.assinatura === assinatura) { novos[a.id] = atual; return atual.el; }
      var novo = { el: cartao(a, pos), assinatura: assinatura };
      if (atual && a.status === "processando") {
        // Mantém a barra animando a partir da largura anterior.
        var velho = atual.el.querySelector(".vgs-barra-cheio"), cheio = novo.el.querySelector(".vgs-barra-cheio");
        if (velho && cheio) { var w = cheio.style.width; cheio.style.width = velho.style.width; requestAnimationFrame(function () { cheio.style.width = w; }); }
      }
      novos[a.id] = novo;
      return novo.el;
    });
    cartoes = novos;
    filhos.forEach(function (f, i) { if (caixa.children[i] !== f) caixa.insertBefore(f, caixa.children[i] || null); });
    while (caixa.children.length > filhos.length) caixa.removeChild(caixa.lastChild);
    relogios();
  }

  function relogios() {
    var sec = document.getElementById(ID);
    if (!sec) return;
    var agora = Date.now() / 1000;
    var rs = sec.querySelectorAll(".vgs-relogio");
    for (var i = 0; i < rs.length; i++) rs[i].textContent = rs[i].dataset.prefixo + duracao(agora - Number(rs[i].dataset.inicio));
    var txt = sec.querySelector(".vgs-vivo-txt"), vivo = sec.querySelector(".vgs-vivo");
    if (!txt) return;
    if (falhou) { vivo.className = "vgs-vivo vgs-off"; txt.textContent = "sem conexão com o serviço de inteligência"; return; }
    vivo.className = "vgs-vivo";
    var seg = atualizadoEm ? Math.round(agora - atualizadoEm / 1000) : null;
    txt.textContent = seg === null ? "conectando…" : "ao vivo · atualizado " + (seg <= 1 ? "agora" : "há " + seg + " s");
  }

  // Relatório completo (versão pública) aberto dentro da própria tela.
  function abrir(a) {
    var sec = document.getElementById(ID);
    if (!sec) return;
    var antigo = sec.querySelector(".vgs-relatorio");
    if (antigo) antigo.remove();
    if (aberto === a.id) { aberto = null; desenhar(sec); return; }
    aberto = a.id;
    var url = API + "/ia/painel?publico=1&embutido=1&analise=" + encodeURIComponent(a.id);
    var painel = el("div", "vgs-relatorio");
    var topo = el("div", "vgs-relatorio-topo");
    topo.appendChild(el("strong", null, "Relatório · " + a.objeto));
    var acoes = el("div", "vgs-acoes");
    var nova = el("a", "vgs-link", "Abrir em nova aba ↗"); nova.href = url.replace("&embutido=1", ""); nova.target = "_blank"; nova.rel = "noopener";
    var pdf = el("a", "vgs-link", "Baixar PDF"); pdf.href = API + "/ia/publico/analises/" + encodeURIComponent(a.id) + "/pdf";
    var fechar = el("button", "vgs-botao", "Fechar ✕"); fechar.type = "button";
    fechar.addEventListener("click", function () { abrir(a); });
    acoes.appendChild(nova); acoes.appendChild(pdf); acoes.appendChild(fechar);
    topo.appendChild(acoes);
    painel.appendChild(topo);
    var quadro = el("iframe", "vgs-quadro");
    quadro.src = url;
    quadro.title = "Relatório dos agentes de IA";
    var ajustar = setInterval(function () {
      if (!document.body.contains(quadro)) return clearInterval(ajustar);
      try {
        var h = quadro.contentDocument && quadro.contentDocument.documentElement.scrollHeight;
        if (h && Math.abs(h - quadro.offsetHeight) > 8) quadro.style.height = h + "px";
      } catch (e) { clearInterval(ajustar); }
    }, 500);
    painel.appendChild(quadro);
    sec.appendChild(painel);
    desenhar(sec);
    painel.scrollIntoView({ behavior: "smooth", block: "start" });
  }

  function atualizar(sec) {
    fetch(API + "/ia/publico/analises", { credentials: "same-origin", cache: "no-store" })
      .then(function (r) { if (!r.ok) throw new Error("HTTP " + r.status); return r.json(); })
      .then(function (l) { lista = l; falhou = false; atualizadoEm = Date.now(); desenhar(sec); })
      .catch(function () { falhou = true; relogios(); })
      .finally(function () {
        var ativo = (lista || []).some(function (a) { return a.status === "na_fila" || a.status === "processando"; });
        clearTimeout(timer);
        timer = setTimeout(verificar, ativo && !document.hidden ? RAPIDO : LENTO);
      });
  }

  function verificar() {
    clearTimeout(timer);
    if (!naRota()) return;
    var raiz = document.querySelector("app-agente");
    if (!raiz || !raiz.querySelector("h2, h3")) { timer = setTimeout(verificar, 300); return; }
    ocultarAviso(raiz);
    var sec = document.getElementById(ID) || montar(raiz);
    atualizar(sec);
  }

  var estilo = el("style");
  estilo.textContent = [
    ".vgs{margin:28px 0;--vgs-borda:rgba(148,163,184,.22);--vgs-fundo:rgba(148,163,184,.05);--vgs-azul:#6f8cff;--vgs-verde:#34d399;--vgs-ambar:#f5a524;--vgs-roxo:#a78bfa;--vgs-cinza:#94a3b8;--vgs-vermelho:#f87171}",
    ".vgs-cab{display:flex;justify-content:space-between;align-items:flex-start;gap:16px;margin-bottom:12px}",
    ".vgs-titulo{font-size:1.05rem;font-weight:600;margin:0}.vgs-sub{margin:2px 0 0;font-size:.78rem;opacity:.65;max-width:760px}",
    ".vgs-vivo{display:inline-flex;align-items:center;gap:6px;font-size:.72rem;white-space:nowrap;opacity:.8;padding-top:4px}",
    ".vgs-ponto{width:8px;height:8px;border-radius:50%;background:var(--vgs-verde);box-shadow:0 0 0 0 rgba(52,211,153,.6);animation:vgsPing 1.6s infinite}",
    ".vgs-off .vgs-ponto{background:var(--vgs-vermelho);animation:none}",
    "@keyframes vgsPing{70%{box-shadow:0 0 0 7px rgba(52,211,153,0)}100%{box-shadow:0 0 0 0 rgba(52,211,153,0)}}",
    ".vgs-kpis{display:grid;grid-template-columns:repeat(4,1fr);border:1px solid var(--vgs-borda);border-radius:8px;margin-bottom:12px}",
    ".vgs-kpi{padding:12px 14px;display:flex;flex-direction:column;gap:2px}.vgs-kpi+.vgs-kpi{border-left:1px solid var(--vgs-borda)}",
    ".vgs-kpi-rot{font-size:.72rem;opacity:.6}.vgs-kpi-val{font-size:1.5rem;font-family:ui-monospace,SFMono-Regular,Menlo,monospace;line-height:1.2}.vgs-kpi-sub{font-size:.7rem;opacity:.6}",
    ".vgs-lista{display:flex;flex-direction:column;gap:10px}",
    ".vgs-card{border:1px solid var(--vgs-borda);border-left:3px solid var(--vgs-cinza);border-radius:8px;padding:12px 14px;background:var(--vgs-fundo)}",
    ".vgs-st-processando{border-left-color:var(--vgs-azul)}.vgs-st-concluida{border-left-color:var(--vgs-verde)}",
    ".vgs-st-concluida_com_falhas{border-left-color:var(--vgs-ambar)}.vgs-st-falhou{border-left-color:var(--vgs-vermelho)}",
    ".vgs-card-topo{display:flex;gap:10px;align-items:flex-start}.vgs-card-tit{display:flex;flex-direction:column;gap:2px;min-width:0}",
    ".vgs-card-tit strong{font-size:.88rem;font-weight:600}.vgs-meta{font-size:.72rem;opacity:.6}",
    ".vgs-badge{font-size:.68rem;padding:2px 8px;border-radius:10px;white-space:nowrap;border:1px solid currentColor;margin-top:1px}",
    ".vgs-b-processando{color:var(--vgs-azul)}.vgs-b-na_fila{color:var(--vgs-cinza)}.vgs-b-concluida{color:var(--vgs-verde)}",
    ".vgs-b-concluida_com_falhas{color:var(--vgs-ambar)}.vgs-b-falhou{color:var(--vgs-vermelho)}",
    ".vgs-barra{height:6px;border-radius:3px;background:rgba(148,163,184,.15);margin:12px 0 6px;overflow:hidden}",
    ".vgs-barra-cheio{height:100%;background:linear-gradient(90deg,var(--vgs-azul),#8b5cf6);border-radius:3px;transition:width .8s ease;position:relative}",
    ".vgs-barra-cheio:after{content:'';position:absolute;inset:0;background:linear-gradient(90deg,transparent,rgba(255,255,255,.35),transparent);animation:vgsBrilho 1.8s infinite}",
    "@keyframes vgsBrilho{0%{transform:translateX(-100%)}100%{transform:translateX(100%)}}",
    ".vgs-linha{display:flex;justify-content:space-between;gap:12px;font-size:.75rem;opacity:.85;margin-top:6px}.vgs-relogio{font-family:ui-monospace,monospace;opacity:.7;white-space:nowrap}",
    ".vgs-esteira{list-style:none;display:grid;grid-template-columns:repeat(6,1fr);gap:0;margin:12px 0 2px;padding:0}",
    ".vgs-passo{display:flex;flex-direction:column;align-items:center;gap:4px;position:relative;font-size:.7rem;opacity:.5}",
    ".vgs-passo:before{content:'';position:absolute;top:11px;left:-50%;width:100%;height:2px;background:var(--vgs-borda);z-index:0}",
    ".vgs-passo:first-child:before{display:none}.vgs-feito:before,.vgs-agora:before{background:var(--vgs-verde)}",
    ".vgs-bola{width:22px;height:22px;border-radius:50%;display:grid;place-items:center;font-size:.68rem;border:2px solid var(--vgs-borda);background:#0b0d12;z-index:1}",
    ".vgs-feito,.vgs-agora{opacity:1}.vgs-feito .vgs-bola{border-color:var(--vgs-verde);color:var(--vgs-verde)}",
    ".vgs-agora .vgs-bola{border-color:var(--vgs-azul);background:var(--vgs-azul);color:#fff;animation:vgsPulso 1.4s infinite}",
    ".vgs-agora .vgs-nome{color:var(--vgs-azul);font-weight:600}",
    ".vgs-papel{font-size:.6rem;opacity:.6;text-align:center;line-height:1.1}",
    "@keyframes vgsPulso{0%{box-shadow:0 0 0 0 rgba(111,140,255,.6)}70%{box-shadow:0 0 0 8px rgba(111,140,255,0)}100%{box-shadow:0 0 0 0 rgba(111,140,255,0)}}",
    ".vgs-rodape{display:flex;align-items:center;gap:12px;flex-wrap:wrap;margin-top:10px}.vgs-rodape .vgs-meta{flex:1}",
    ".vgs-chips{display:flex;gap:6px;flex-wrap:wrap}.vgs-chip{font-size:.7rem;padding:1px 8px;border-radius:10px;background:rgba(148,163,184,.18)}",
    ".vgs-c-fato{background:rgba(111,140,255,.22);color:#b7c4ff}.vgs-c-indicio{background:rgba(245,165,36,.2);color:#ffcf7a}.vgs-c-hipotese{background:rgba(167,139,250,.2);color:#d3c3ff}",
    ".vgs-botao{background:transparent;color:var(--vgs-azul);border:1px solid var(--vgs-azul);border-radius:6px;padding:4px 12px;font-size:.75rem;cursor:pointer;white-space:nowrap}",
    ".vgs-botao:hover,.vgs-ativo{background:var(--vgs-azul);color:#0b0d12}",
    ".vgs-vazio{font-size:.8rem;opacity:.6;padding:14px;border:1px dashed var(--vgs-borda);border-radius:8px;margin:0}",
    ".vgs-relatorio{margin-top:14px;border:1px solid var(--vgs-borda);border-radius:8px;overflow:hidden}",
    ".vgs-relatorio-topo{display:flex;justify-content:space-between;align-items:center;gap:12px;flex-wrap:wrap;padding:10px 14px;border-bottom:1px solid var(--vgs-borda);font-size:.82rem}",
    ".vgs-acoes{display:flex;gap:14px;align-items:center;font-size:.78rem}.vgs-link{color:var(--vgs-azul);white-space:nowrap}",
    ".vgs-quadro{display:block;width:100%;height:900px;border:0;background:transparent}",
    ".vgs-inv{margin:20px 0 28px}.vgs-quadro-inv{height:640px}",
    ".vgs-fontes{margin:18px 0 26px}.vgs-tabela-fontes{width:100%;border-collapse:collapse;font-size:.8rem}",
    ".vgs-tabela-fontes th,.vgs-tabela-fontes td{text-align:left;padding:7px 10px;border-bottom:1px solid var(--vgs-borda);vertical-align:top}",
    ".vgs-tabela-fontes th{font-weight:500;opacity:.65;font-size:.72rem}.vgs-num{text-align:right !important;font-family:ui-monospace,monospace}",
    ".vgs-chat{position:fixed;right:20px;bottom:20px;z-index:2147483000;display:flex;flex-direction:column;align-items:flex-end;gap:10px;font-family:system-ui,-apple-system,'Segoe UI',Roboto,sans-serif}",
    ".vgs-chat-botao{display:inline-flex;align-items:center;gap:8px;padding:10px 16px;border:0;border-radius:24px;color:#fff;font-size:13px;font-weight:600;cursor:pointer;background:linear-gradient(135deg,#6f8cff,#8b5cf6);box-shadow:0 8px 24px rgba(0,0,0,.35)}",
    ".vgs-chat-botao:hover{filter:brightness(1.1)}.vgs-chat-icone{font-size:15px}",
    ".vgs-chat-painel{width:min(420px,calc(100vw - 40px));height:min(620px,calc(100vh - 110px));display:flex;flex-direction:column;border-radius:14px;overflow:hidden;border:1px solid rgba(148,163,184,.25);background:#0b0d12;box-shadow:0 16px 48px rgba(0,0,0,.5)}",
    ".vgs-chat-painel[hidden]{display:none}",
    ".vgs-chat-barra{display:flex;justify-content:space-between;align-items:center;padding:8px 12px;color:#e5e7eb;font-size:13px;border-bottom:1px solid rgba(148,163,184,.2)}",
    ".vgs-chat-fechar{background:transparent;border:0;color:#94a3b8;font-size:15px;cursor:pointer}",
    ".vgs-chat-quadro{flex:1;width:100%;border:0;background:#0b0d12}",
    "@media (max-width:760px){.vgs-kpis{grid-template-columns:repeat(2,1fr)}.vgs-kpi:nth-child(3){border-left:0}.vgs-papel{display:none}.vgs-cab{flex-direction:column}}"
  ].join("");
  document.head.appendChild(estilo);

  // ── /app/investigacao/contratos: painel da investigação embutido ──────────
  // A equipe trabalha a investigação de contratos nesta tela, sem sair do frontend.
  var INVESTIGACAO = "contratos-dez-2025";
  var ID_INV = "vigiasus-investigacao-ia";

  function naInvestigacao() { return /\/app\/investigacao\/contratos\/?$/.test(location.pathname); }

  // ── /app/fontes: quais fontes os agentes cruzaram ─────────────────────────
  var ID_FONTES = "vigiasus-fontes-ia";
  var CATEGORIAS = { PORTAIS_CENTRAIS: "Portais de dados abertos", BANCO_CENTRAL: "Banco Central",
    TRANSPARENCIA_CGU: "Transparência / CGU", RECEITA_FEDERAL: "Receita Federal", SAUDE_DATASUS: "Saúde / DATASUS" };

  function naFontes() { return /\/app\/fontes\/?$/.test(location.pathname); }

  function montarFontes() {
    if (!naFontes() || document.getElementById(ID_FONTES)) return;
    var host = document.querySelector("app-fontes");
    var cab = host && host.querySelector("h1");
    var ancoraFontes = cab && (cab.closest("header") || cab.parentElement);
    if (!ancoraFontes || !ancoraFontes.parentElement) return;
    var sec = el("section", "vgs vgs-fontes");
    sec.id = ID_FONTES;
    var topo = el("div", "vgs-cab");
    var tit = el("div");
    tit.appendChild(el("h2", "vgs-titulo", "Fontes usadas pelos agentes de IA"));
    tit.appendChild(el("p", "vgs-sub", "A cada análise, Lisbeth, Monk e Mulder cruzam os CNPJs da investigação com os registros " +
      "que estas fontes já coletaram (contratos e licitações de outros órgãos e municípios, PNCP, Banco Central). " +
      "Aqui aparecem só as fontes e as contagens, sem identificar empresas."));
    topo.appendChild(tit);
    sec.appendChild(topo);
    var corpo = el("div", "vgs-fontes-corpo");
    corpo.appendChild(el("p", "vgs-vazio", "Carregando…"));
    sec.appendChild(corpo);
    ancoraFontes.parentElement.insertBefore(sec, ancoraFontes.nextSibling);
    fetch(API + "/ia/publico/fontes-usadas", { credentials: "same-origin", cache: "no-store" })
      .then(function (r) { if (!r.ok) throw new Error(); return r.json(); })
      .then(function (d) {
        corpo.replaceChildren();
        var kpis = el("div", "vgs-kpis");
        [["Fontes com dados", d.fontesComDados == null ? "—" : d.fontesComDados, "registros já coletados"],
         ["Cruzadas pelos agentes", d.fontes.length, "com ocorrência em alguma análise"],
         ["Registros cruzados", d.fontes.reduce(function (t, f) { return t + f.registros; }, 0), "ocorrências de CNPJs investigados"],
         ["Análises com cruzamento", d.analisesComCruzamento,
          d.ultimaAnalise ? "última em " + new Date(d.ultimaAnalise * 1000).toLocaleDateString("pt-BR") : "nenhuma ainda"]
        ].forEach(function (k) {
          var c = el("div", "vgs-kpi");
          c.appendChild(el("span", "vgs-kpi-rot", k[0]));
          c.appendChild(el("strong", "vgs-kpi-val", k[1]));
          c.appendChild(el("span", "vgs-kpi-sub", k[2]));
          kpis.appendChild(c);
        });
        corpo.appendChild(kpis);
        if (!d.fontes.length) {
          corpo.appendChild(el("p", "vgs-vazio", "Nenhuma análise cruzou as fontes ainda. Solicite uma análise em /app/agente ou em uma investigação."));
          return;
        }
        var tab = el("table", "vgs-tabela-fontes");
        var cab2 = el("tr");
        ["Fonte", "Categoria", "Registros cruzados", "Análises", "Última"].forEach(function (h) { cab2.appendChild(el("th", null, h)); });
        var th = el("thead"); th.appendChild(cab2); tab.appendChild(th);
        var tb = el("tbody");
        d.fontes.slice(0, 30).forEach(function (f) {
          var tr = el("tr");
          var nome = el("td");
          nome.appendChild(el("div", null, f.nome));
          nome.appendChild(el("div", "vgs-meta", f.fonte));
          tr.appendChild(nome);
          tr.appendChild(el("td", null, CATEGORIAS[f.categoria] || (f.categoria || "—").replace(/_/g, " ").toLowerCase()));
          tr.appendChild(el("td", "vgs-num", f.registros.toLocaleString("pt-BR")));
          tr.appendChild(el("td", "vgs-num", f.analises));
          tr.appendChild(el("td", null, f.ultimaAnalise ? new Date(f.ultimaAnalise * 1000).toLocaleDateString("pt-BR") : "—"));
          tb.appendChild(tr);
        });
        tab.appendChild(tb);
        var caixa = el("div", "vgs-relatorio");
        caixa.appendChild(tab);
        corpo.appendChild(caixa);
      })
      .catch(function () { corpo.replaceChildren(el("p", "vgs-vazio", "O serviço de inteligência não respondeu.")); });
  }

  function montarInvestigacao() {
    if (!naInvestigacao() || document.getElementById(ID_INV)) return;
    var host = document.querySelector("app-contratos");
    // A tela redesenhada já traz este painel (botão "Agentes de IA"): não duplica.
    if (host && host.querySelector(".cabecalho .acoes")) return;
    var cab = host && host.querySelector("header");
    if (!cab || !cab.parentElement) return;
    var sec = el("section", "vgs vgs-inv");
    sec.id = ID_INV;
    var topo = el("div", "vgs-cab");
    var tit = el("div");
    tit.appendChild(el("h2", "vgs-titulo", "Investigação com a equipe de agentes de IA"));
    tit.appendChild(el("p", "vgs-sub", "Investigação " + INVESTIGACAO + ": escolha o alvo, solicite a análise e acompanhe os seis " +
      "agentes. Requer login da equipe de análise; o relatório completo, com nomes e documentos, fica restrito a ela."));
    topo.appendChild(tit);
    var nova = el("a", "vgs-link", "Abrir em tela cheia ↗");
    nova.href = API + "/ia/painel?investigacao=" + encodeURIComponent(INVESTIGACAO);
    nova.target = "_blank"; nova.rel = "noopener";
    topo.appendChild(nova);
    sec.appendChild(topo);
    var moldura = el("div", "vgs-relatorio");
    var quadro = el("iframe", "vgs-quadro vgs-quadro-inv");
    quadro.src = API + "/ia/painel?embutido=1&investigacao=" + encodeURIComponent(INVESTIGACAO);
    quadro.title = "Painel da investigação " + INVESTIGACAO;
    var ajustar = setInterval(function () {
      if (!document.body.contains(quadro)) return clearInterval(ajustar);
      try {
        var h = quadro.contentDocument && quadro.contentDocument.documentElement.scrollHeight;
        if (h && Math.abs(h - quadro.offsetHeight) > 8) quadro.style.height = Math.max(520, h) + "px";
      } catch (e) { clearInterval(ajustar); }
    }, 500);
    moldura.appendChild(quadro);
    sec.appendChild(moldura);
    cab.parentElement.insertBefore(sec, cab.nextSibling);
  }

  // ── Mini-chat flutuante: converse com os seis agentes em qualquer tela do /app ──
  var ID_CHAT = "vigiasus-chat-ia";

  function abrirChat(analise) {
    // Com o chat novo do Angular (app-mini-chat), "Conversar" abre a conversa nele.
    if (document.querySelector("app-mini-chat")) {
      window.dispatchEvent(new CustomEvent("vigiasus:abrir-chat", { detail: { analise: analise || "" } }));
      return;
    }
    var caixa = document.getElementById(ID_CHAT);
    if (!caixa) return;
    var painel = caixa.querySelector(".vgs-chat-painel");
    var quadro = painel.querySelector("iframe");
    var url = API + "/ia/chat?embutido=1" + (analise ? "&analise=" + encodeURIComponent(analise) : "");
    if (analise || !quadro.src) quadro.src = url;
    painel.hidden = false;
    caixa.querySelector(".vgs-chat-botao").setAttribute("aria-expanded", "true");
  }

  function montarChat() {
    // O frontend já traz o chat com os agentes (app-mini-chat): o antigo sai de cena.
    if (document.querySelector("app-mini-chat")) {
      var antigo = document.getElementById(ID_CHAT);
      if (antigo) antigo.remove();
      return;
    }
    if (document.getElementById(ID_CHAT) || !/\/app(\/|$)/.test(location.pathname)) return;
    var caixa = el("div", "vgs-chat");
    caixa.id = ID_CHAT;
    var painel = el("div", "vgs-chat-painel");
    painel.hidden = true;
    var barra = el("div", "vgs-chat-barra");
    barra.appendChild(el("strong", null, "Agentes de IA"));
    var acoes = el("div", "vgs-acoes");
    var cheia = el("a", "vgs-link", "Tela cheia ↗");
    cheia.href = API + "/ia/chat"; cheia.target = "_blank"; cheia.rel = "noopener";
    var fechar = el("button", "vgs-chat-fechar", "✕"); fechar.type = "button"; fechar.setAttribute("aria-label", "Fechar chat");
    fechar.addEventListener("click", function () { painel.hidden = true; botao.setAttribute("aria-expanded", "false"); });
    acoes.appendChild(cheia); acoes.appendChild(fechar);
    barra.appendChild(acoes);
    painel.appendChild(barra);
    var quadro = el("iframe", "vgs-chat-quadro");
    quadro.title = "Chat com os agentes de IA";
    painel.appendChild(quadro);
    var botao = el("button", "vgs-chat-botao");
    botao.type = "button";
    botao.setAttribute("aria-expanded", "false");
    botao.appendChild(el("span", "vgs-chat-icone", "✦"));
    botao.appendChild(el("span", null, "Converse com os agentes"));
    botao.addEventListener("click", function () {
      if (painel.hidden) abrirChat(); else { painel.hidden = true; botao.setAttribute("aria-expanded", "false"); }
    });
    caixa.appendChild(painel);
    caixa.appendChild(botao);
    document.body.appendChild(caixa);
  }

  // Relógios e "atualizado há" andam a cada segundo, sem esperar a próxima consulta.
  setInterval(function () { if (naRota()) relogios(); }, 1000);
  // Ao voltar para a aba, atualiza na hora.
  document.addEventListener("visibilitychange", function () { if (!document.hidden) verificar(); });

  // O Angular troca de rota sem recarregar a página e redesenha a tela: observa os dois casos.
  var rota = location.pathname;
  new MutationObserver(function () {
    if (document.getElementById(ID_CHAT) && document.querySelector("app-mini-chat")) montarChat();
    if (location.pathname !== rota) { rota = location.pathname; verificar(); montarInvestigacao(); montarFontes(); montarChat(); return; }
    if (naInvestigacao()) { montarInvestigacao(); return; }
    if (naFontes()) { montarFontes(); return; }
    if (!naRota()) return;
    var raiz = document.querySelector("app-agente");
    if (!raiz) return;
    ocultarAviso(raiz);
    if (!document.getElementById(ID) && raiz.querySelector("h2, h3")) verificar();
  }).observe(document.documentElement, { childList: true, subtree: true });
  verificar();
  montarInvestigacao();
  montarFontes();
  montarChat();
})();
