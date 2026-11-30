import { Injectable, computed, effect, signal, untracked } from '@angular/core';
import { AGENTES, AgenteId, CENTRAL, Participante, RESSALVA, agente, mencoes } from './agentes';
import { textoPuro } from './markdown';
import { urlApi } from '../api-base';

/**
 * Estado único do chat com os agentes, compartilhado pelo mini chat e pela tela cheia.
 *
 * As conversas e os rascunhos ficam no sessionStorage da aba (como o chat anterior): as
 * respostas da equipe logada trazem nomes reais e não devem ficar gravadas no navegador
 * depois de a aba ser fechada. As respostas em andamento ficam só na memória do serviço,
 * por isso sobrevivem à troca entre mini chat e tela cheia sem novas requisições.
 */
const API = '/api/intelligence';
/** URL da API respeitando o base href (a demo do VPS roda em /demo/vigiasus/). */
const api = (caminho: string) => urlApi(API + caminho);
const CHAVE = 'vigiasus.chat.v1';
const MAX_CONVERSAS = 60;
const MAX_MENSAGENS = 80;
/** O servidor aceita até 12 mensagens e 1.500 caracteres por mensagem (chat_ia.py). */
const HISTORICO_API = 12;
const MAX_TEXTO = 1500;

export type EtapaId = 'envio' | 'contexto' | 'modelo' | 'verificacao';
export interface Etapa {
  etapa: EtapaId;
  texto: string;
  tokens?: number;
  em: number;
}
export interface Mensagem {
  id: string;
  papel: 'usuario' | 'agente';
  agente?: AgenteId;
  texto: string;
  em: number;
  estado: 'ok' | 'erro' | 'bloqueado' | 'cancelado';
  respostaA?: { id: string; autor: string; trecho: string };
  /** Destino das perguntas na Central (agentes mencionados ou ATLAS). */
  destinos?: AgenteId[];
  modelo?: string;
  analise?: string;
  etapas?: Etapa[];
  duracao?: number;
  editada?: boolean;
}
export interface Fixada {
  id: string;
  mensagem: string;
  agente?: AgenteId;
  texto: string;
  referencia?: string;
  em: number;
}
export interface Conversa {
  id: string;
  participante: Participante;
  analise: string;
  criadaEm: number;
  atualizadaEm: number;
  mensagens: Mensagem[];
  naoLidas: number;
  /** Mensagem a partir da qual há novidades (para o separador "Novas mensagens"). */
  primeiraNaoLida?: string;
  fixada: boolean;
  favorita: boolean;
  arquivada: boolean;
  rascunho: string;
  respondendo?: Mensagem['respostaA'];
  evidencias: Fixada[];
  rolagem?: number;
}
export interface Pendente {
  conversa: string;
  agente: AgenteId;
  fila: AgenteId[];
  etapas: Etapa[];
  tokens: number;
  inicio: number;
  controle: AbortController;
}
export interface AnaliseResumo {
  id: string;
  status: string;
  objeto: string;
  criadoEm: number;
  finalizadoEm: number | null;
  modelo: string;
  foco: { tipo: string; valor?: string; rotulo?: string };
  porClasse: Record<string, number> | null;
}
export interface EstadoModelo {
  disponivel: boolean;
  modelo: string;
  carregado: boolean;
  mensagem: string | null;
}
export interface Sessao {
  perfil: 'publico' | 'leitor' | 'analista' | 'revisor';
  usuario?: string;
}

const id = () => Math.random().toString(36).slice(2, 10) + Date.now().toString(36);

function ler<T>(armazenamento: Storage, chave: string): T | null {
  try {
    const t = armazenamento.getItem(chave);
    return t ? (JSON.parse(t) as T) : null;
  } catch {
    return null;
  }
}

@Injectable({ providedIn: 'root' })
export class ChatStore {
  readonly conversas = signal<Conversa[]>(ler<Conversa[]>(sessionStorage, CHAVE) ?? []);
  readonly atualId = signal<string | null>(null);
  readonly pendentes = signal<Pendente[]>([]);
  readonly sessao = signal<Sessao>({ perfil: 'publico' });
  readonly analises = signal<AnaliseResumo[] | null>(null);
  readonly analiseAtual = signal<string>('');
  readonly estadoModelo = signal<EstadoModelo | null>(null);
  readonly relatorios = signal<Record<string, { carregando: boolean; erro?: string; dados?: Relatorio }>>({});
  /** Mini chat aberto ou tela cheia visível: mensagens que chegam na conversa aberta já contam como lidas. */
  readonly visivel = signal(false);
  readonly miniAberto = signal(false);
  readonly citacao = signal<{ analise: string; referencia: string } | null>(null);
  /** Tema claro/escuro, com a mesma preferência guardada pela tela de contratos. */
  readonly tema = signal<'escuro' | 'claro'>(ler<string>(localStorage, 'vigiasus.tema') === 'claro' ? 'claro' : 'escuro');

  alternarTema() {
    this.tema.set(this.tema() === 'escuro' ? 'claro' : 'escuro');
    try {
      localStorage.setItem('vigiasus.tema', JSON.stringify(this.tema()));
    } catch {
      /* preferência só nesta visita */
    }
  }

  readonly atual = computed(() => this.conversas().find((c) => c.id === this.atualId()) ?? null);
  readonly naoLidas = computed(() => this.conversas().reduce((t, c) => t + (c.arquivada ? 0 : c.naoLidas), 0));
  readonly equipe = computed(() => this.sessao().perfil !== 'publico');

  private iniciado = false;

  constructor() {
    // Uma resposta pela metade não é retomada depois de recarregar: nada fica "processando" para sempre.
    effect(() => {
      const lista = this.conversas();
      untracked(() => {
        try {
          sessionStorage.setItem(CHAVE, JSON.stringify(lista.slice(0, MAX_CONVERSAS)));
        } catch {
          /* armazenamento cheio ou bloqueado: a conversa segue na memória */
        }
      });
    });
  }

  /** Sessão, análises e situação do modelo; uma vez por carga do app. */
  iniciar() {
    if (this.iniciado) return;
    this.iniciado = true;
    fetch(api('/session'), { credentials: 'same-origin' })
      .then((r) => (r.ok ? r.json() : null))
      .then((s) => s && this.sessao.set({ perfil: s.perfil, usuario: s.usuario }))
      .catch(() => undefined);
    this.carregarAnalises();
    this.verificarModelo();
    setInterval(() => document.visibilityState === 'visible' && this.verificarModelo(), 60_000);
  }

  verificarModelo() {
    fetch(api('/ia/publico/estado'), { credentials: 'same-origin' })
      .then((r) => (r.ok ? r.json() : Promise.reject(r.status)))
      .then((e: EstadoModelo) => this.estadoModelo.set(e))
      .catch(() => this.estadoModelo.set({ disponivel: false, modelo: '', carregado: false, mensagem: 'O serviço de inteligência não respondeu.' }));
  }

  carregarAnalises() {
    fetch(api('/ia/publico/analises'), { credentials: 'same-origin' })
      .then((r) => (r.ok ? r.json() : Promise.reject(r.status)))
      .then((lista: AnaliseResumo[]) => {
        const prontas = lista.filter((a) => a.status === 'concluida' || a.status === 'concluida_com_falhas');
        this.analises.set(prontas);
        if (!this.analiseAtual() && prontas.length && !this.conversas().length) this.analiseAtual.set(prontas[0].id);
      })
      .catch(() => this.analises.set([]));
  }

  analise(idAnalise?: string) {
    return this.analises()?.find((a) => a.id === idAnalise) ?? null;
  }

  /** Relatório da análise (versão da equipe logada ou pública, pseudonimizada). */
  relatorio(idAnalise: string) {
    const atual = this.relatorios()[idAnalise];
    if (atual && (atual.dados || atual.carregando)) return atual;
    this.relatorios.update((r) => ({ ...r, [idAnalise]: { carregando: true } }));
    const url = api(this.equipe() ? `/ia/analises/${idAnalise}` : `/ia/publico/analises/${idAnalise}`);
    fetch(url, { credentials: 'same-origin' })
      .then((r) => (r.ok ? r.json() : Promise.reject(r.status)))
      .then((d) => this.relatorios.update((r) => ({ ...r, [idAnalise]: { carregando: false, dados: d.relatorio as Relatorio } })))
      .catch(() => this.relatorios.update((r) => ({ ...r, [idAnalise]: { carregando: false, erro: 'Relatório indisponível.' } })));
    return { carregando: true };
  }

  // ---- Conversas ----
  /** Abre a conversa do participante no contexto escolhido, criando-a se ainda não existir. */
  abrir(participante: Participante, analise = this.analiseAtual()) {
    let c = this.conversas().find((x) => x.participante === participante && x.analise === analise && !x.arquivada);
    if (!c) c = this.criar(participante, analise);
    this.selecionar(c.id);
    return c;
  }

  nova(participante: Participante, analise = this.analiseAtual()) {
    const c = this.criar(participante, analise);
    this.selecionar(c.id);
    return c;
  }

  private criar(participante: Participante, analise: string): Conversa {
    const agora = Date.now();
    const c: Conversa = {
      id: id(), participante, analise, criadaEm: agora, atualizadaEm: agora, mensagens: [], naoLidas: 0,
      fixada: false, favorita: false, arquivada: false, rascunho: '', evidencias: [],
    };
    this.conversas.update((l) => [c, ...l].slice(0, MAX_CONVERSAS));
    return c;
  }

  selecionar(idConversa: string | null) {
    this.atualId.set(idConversa);
    const c = this.conversas().find((x) => x.id === idConversa);
    if (c) this.analiseAtual.set(c.analise);
  }

  /** Marca como lida, mantendo o ponto das novidades para o separador. */
  marcarLida(idConversa: string) {
    this.alterar(idConversa, (c) => (c.naoLidas ? { naoLidas: 0 } : {}));
  }

  limparSeparador(idConversa: string) {
    this.alterar(idConversa, () => ({ primeiraNaoLida: undefined }));
  }

  alternar(idConversa: string, campo: 'fixada' | 'favorita' | 'arquivada') {
    this.alterar(idConversa, (c) => ({ [campo]: !c[campo] }));
  }

  excluir(idConversa: string) {
    this.cancelar(idConversa);
    this.conversas.update((l) => l.filter((c) => c.id !== idConversa));
    if (this.atualId() === idConversa) this.atualId.set(null);
  }

  rascunho(idConversa: string, texto: string) {
    this.alterar(idConversa, () => ({ rascunho: texto }));
  }

  rolagem(idConversa: string, posicao: number) {
    // Sem disparar gravação a cada pixel: só guarda quando a diferença é relevante.
    const c = this.conversas().find((x) => x.id === idConversa);
    if (!c) return;
    // No fim da conversa, nada a guardar: ela reabre no fim (e acompanha mensagens novas).
    if (!Number.isFinite(posicao)) {
      if (c.rolagem != null) this.alterar(idConversa, () => ({ rolagem: undefined }));
    } else if (Math.abs((c.rolagem ?? -1) - posicao) > 40) this.alterar(idConversa, () => ({ rolagem: posicao }));
  }

  responderA(idConversa: string, m: Mensagem | null) {
    this.alterar(idConversa, () => ({
      respondendo: m ? { id: m.id, autor: this.autor(m), trecho: textoPuro(m.texto).slice(0, 240) } : undefined,
    }));
  }

  /** Muda o contexto investigativo da conversa atual: abre a conversa do mesmo participante nesse contexto. */
  mudarContexto(analise: string) {
    this.analiseAtual.set(analise);
    const c = this.atual();
    if (c && c.analise !== analise) this.abrir(c.participante, analise);
  }

  autor(m: Mensagem) {
    return m.papel === 'usuario' ? 'Você' : agente(m.agente)?.codinome ?? 'Agente';
  }

  titulo(c: Conversa) {
    return c.participante === 'central' ? CENTRAL.curto : agente(c.participante)?.codinome ?? '';
  }

  processando(idConversa: string) {
    return this.pendentes().find((p) => p.conversa === idConversa) ?? null;
  }

  agenteOcupado(a: AgenteId) {
    return this.pendentes().some((p) => p.agente === a);
  }

  // ---- Envio ----
  /** Envia a pergunta: na Central, para os agentes mencionados (ou ATLAS); senão, para o agente da conversa. */
  async enviar(idConversa: string, texto: string) {
    texto = texto.trim().slice(0, MAX_TEXTO);
    const c = this.conversas().find((x) => x.id === idConversa);
    if (!texto || !c || this.processando(idConversa)) return;
    const destinos: AgenteId[] = c.participante === 'central'
      ? (mencoes(texto).length ? mencoes(texto) : ['relator'])
      : [c.participante];
    const pergunta: Mensagem = {
      id: id(), papel: 'usuario', texto, em: Date.now(), estado: 'ok', respostaA: c.respondendo, destinos,
      analise: c.analise,
    };
    this.alterar(idConversa, (x) => ({
      mensagens: [...x.mensagens, pergunta].slice(-MAX_MENSAGENS), rascunho: '', respondendo: undefined,
      atualizadaEm: Date.now(), arquivada: false,
    }));
    await this.perguntar(idConversa, pergunta, destinos);
  }

  /** Chama, em sequência, cada agente de destino; cada um recebe o histórico até a pergunta. */
  private async perguntar(idConversa: string, pergunta: Mensagem, destinos: AgenteId[]) {
    const controle = new AbortController();
    for (let i = 0; i < destinos.length; i++) {
      if (controle.signal.aborted) break;
      const alvo = destinos[i];
      const inicio = Date.now();
      this.pendentes.update((l) => [...l.filter((p) => p.conversa !== idConversa), {
        conversa: idConversa, agente: alvo, fila: destinos.slice(i + 1), tokens: 0, inicio, controle,
        etapas: [{ etapa: 'envio', texto: 'Enviando a pergunta ao serviço de inteligência.', em: inicio }],
      }]);
      const resposta = await this.chamar(idConversa, pergunta, alvo, controle);
      const pend = this.processando(idConversa);
      const msg: Mensagem = {
        id: id(), papel: 'agente', agente: alvo, em: Date.now(), analise: pergunta.analise,
        etapas: pend?.etapas, duracao: Date.now() - inicio, ...resposta,
      };
      this.receber(idConversa, msg);
    }
    this.pendentes.update((l) => l.filter((p) => p.conversa !== idConversa));
  }

  private historico(c: Conversa, ate: Mensagem, alvo: AgenteId) {
    const fim = c.mensagens.findIndex((m) => m.id === ate.id);
    const anteriores = c.mensagens.slice(0, fim + 1).filter((m) => m.estado === 'ok' || m.estado === 'bloqueado');
    // Na Central, a resposta de outro agente vai com o nome dele: o modelo não a toma como sua.
    return anteriores.slice(-HISTORICO_API).map((m) => {
      if (m.papel === 'usuario') {
        const citacao = m.respostaA ? `Em resposta a ${m.respostaA.autor}: «${m.respostaA.trecho}»\n\n` : '';
        return { papel: 'usuario', texto: (citacao + m.texto).slice(0, MAX_TEXTO) };
      }
      const outro = m.agente !== alvo ? `[${agente(m.agente)?.codinome}]: ` : '';
      return { papel: 'agente', texto: (outro + m.texto).slice(0, MAX_TEXTO) };
    }).filter((m, i, l) => i > 0 || m.papel === 'usuario' || l.length === 1);
  }

  private async chamar(idConversa: string, pergunta: Mensagem, alvo: AgenteId, controle: AbortController):
    Promise<Pick<Mensagem, 'texto' | 'estado' | 'modelo'>> {
    const c = this.conversas().find((x) => x.id === idConversa);
    if (!c) return { texto: 'Conversa não encontrada.', estado: 'erro' };
    const caminho = this.equipe() ? '/ia/chat' : '/ia/publico/chat';
    try {
      const r = await fetch(api(caminho), {
        method: 'POST', credentials: 'same-origin', signal: controle.signal,
        headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'VigiaSUS' },
        body: JSON.stringify({ agente: alvo, analise: c.analise || null, progresso: true, mensagens: this.historico(c, pergunta, alvo) }),
      });
      if (!r.ok) {
        const corpo = await r.json().catch(() => ({}));
        const texto = r.status === 429 ? corpo.erro || 'Limite de perguntas atingido. Tente de novo em alguns minutos.'
          : r.status === 401 || r.status === 403 ? 'Sessão expirada: entre de novo para conversar com os nomes restaurados.'
          : corpo.erro || `O serviço respondeu com erro ${r.status}.`;
        return { texto, estado: 'erro' };
      }
      return await this.lerEtapas(idConversa, r);
    } catch (e) {
      if ((e as Error).name === 'AbortError') return { texto: 'Geração interrompida.', estado: 'cancelado' };
      return { texto: 'Sem conexão com o serviço de inteligência.', estado: 'erro' };
    }
  }

  /** Lê o NDJSON: etapas reais do servidor e, no fim, a resposta já verificada. */
  private async lerEtapas(idConversa: string, r: Response): Promise<Pick<Mensagem, 'texto' | 'estado' | 'modelo'>> {
    const leitor = r.body!.getReader();
    const decodificador = new TextDecoder();
    let resto = '';
    for (;;) {
      const { value, done } = await leitor.read();
      resto += decodificador.decode(value ?? new Uint8Array(), { stream: !done });
      const linhas = resto.split('\n');
      resto = done ? '' : linhas.pop() ?? '';
      for (const linha of linhas) {
        if (!linha.trim()) continue;
        const ev = JSON.parse(linha);
        if (ev.erro) return { texto: ev.erro, estado: 'erro' };
        if (ev.resposta) {
          return { texto: ev.resposta.texto, estado: ev.resposta.bloqueado ? 'bloqueado' : 'ok', modelo: ev.resposta.modelo };
        }
        if (ev.etapa) this.registrarEtapa(idConversa, { etapa: ev.etapa, texto: ev.texto, tokens: ev.tokens, em: Date.now() });
      }
      if (done) return { texto: 'A resposta terminou sem conteúdo.', estado: 'erro' };
    }
  }

  private registrarEtapa(idConversa: string, etapa: Etapa) {
    this.pendentes.update((l) => l.map((p) => {
      if (p.conversa !== idConversa) return p;
      const ultima = p.etapas[p.etapas.length - 1];
      const etapas = ultima?.etapa === etapa.etapa ? [...p.etapas.slice(0, -1), { ...etapa, em: ultima.em }] : [...p.etapas, etapa];
      return { ...p, etapas, tokens: etapa.tokens ?? p.tokens };
    }));
  }

  private receber(idConversa: string, m: Mensagem) {
    const aberta = this.visivel() && this.atualId() === idConversa;
    this.alterar(idConversa, (c) => ({
      mensagens: [...c.mensagens, m].slice(-MAX_MENSAGENS), atualizadaEm: m.em,
      naoLidas: aberta ? 0 : c.naoLidas + 1, primeiraNaoLida: aberta ? c.primeiraNaoLida : c.primeiraNaoLida ?? m.id,
    }));
  }

  /** Interrompe a geração: aborta a requisição, e o servidor fecha a conexão com o modelo. */
  cancelar(idConversa: string) {
    const p = this.processando(idConversa);
    if (p) {
      p.fila.length = 0;
      p.controle.abort();
    }
  }

  /** Gera de novo a resposta de um agente para a mesma pergunta. */
  async regenerar(idConversa: string, idMensagem: string) {
    const c = this.conversas().find((x) => x.id === idConversa);
    const i = c?.mensagens.findIndex((m) => m.id === idMensagem) ?? -1;
    const m = c?.mensagens[i];
    if (!c || !m || m.papel !== 'agente' || !m.agente || this.processando(idConversa)) return;
    const pergunta = [...c.mensagens.slice(0, i)].reverse().find((x) => x.papel === 'usuario');
    if (!pergunta) return;
    this.alterar(idConversa, (x) => ({ mensagens: x.mensagens.filter((y) => y.id !== idMensagem) }));
    await this.perguntar(idConversa, pergunta, [m.agente]);
  }

  /** Edita uma pergunta: as respostas depois dela saem e a pergunta é enviada de novo. */
  async editar(idConversa: string, idMensagem: string, texto: string) {
    texto = texto.trim().slice(0, MAX_TEXTO);
    const c = this.conversas().find((x) => x.id === idConversa);
    const i = c?.mensagens.findIndex((m) => m.id === idMensagem) ?? -1;
    if (!c || i < 0 || !texto || this.processando(idConversa)) return;
    const destinos: AgenteId[] = c.participante === 'central'
      ? (mencoes(texto).length ? mencoes(texto) : ['relator']) : [c.participante];
    const editada: Mensagem = { ...c.mensagens[i], texto, destinos, editada: true, em: Date.now() };
    this.alterar(idConversa, (x) => ({ mensagens: [...x.mensagens.slice(0, i), editada] }));
    await this.perguntar(idConversa, editada, destinos);
  }

  /** Encaminha uma mensagem a outro agente: abre a conversa dele com o trecho no rascunho. */
  encaminhar(m: Mensagem, destino: Participante, analise: string) {
    const c = this.abrir(destino, analise);
    const trecho = textoPuro(m.texto).slice(0, 900);
    this.alterar(c.id, () => ({ rascunho: `Encaminhado de ${this.autor(m)}:\n> ${trecho.replace(/\n/g, '\n> ')}\n\n` }));
    return c;
  }

  fixar(idConversa: string, m: Mensagem, referencia?: string) {
    const f: Fixada = { id: id(), mensagem: m.id, agente: m.agente, texto: textoPuro(m.texto).slice(0, 400), referencia, em: Date.now() };
    this.alterar(idConversa, (c) => c.evidencias.some((x) => x.mensagem === m.id && x.referencia === referencia) ? {}
      : { evidencias: [f, ...c.evidencias].slice(0, 30) });
  }

  desafixar(idConversa: string, idFixada: string) {
    this.alterar(idConversa, (c) => ({ evidencias: c.evidencias.filter((f) => f.id !== idFixada) }));
  }

  /** Conversas e mensagens que contêm o termo (pesquisa no histórico). */
  pesquisar(termo: string) {
    const q = normalizar(termo);
    if (!q) return [];
    return this.conversas().flatMap((c) => c.mensagens
      .filter((m) => normalizar(m.texto).includes(q))
      .map((m) => ({ conversa: c, mensagem: m })))
      .sort((a, b) => b.mensagem.em - a.mensagem.em).slice(0, 40);
  }

  // ---- Exportação ----
  exportar(c: Conversa, relatorio = false) {
    const a = this.analise(c.analise);
    const linhas = [
      `# ${relatorio ? 'Relatório investigativo' : 'Conversa'} — ${c.participante === 'central' ? CENTRAL.nome : `${agente(c.participante)?.codinome} (${agente(c.participante)?.titulo})`}`,
      '',
      `- Contexto: ${a ? a.objeto.trim() + ` (análise ${a.id})` : 'sem análise (perguntas sobre a equipe)'}`,
      `- Exportado em: ${new Date().toLocaleString('pt-BR')}`,
      `- Perfil: ${this.equipe() ? 'equipe (' + (this.sessao().usuario ?? '') + ')' : 'público, dados pseudonimizados'}`,
      '',
    ];
    if (relatorio) {
      linhas.push('## Respostas por agente', '');
      for (const ag of AGENTES) {
        const resp = c.mensagens.filter((m) => m.papel === 'agente' && m.agente === ag.id && m.estado === 'ok');
        if (!resp.length) continue;
        linhas.push(`### ${ag.codinome} — ${ag.titulo}`, '');
        for (const m of resp) linhas.push(m.texto, '');
      }
      if (c.evidencias.length) {
        linhas.push('## Evidências fixadas', '');
        for (const f of c.evidencias) linhas.push(`- ${f.referencia ? `[${f.referencia}] ` : ''}${f.texto.replace(/\n/g, ' ')}`);
        linhas.push('');
      }
    } else {
      for (const m of c.mensagens) {
        const quando = new Date(m.em).toLocaleString('pt-BR');
        linhas.push(`**${this.autor(m)}** · ${quando}${m.estado !== 'ok' ? ` · ${m.estado}` : ''}`, '');
        if (m.respostaA) linhas.push(`> Em resposta a ${m.respostaA.autor}: ${m.respostaA.trecho}`, '');
        linhas.push(m.texto, '');
      }
    }
    linhas.push('---', '', `_${RESSALVA}_`, '');
    return linhas.join('\n');
  }

  private alterar(idConversa: string, f: (c: Conversa) => Partial<Conversa>) {
    this.conversas.update((l) => l.map((c) => (c.id === idConversa ? { ...c, ...f(c) } : c)));
  }
}

export function normalizar(t: string) {
  return t.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
}

/** Recorte do relatório usado no painel de contexto (agentes.py, montar_relatorio). */
export interface Relatorio {
  objeto?: string;
  objetoPseudonimizado?: string;
  modelo?: string;
  foco?: { tipo: string; valor?: string };
  aviso?: string;
  agentes: { agente: string; nome: string; situacao: string; achados?: number; erro?: string }[];
  achados: {
    id: string; agente: string; agenteNome: string; classe: string; criticidade: string; titulo: string; texto: string;
    justificativa?: string; tipologia?: string; referencias: string[]; entidades?: string[];
  }[];
  secoes: { numero: number; titulo: string; texto?: string; dados?: any }[];
}
