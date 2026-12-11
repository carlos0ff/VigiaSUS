import {
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { urlApi } from '../../api-base';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import {
  catchError,
  combineLatest,
  debounceTime,
  distinctUntilChanged,
  firstValueFrom,
  map,
  Observable,
  of,
  startWith,
  Subject,
  switchMap,
  takeWhile,
  timer,
} from 'rxjs';
import {
  fichaContrato,
  moeda,
  objetoLegivel,
} from '../inteligencia/contrato-publico';
import { Alerta, dataPublica, Evidencia, Registro, Relatorio } from '../inteligencia/investigacao-dados';
import { LinkPesquisaCaso } from '../inteligencia/pesquisa-caso';
import { EventosPublicos } from '../inteligencia/eventos-publicos';
import { MapaService } from '../../services/mapa.service';
import { Icone, NomeIcone } from '../../shared/icone';
import {
  AnalisePublica, API_CASOS, CoberturaNacional, ContratoNacional, ContratosDados, RegistroContrato, RespostaNacional,
  ResumoContratos, SituacaoMunicipio,
} from './contratos-dados';
import {
  calcularRisco, FORMULA_RISCO, NIVEIS, NivelRisco, nivelCritico, nomeNivel, nomeTipoAlerta, Risco,
} from './risco';
import {
  dataHoraUnix, mesCurto, moedaCompacta, moedaCompleta, numero, porcentagem, tempoRelativo,
} from './formato';
import { Indicador, Variacao } from './componentes/indicador';
import { Barra, GraficoBarras } from './componentes/grafico-barras';
import { GraficoSerie, PontoSerie, Serie } from './componentes/grafico-serie';
import { MapaUfs } from './componentes/mapa-ufs';
import { SeloRisco } from './componentes/selo-risco';
import { DistribuicaoRisco } from './componentes/distribuicao-risco';
import { EscolhaRede, RedeVinculos, VinculoContrato } from './componentes/rede-vinculos';

export type { CoberturaNacional, CoberturaUf, SituacaoMunicipio } from './contratos-dados';

interface Item {
  r: RegistroContrato;
  caso: Relatorio;
  ficha: ReturnType<typeof fichaContrato>;
  alertas: number;
  grave: boolean;
  risco: Risco;
  valorInicial: string | null;
  evidencia?: Evidencia;
  unidade?: string;
  processo?: string;
}
type Filtro =
  | 'municipio'
  | 'uf'
  | 'busca'
  | 'orgao'
  | 'fornecedor'
  | 'min'
  | 'max'
  | 'inicio'
  | 'fim'
  | 'modalidade'
  | 'situacao'
  | 'risco'
  | 'alertas';
type Aba = 'visao' | 'contratos' | 'irregularidades' | 'financeiro' | 'fornecedores' | 'rede';
type Coluna = 'id' | 'objeto' | 'orgao' | 'fornecedor' | 'valor' | 'inicial' | 'publicacao' | 'vigencia' | 'indicios'
  | 'risco' | 'situacao';
interface DefColuna {
  id: Coluna;
  nome: string;
  /** Chave de ordenação no servidor (intelligence/nacional.py, ORDENS); sem ela a coluna não ordena. */
  ordem?: string;
  largura: number;
  minima: number;
  num?: boolean;
}

const inicial: Record<Filtro, string> = {
  municipio: '', uf: '', busca: '', orgao: '', fornecedor: '', min: '', max: '', inicio: '', fim: '',
  modalidade: '', situacao: '', risco: '', alertas: '',
};
const FILTROS = Object.keys(inicial) as Filtro[];
const ABAS: { id: Aba; nome: string; icone: NomeIcone }[] = [
  { id: 'visao', nome: 'Visão geral', icone: 'layout-dashboard' },
  { id: 'contratos', nome: 'Contratos', icone: 'list' },
  { id: 'irregularidades', nome: 'Irregularidades', icone: 'shield-alert' },
  { id: 'financeiro', nome: 'Análise financeira', icone: 'chart-line' },
  { id: 'fornecedores', nome: 'Fornecedores', icone: 'users' },
  { id: 'rede', nome: 'Rede de vínculos', icone: 'network' },
];
const COLUNAS: DefColuna[] = [
  { id: 'id', nome: 'Contrato', ordem: 'numero', largura: 150, minima: 110 },
  { id: 'objeto', nome: 'Objeto', ordem: 'objeto', largura: 300, minima: 160 },
  { id: 'orgao', nome: 'Órgão contratante', ordem: 'orgao', largura: 220, minima: 140 },
  { id: 'fornecedor', nome: 'Fornecedor', ordem: 'fornecedor', largura: 220, minima: 140 },
  { id: 'valor', nome: 'Valor contratado', ordem: 'valor', largura: 140, minima: 110, num: true },
  { id: 'inicial', nome: 'Valor inicial', largura: 130, minima: 110, num: true },
  { id: 'publicacao', nome: 'Publicação', ordem: 'data', largura: 108, minima: 96 },
  { id: 'vigencia', nome: 'Vigência', ordem: 'vigencia', largura: 200, minima: 120 },
  { id: 'indicios', nome: 'Indícios', ordem: 'alertas', largura: 96, minima: 80, num: true },
  { id: 'risco', nome: 'Risco', ordem: 'risco', largura: 132, minima: 110 },
  { id: 'situacao', nome: 'Instrumento', ordem: 'situacao', largura: 160, minima: 110 },
];
const PADRAO_VISIVEIS: Coluna[] = ['id', 'objeto', 'orgao', 'fornecedor', 'valor', 'publicacao', 'vigencia', 'indicios', 'risco', 'situacao'];
/** Categorias de contratação do PNCP (domínio da fonte), usadas enquanto o resumo do recorte não chega. */
const MODALIDADES_PNCP = [
  'Compras', 'Serviços', 'Serviços de Saúde', 'Obras', 'Serviços de Engenharia', 'Informática (TIC)',
  'Locação Imóveis', 'Mão de Obra', 'Cessão', 'Alienação de bens móveis/imóveis', 'Internacional',
];
const INSTRUMENTOS_PNCP = [
  'Contrato (termo inicial)', 'Empenho', 'Carta Contrato', 'Termo de Adesão', 'Ordem de Serviço', 'Comodato',
  'Arrendamento', 'Outros',
];
const CHAVE_COLUNAS = 'vigiasus.contratos.colunas';
/** Investigação de contratos trabalhada pela equipe de agentes (a mesma do painel injetado antes pelo nginx). */
const SERIES_VALOR: Serie[] = [
  { id: 'valor', nome: 'Valor contratado (global)', cor: 'var(--ci-serie-1)' },
  { id: 'valorInicial', nome: 'Valor inicial', cor: 'var(--ci-serie-2)', tracejada: true },
];
const SERIES_QUANTIDADE: Serie[] = [{ id: 'contratos', nome: 'Contratos publicados', cor: 'var(--ci-serie-1)' }];

export const UFS = [
  ['AC', 'Acre'], ['AL', 'Alagoas'], ['AP', 'Amapá'], ['AM', 'Amazonas'], ['BA', 'Bahia'],
  ['CE', 'Ceará'], ['DF', 'Distrito Federal'], ['ES', 'Espírito Santo'], ['GO', 'Goiás'],
  ['MA', 'Maranhão'], ['MT', 'Mato Grosso'], ['MS', 'Mato Grosso do Sul'], ['MG', 'Minas Gerais'],
  ['PA', 'Pará'], ['PB', 'Paraíba'], ['PR', 'Paraná'], ['PE', 'Pernambuco'], ['PI', 'Piauí'],
  ['RJ', 'Rio de Janeiro'], ['RN', 'Rio Grande do Norte'], ['RS', 'Rio Grande do Sul'],
  ['RO', 'Rondônia'], ['RR', 'Roraima'], ['SC', 'Santa Catarina'], ['SP', 'São Paulo'],
  ['SE', 'Sergipe'], ['TO', 'Tocantins'],
].map(([sigla, nome]) => ({ sigla, nome }));

function comparar(texto: string) {
  return texto
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLocaleLowerCase('pt-BR')
    .trim();
}
function contem(texto: string, termo: string) {
  const valor = comparar(texto),
    q = comparar(termo);
  return (
    valor.includes(q) ||
    (/^\d[\d.\/-]+$/.test(q) && valor.replace(/[.\/-]/g, '').includes(q.replace(/[.\/-]/g, '')))
  );
}
function numeroOuNulo(v?: string | null) {
  const n = Number(v);
  return v != null && v !== '' && Number.isFinite(n) ? n : null;
}
function lerArmazenado<T>(chave: string): T | null {
  try {
    const t = localStorage.getItem(chave);
    return t ? (JSON.parse(t) as T) : null;
  } catch {
    return null;
  }
}
function guardar(chave: string, valor: unknown) {
  try {
    localStorage.setItem(chave, typeof valor === 'string' ? valor : JSON.stringify(valor));
  } catch {
    /* armazenamento indisponível (modo privado): a preferência vale só nesta visita */
  }
}
/** CNPJ 00.000.000/0000-00 ou CPF 000.000.000-00; outros identificadores ficam como vieram. */
export function documentoFormatado(id?: string) {
  const d = (id || '').replace(/\D/g, '');
  if (d.length === 14) return d.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5');
  if (d.length === 11) return d.replace(/^(\d{3})(\d{3})(\d{3})(\d{2})$/, '$1.$2.$3-$4');
  return id || '';
}
/** Variação do último mês completo do recorte sobre o anterior. */
export function variacaoMensal(
  meses: { mes: string; valor: number; contratos: number }[], campo: 'valor' | 'contratos', hoje = new Date(),
): Variacao | null {
  const atual = hoje.getFullYear() + '-' + String(hoje.getMonth() + 1).padStart(2, '0');
  const completos = meses.filter((m) => m.mes < atual);
  if (completos.length < 2) return null;
  const [antes, depois] = completos.slice(-2);
  if (!antes[campo]) return null;
  const v = (depois[campo] - antes[campo]) / antes[campo];
  const texto = (v > 0 ? '+' : '') + (100 * v).toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + '%';
  return {
    texto, sentido: Math.abs(v) < 0.005 ? 'estavel' : v > 0 ? 'sobe' : 'desce',
    descricao: 'em ' + mesCurto(depois.mes) + ' sobre ' + mesCurto(antes.mes),
  };
}

@Component({
  selector: 'app-contratos',
  imports: [
    NgTemplateOutlet, RouterLink, EventosPublicos, LinkPesquisaCaso, Icone, Indicador, GraficoBarras, GraficoSerie,
    MapaUfs, SeloRisco, DistribuicaoRisco, RedeVinculos,
  ],
  templateUrl: './contratos.html',
  styleUrls: ['./contratos-tema.css', './contratos.css', './contratos-tabela.css', './contratos-gaveta.css', './contratos-ficha.css'],
  host: {
    '(document:keydown.escape)': 'aoEsc()',
    '(document:click)': 'fecharMenus($event)',
    '(window:resize)': 'menuContrato.set(null)',
  },
})
export class ContratosComponent {
  private http = inject(HttpClient);
  private dados = inject(ContratosDados);
  private destroyRef = inject(DestroyRef);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private botaoFechar = viewChild<ElementRef<HTMLButtonElement>>('botaoFechar');
  private gaveta = viewChild<ElementRef<HTMLElement>>('gaveta');
  private origemFoco: HTMLElement | null = null;
  readonly ufs = UFS;
  readonly abas = ABAS;
  readonly niveis = NIVEIS;
  readonly formulaRisco = FORMULA_RISCO;
  readonly seriesValor = SERIES_VALOR;
  readonly seriesQuantidade = SERIES_QUANTIDADE;
  private localidades = toSignal(inject(MapaService).municipiosBase(), { initialValue: [] });
  private porCodigo = computed(() => new Map(this.localidades().map((m) => [String(m.codigoIbge), m])));
  private nomesMunicipais = computed(() => new Map(
    this.localidades().map(m => [String(m.codigoIbge), comparar(m.nome + ' ' + (m.siglaUf || ''))]),
  ));


  /** Autocomplete de município, restrito à UF escolhida. */
  textoMunicipio = signal('');
  sugestoesAbertas = signal(false);
  sugestaoAtiva = signal(-1);
  municipiosEncontrados = computed(() => {
    const termo = comparar(this.textoMunicipio());
    const uf = this.filtros().uf;
    const daUf = this.localidades().filter((m) => !uf || m.siglaUf?.toUpperCase() === uf);
    if (!termo) return uf ? daUf.slice(0, 8) : [];
    return daUf
      .filter((m) => String(m.codigoIbge) === termo || comparar(m.nome).includes(termo))
      .sort((a, b) => Number(!comparar(a.nome).startsWith(termo)) - Number(!comparar(b.nome).startsWith(termo)))
      .slice(0, 8);
  });
  nomeMunicipio(codigo?: string) {
    const m = codigo ? this.porCodigo().get(codigo) : undefined;
    return m ? m.nome + ' · ' + m.siglaUf : codigo || '';
  }
  escolherMunicipio(codigo: number) {
    this.filtrar('municipio', String(codigo));
    this.textoMunicipio.set(this.nomeMunicipio(String(codigo)));
    this.sugestoesAbertas.set(false);
    this.sugestaoAtiva.set(-1);
  }
  digitarMunicipio(valor: string) {
    this.textoMunicipio.set(valor);
    this.sugestoesAbertas.set(true);
    this.sugestaoAtiva.set(-1);
    // Texto livre também filtra (nome parcial ou código IBGE).
    this.filtrar('municipio', valor.trim());
  }
  teclaMunicipio(evento: KeyboardEvent) {
    const lista = this.municipiosEncontrados();
    if (evento.key === 'ArrowDown' || evento.key === 'ArrowUp') {
      evento.preventDefault();
      this.sugestoesAbertas.set(true);
      const passo = evento.key === 'ArrowDown' ? 1 : -1;
      this.sugestaoAtiva.set((this.sugestaoAtiva() + passo + lista.length) % Math.max(1, lista.length));
    } else if (evento.key === 'Enter' && this.sugestoesAbertas() && lista[this.sugestaoAtiva()]) {
      evento.preventDefault();
      this.escolherMunicipio(lista[this.sugestaoAtiva()].codigoIbge);
    } else if (evento.key === 'Escape' && this.sugestoesAbertas()) {
      evento.stopPropagation();
      this.sugestoesAbertas.set(false);
    }
  }
  fecharSugestoes() {
    // Dá tempo ao clique numa sugestão antes de fechar a lista.
    setTimeout(() => this.sugestoesAbertas.set(false), 150);
  }
  escolherUf(uf: string) {
    const municipio = this.porCodigo().get(this.filtros().municipio);
    this.filtrar('uf', uf);
    if (uf && municipio && municipio.siglaUf?.toUpperCase() !== uf) {
      this.filtrar('municipio', '');
      this.textoMunicipio.set('');
    }
  }
  urlPNCPMunicipio(codigo: number) {
    return 'https://pncp.gov.br/app/contratos?pagina=1&status=todos&municipios=' + codigo;
  }
  private recarregar = new Subject<void>();
  private recarregarResumo = new Subject<void>();
  params = toSignal(this.route.paramMap, { initialValue: this.route.snapshot.paramMap });
  casoId = toSignal(this.route.queryParamMap.pipe(map((p) => p.get('caso'))), {
    initialValue: this.route.snapshot.queryParamMap.get('caso'),
  });
  estado = signal<'carregando' | 'pronto' | 'erro'>('carregando');
  /** Recarga em andamento com a tabela já visível. */
  atualizando = signal(false);
  relatorios = signal<Relatorio[]>([]);
  filtros = signal({ ...inicial });
  aba = signal<Aba>('visao');
  ordem = signal('data');
  direcao = signal(-1);
  pagina = signal(1);
  porPagina = signal(25);
  readonly opcoesPorPagina = [10, 25, 50, 100];
  compacta = signal(true);
  selecionado = signal<Item | null>(null);
  mostrarFiltros = signal(false);
  mostrarColeta = signal(false);
  /** Análises publicadas pela equipe de agentes de IA: versão pública, pseudonimizada, sem login. */
  mostrarIa = signal(false);
  analisesPublicas = signal<AnalisePublica[] | null>(null);
  erroAnalises = signal(false);
  alternarIa() {
    const abrir = !this.mostrarIa();
    this.mostrarIa.set(abrir);
    if (abrir) this.carregarAnalisesPublicas();
  }
  carregarAnalisesPublicas() {
    this.erroAnalises.set(false);
    this.analisesPublicas.set(null);
    this.dados.analisesPublicas().subscribe({
      next: (lista) => this.analisesPublicas.set(lista),
      error: () => {
        this.erroAnalises.set(true);
        this.analisesPublicas.set([]);
      },
    });
  }
  urlRelatorioPublico(id: string) {
    return urlApi('/api/intelligence/ia/painel?publico=1&analise=' + encodeURIComponent(id));
  }
  focoAnalise(a: AnalisePublica) {
    const nomes: Record<string, string> = {
      investigacao: 'Investigação inteira', pessoa: 'Pessoa', empresa: 'Empresa', orgao: 'Órgão', contrato: 'Contrato',
    };
    return (nomes[a.foco?.tipo] || a.foco?.tipo || '—') + (a.foco?.rotulo ? ' · ' + a.foco.rotulo : '');
  }
  situacaoAnalise(a: AnalisePublica) {
    if (a.status === 'concluida') return 'Concluída';
    if (a.status === 'concluida_com_falhas') return 'Concluída com falhas';
    if (a.status === 'falhou') return 'Falhou';
    return (a.etapa || 'Na fila') + (a.progresso ? ' · ' + a.progresso + '%' : '');
  }
  dataAnalise(a: AnalisePublica) {
    const s = a.finalizadoEm || a.criadoEm;
    return s ? new Date(s * 1000).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : '—';
  }
  menuExportar = signal(false);
  menuColunas = signal(false);
  menuContrato = signal<{ chave: string; x: number; y: number } | null>(null);
  metricaUf = signal<'numero' | 'moeda'>('numero');
  metricaSerie = signal<'valor' | 'quantidade'>('valor');
  aviso = signal('');

  // ---- Coleta nacional no servidor ----
  coberturaNacional = signal<CoberturaNacional | null>(null);
  erroCobertura = signal('');
  comandoEmAndamento = signal(false);
  ufColeta = signal('');
  situacaoMunicipio = signal<SituacaoMunicipio | null>(null);
  /** Modo investigação: uma consulta específica (?caso=), filtrada no navegador como antes. */
  modoCaso = computed(() => !!this.casoId());
  resultado = signal<RespostaNacional | null>(null);
  detalheItem = signal<Item | null>(null);
  coletando = computed(() => this.coberturaNacional()?.execucao.estado === 'executando');
  progresso = computed(() => this.coberturaNacional()?.execucao.progresso ?? 0);
  /** Estimativa de término a partir do ritmo medido. */
  previsao = computed(() => {
    const r = this.coberturaNacional()?.execucao.ritmo;
    if (!r || !r.diasRestantes) return '';
    const horas = (r.diasRestantes * r.segundosPorDia) / 3600;
    return horas >= 1 ? 'cerca de ' + Math.round(horas) + ' h' : 'menos de 1 h';
  });
  carregarCobertura() {
    this.dados.cobertura().subscribe({
      next: (c) => {
        this.coberturaNacional.set(c);
        this.erroCobertura.set('');
      },
      error: () => this.erroCobertura.set('O serviço de coleta não respondeu. A cobertura não pôde ser verificada.'),
    });
  }
  /** Coleta de todo o Brasil, ou com a UF analisada primeiro. */
  async comandar(acao: 'coletar' | 'pausar' | 'cancelar', uf?: string) {
    if (acao === 'cancelar' && !confirm('Cancelar a coleta? O que já foi coletado fica guardado; uma nova coleta continua de onde parou.')) return;
    this.comandoEmAndamento.set(true);
    try {
      this.coberturaNacional.set(await firstValueFrom(this.dados.comandar(acao, uf)));
      this.erroCobertura.set('');
    } catch {
      this.erroCobertura.set('O comando não foi aceito pelo serviço de coleta. Tente de novo.');
    } finally {
      this.comandoEmAndamento.set(false);
    }
  }
  porcentagem(parte: number, todo: number) {
    return todo ? Math.round((1000 * parte) / todo) / 10 : 0;
  }
  nomeUf(sigla: string) {
    return UFS.find((u) => u.sigla === sigla)?.nome || sigla;
  }
  dataCurta(d?: string | null) {
    return d ? dataPublica(d) : '—';
  }
  dataHoraUnix = dataHoraUnix;
  private itemNacional(x: ContratoNacional): Item {
    const r = x.registro;
    const grafo = [
      ...(r.orgao ? [{ de: r.orgao, para: r.id, tipo: 'contratou', registro: r.id, evidencia: r.evidencia }] : []),
      ...(r.fornecedor ? [{ de: r.id, para: r.fornecedor, tipo: 'fornecido por', registro: r.id, evidencia: r.evidencia }] : []),
    ];
    const caso: Relatorio = {
      id: '', objeto: 'Coleta nacional do PNCP', versao: 1, atualizadoEm: x.evidencia.coletadoEm,
      registros: [r], evidencias: [x.evidencia], grafo, alertas: x.alertas, sincronizacoes: [],
    };
    return {
      r, caso, ficha: fichaContrato(r), alertas: x.alertas.length,
      grave: x.alertas.some((a) => /alta|grave|cr[ií]tic/i.test((a.severidade || '') + ' ' + (a.confianca || ''))),
      risco: x.risco ?? calcularRisco(x.alertas), valorInicial: x.valorInicial ?? null, evidencia: x.evidencia,
      unidade: x.unidade, processo: x.processo,
    };
  }
  /** Parâmetros do recorte (filtros), comuns à lista e ao resumo. */
  private parametrosFiltro(): Record<string, string> {
    const p: Record<string, string> = {};
    for (const [k, v] of Object.entries(this.filtros())) if (v.trim()) p[k] = v.trim();
    return p;
  }
  /** Parâmetros da consulta ao servidor a partir dos filtros, da ordem e da página. */
  private parametrosServidor(pagina: number, tamanho: number): Record<string, string> {
    return {
      ...this.parametrosFiltro(), pagina: String(pagina), tamanho: String(tamanho),
      ordem: this.ordem(), direcao: this.direcao() === 1 ? 'asc' : 'desc',
    };
  }
  /** Controle PNCP do contrato da rota de detalhe: CNPJ-2-SEQUENCIAL/ANO. */
  private controleDaRota(): string | null {
    const p = this.params();
    if (!p.has('cnpj')) return null;
    return p.get('cnpj') + '-2-' + String(Number(p.get('sequencial'))).padStart(6, '0') + '/' + p.get('ano');
  }
  private carregar(): Observable<'pronto' | 'erro'> {
    const caso = this.casoId();
    if (caso) {
      return this.http.get<Relatorio>(API_CASOS + '/' + encodeURIComponent(caso)).pipe(
        map((r) => {
          this.relatorios.set([r]);
          return 'pronto' as const;
        }),
        catchError(() => of('erro' as const)),
      );
    }
    if (this.detalhe()) {
      const controle = this.controleDaRota();
      if (!controle) return of('pronto' as const);
      return this.dados.contratos({ controle, tamanho: '1' }).pipe(
        map((r) => {
          this.detalheItem.set(r.itens[0] ? this.itemNacional(r.itens[0]) : null);
          return 'pronto' as const;
        }),
        catchError(() => of('erro' as const)),
      );
    }
    return this.dados.contratos(this.parametrosServidor(this.pagina(), this.porPagina())).pipe(
      map((r) => {
        this.resultado.set(r);
        return 'pronto' as const;
      }),
      catchError(() => of('erro' as const)),
    );
  }

  // ---- Resumo analítico do recorte ----
  resumoRemoto = signal<ResumoContratos | null>(null);
  /** No modo investigação os agregados saem dos contratos do caso, já carregados no navegador. */
  private resumoLocal = computed<ResumoContratos>(() => {
    const lista = this.filtradosComRisco();
    const meses = new Map<string, { mes: string; contratos: number; valor: number; valorInicial: number }>();
    const acumular = (m: Map<string, { nome: string; contratos: number; valor: number }>, chave: string, v: number) => {
      const a = m.get(chave) ?? { nome: chave || 'Não informado', contratos: 0, valor: 0 };
      a.contratos++; a.valor += v; m.set(chave, a);
    };
    const modalidades = new Map(), instrumentos = new Map(), ufs = new Map();
    const fornecedores = new Map<string, { documento: string; nome: string; contratos: number; valor: number }>();
    const niveis = new Map<NivelRisco, number>();
    const alertas = new Map<string, Alerta>(), contratosPorAlerta = new Map<string, number>();
    let valor = 0, valorInicial = 0, acrescimo = 0;
    for (const i of lista) {
      const v = i.r.valorSuspeito ? 0 : numeroOuNulo(i.r.valor) ?? 0;
      const vi = i.r.valorSuspeito ? 0 : numeroOuNulo(i.valorInicial) ?? 0;
      valor += v; valorInicial += vi;
      if (vi > 0 && v > vi) acrescimo += v - vi;
      const mes = (i.r.data || '').slice(0, 7);
      if (mes) {
        const m = meses.get(mes) ?? { mes, contratos: 0, valor: 0, valorInicial: 0 };
        m.contratos++; m.valor += v; m.valorInicial += vi; meses.set(mes, m);
      }
      acumular(modalidades, i.r.modalidade || '', v);
      acumular(instrumentos, i.r.situacao || '', v);
      if (i.r.uf) acumular(ufs, i.r.uf.toUpperCase(), v);
      if (i.r.fornecedor) {
        const f = fornecedores.get(i.r.fornecedor) ?? { documento: i.r.fornecedor, nome: i.r.nome || i.r.fornecedor, contratos: 0, valor: 0 };
        f.contratos++; f.valor += v; fornecedores.set(i.r.fornecedor, f);
      }
      niveis.set(i.risco.nivel, (niveis.get(i.risco.nivel) ?? 0) + 1);
      for (const a of this.alertasDoItem(i)) {
        alertas.set(a.id, a);
        contratosPorAlerta.set(a.id, (contratosPorAlerta.get(a.id) ?? 0) + 1);
      }
    }
    const categorias = new Map<string, { tipo: string; categoria: string; alertas: number; contratos: number }>();
    for (const a of alertas.values()) {
      const c = categorias.get(a.tipo) ?? { tipo: a.tipo, categoria: a.categoria, alertas: 0, contratos: 0 };
      c.alertas++; c.contratos += contratosPorAlerta.get(a.id) ?? 0; categorias.set(a.tipo, c);
    }
    const ordenar = <T extends { contratos: number }>(m: Map<string, T>) => [...m.values()].sort((a, b) => b.contratos - a.contratos);
    const sobrepreco = [...alertas.values()]
      .filter((a) => a.valor && /^(PRECO_ATIPICO|PRECO_ACIMA_REFERENCIA|PAGAMENTO_ACIMA_MEDICAO|PAGO_ACIMA_)/.test(a.tipo))
      .reduce((t, a) => t + Number(a.valor), 0);
    return {
      estado: 'pronto',
      totais: {
        contratos: lista.length, valor, valorInicial, acrescimo,
        valoresSuspeitos: lista.filter((i) => i.r.valorSuspeito).length,
        comAlertas: lista.filter((i) => i.alertas > 0).length, indicios: alertas.size,
        riscoElevado: lista.filter((i) => nivelCritico(i.risco.nivel)).length, sobrepreco: sobrepreco || null,
      },
      porMes: [...meses.values()].sort((a, b) => a.mes.localeCompare(b.mes)),
      porModalidade: ordenar(modalidades), porInstrumento: ordenar(instrumentos),
      porUf: ordenar(ufs).map((u: { nome: string; contratos: number; valor: number }) => ({ uf: u.nome, contratos: u.contratos, valor: u.valor })),
      fornecedores: [...fornecedores.values()].sort((a, b) => b.valor - a.valor).slice(0, 10),
      risco: NIVEIS.map((n) => ({ nivel: n.id, contratos: niveis.get(n.id) ?? 0 })),
      indicios: [...categorias.values()].sort((a, b) => b.contratos - a.contratos),
    };
  });
  resumo = computed<ResumoContratos | null>(() => (this.modoCaso() ? this.resumoLocal() : this.resumoRemoto()));
  resumoPronto = computed(() => this.resumo()?.estado === 'pronto' && !!this.resumo()?.totais);
  totais = computed(() => (this.resumoPronto() ? this.resumo()!.totais! : null));

  // ---- Indicadores principais ----
  cobertura = computed(() => {
    const c = this.coberturaNacional();
    return {
      municipios: c?.municipiosColetados ?? 0,
      total: c?.municipiosTotal ?? 0,
      ufs: c?.ufsComColeta ?? 0,
      comAlertas: c?.municipiosComAlertas ?? 0,
    };
  });
  /** Do resumo quando pronto (conta as linhas do recorte, como os gráficos); antes dele, a contagem rápida da lista. */
  totalContratos = computed(() => this.totais()?.contratos ?? (this.modoCaso() ? 0 : this.resultado()?.totalRecorte ?? 0));
  valorTotal = computed(() => {
    if (!this.modoCaso() && this.resultado()?.valorTotal != null) return Number(this.resultado()!.valorTotal);
    return this.totais()?.valor ?? null;
  });
  valorTotalTexto = computed(() => moedaCompacta(this.valorTotal()));
  valorTotalCompleto = computed(() => moedaCompleta(this.valorTotal()));
  variacaoContratos = computed(() => variacaoMensal(this.resumo()?.porMes ?? [], 'contratos'));
  variacaoValor = computed(() => variacaoMensal(this.resumo()?.porMes ?? [], 'valor'));
  ultimaSincronizacao = computed(() => {
    const t = this.modoCaso()
      ? Math.max(0, ...this.relatorios().map((r) => r.atualizadoEm || 0))
      : this.coberturaNacional()?.execucao.ultimaAtividade || 0;
    return t || null;
  });
  ultimaSincronizacaoTexto = computed(() => dataHoraUnix(this.ultimaSincronizacao()));
  ultimaSincronizacaoRelativa = computed(() => tempoRelativo(this.ultimaSincronizacao()));
  totalComAlertas = computed(() => this.modoCaso()
    ? this.itens().filter(i => i.alertas > 0).length
    : this.resultado()?.comAlertas ?? 0);
  alertasSelecionados = computed(() => {
    const item = this.selecionado();
    return item ? this.alertasDoItem(item) : [];
  });
  private alertasDoItem(item: Item): Alerta[] {
    return item.caso.alertas.filter((a) => a.documentos.includes(item.r.id));
  }

  // ---- Gráficos ----
  pontosSerie = computed<PontoSerie[]>(() =>
    (this.resumo()?.porMes ?? []).map((m) => ({
      mes: m.mes, valores: { valor: m.valor, valorInicial: m.valorInicial, contratos: m.contratos },
    })));
  barrasFornecedores = computed<Barra[]>(() =>
    (this.resumo()?.fornecedores ?? []).map((f) => ({
      chave: f.documento, rotulo: f.nome, valor: f.valor,
      detalhe: f.contratos.toLocaleString('pt-BR') + ' contratos · ' + documentoFormatado(f.documento),
    })));
  barrasModalidade = computed<Barra[]>(() =>
    (this.resumo()?.porModalidade ?? []).map((m) => ({
      chave: m.nome === 'Não informado' ? '' : m.nome, rotulo: m.nome, valor: m.contratos,
      detalhe: moedaCompacta(m.valor) + ' contratados',
    })));
  barrasModalidadeValor = computed<Barra[]>(() =>
    [...(this.resumo()?.porModalidade ?? [])].sort((a, b) => b.valor - a.valor).map((m) => ({
      chave: m.nome === 'Não informado' ? '' : m.nome, rotulo: m.nome, valor: m.valor,
      detalhe: m.contratos.toLocaleString('pt-BR') + ' contratos',
    })));
  barrasInstrumento = computed<Barra[]>(() =>
    [...(this.resumo()?.porInstrumento ?? [])].sort((a, b) => b.valor - a.valor).map((m) => ({
      chave: m.nome === 'Não informado' ? '' : m.nome, rotulo: m.nome, valor: m.valor,
      detalhe: m.contratos.toLocaleString('pt-BR') + ' contratos',
    })));
  barrasIndicios = computed<Barra[]>(() =>
    (this.resumo()?.indicios ?? []).map((c) => ({
      chave: c.tipo, rotulo: nomeTipoAlerta(c.tipo), valor: c.contratos,
      detalhe: c.alertas.toLocaleString('pt-BR') + (c.alertas === 1 ? ' alerta' : ' alertas') + ' · categoria ' + c.categoria,
      cor: 'var(--ci-risco-moderado)',
    })));
  participacaoFornecedor(valor: number) {
    return porcentagem(valor, this.totais()?.valor ?? 0);
  }
  modalidadesDisponiveis = computed(() => {
    const doRecorte = (this.resumo()?.porModalidade ?? []).map((m) => m.nome).filter((n) => n !== 'Não informado');
    return [...new Set([...doRecorte, ...MODALIDADES_PNCP])].sort((a, b) => a.localeCompare(b, 'pt-BR'));
  });
  instrumentosDisponiveis = computed(() => {
    const doRecorte = (this.resumo()?.porInstrumento ?? []).map((m) => m.nome).filter((n) => n !== 'Não informado');
    return [...new Set([...doRecorte, ...INSTRUMENTOS_PNCP])].sort((a, b) => a.localeCompare(b, 'pt-BR'));
  });
  vinculosRede = computed<VinculoContrato[]>(() =>
    this.visiveis().map((i) => ({
      orgao: i.r.orgao, nomeOrgao: i.r.nomeOrgao, fornecedor: i.r.fornecedor, nome: i.r.nome,
      valor: i.r.valorSuspeito ? 0 : numeroOuNulo(i.r.valor) ?? 0, critico: nivelCritico(i.risco.nivel),
    })));

  // ---- Ficha (dossiê) ----
  objetoAberto = signal(false);
  analisesFicha = signal<AnalisePublica[] | null>(null);
  /** Só os grupos com registros: seções vazias não aparecem na ficha. */
  registrosVinculados = computed(() => this.grupos().filter((g) => g.itens.length));
  /** Vigência: dias restantes (ou encerrada) e o quanto do prazo já passou. */
  vigencia(i: Item) {
    const ini = i.r.inicioVigencia && Date.parse(i.r.inicioVigencia.slice(0, 10));
    const fim = i.r.fimVigencia && Date.parse(i.r.fimVigencia.slice(0, 10));
    if (!ini || !fim || !Number.isFinite(ini) || !Number.isFinite(fim) || fim < ini) return null;
    const agora = Date.now();
    const pct = Math.round(Math.min(100, Math.max(0, (100 * (agora - ini)) / Math.max(1, fim - ini))));
    const dias = Math.ceil((fim - agora) / 86_400_000);
    const texto = agora < ini ? 'Ainda não iniciada' : dias < 0 ? 'Encerrada há ' + numero(-dias) + (dias === -1 ? ' dia' : ' dias')
      : dias === 0 ? 'Termina hoje' : numero(dias) + (dias === 1 ? ' dia restante' : ' dias restantes');
    return { pct, texto };
  }
  /** Abre o chat com a equipe de agentes no contexto da análise (mini chat do app). */
  conversarSobre(analise: string) {
    window.dispatchEvent(new CustomEvent('vigiasus:abrir-chat', { detail: { analise } }));
  }

  // ---- Gaveta de investigação ----
  analisesIA = signal<AnalisePublica[] | null>(null);
  selecionar(item: Item, evento?: Event) {
    this.origemFoco = (evento?.currentTarget as HTMLElement) || null;
    this.menuContrato.set(null);
    this.selecionado.set(item);
    this.analisesIA.set(null);
    this.dados.analisesDoContrato(item.ficha.id).subscribe((lista) => {
      if (this.selecionado() === item) this.analisesIA.set(lista);
    });
    setTimeout(() => this.botaoFechar()?.nativeElement.focus());
  }
  fecharDrawer() {
    if (!this.selecionado()) return;
    this.selecionado.set(null);
    this.origemFoco?.focus();
  }
  aoEsc() {
    if (this.menuContrato() || this.menuExportar() || this.menuColunas()) {
      const origem = this.menuContrato()?.chave;
      this.fecharMenus();
      if (origem) (document.getElementById('acoes-' + origem) as HTMLElement | null)?.focus();
      return;
    }
    this.fecharDrawer();
  }
  /** Mantém o foco do teclado dentro da gaveta aberta (diálogo modal). */
  prenderFoco(evento: KeyboardEvent) {
    if (evento.key !== 'Tab') return;
    const focaveis = [...(this.gaveta()?.nativeElement.querySelectorAll<HTMLElement>(
      'a[href], button:not([disabled]), summary, [tabindex]:not([tabindex="-1"])') ?? [])]
      .filter((e) => e.offsetParent !== null);
    if (!focaveis.length) return;
    const [primeiro, ultimo] = [focaveis[0], focaveis[focaveis.length - 1]];
    if (evento.shiftKey && document.activeElement === primeiro) {
      evento.preventDefault();
      ultimo.focus();
    } else if (!evento.shiftKey && document.activeElement === ultimo) {
      evento.preventDefault();
      primeiro.focus();
    }
  }
  teclaLinha(evento: KeyboardEvent, item: Item) {
    if (evento.target !== evento.currentTarget) return;
    if (evento.key === 'Enter' || evento.key === ' ') {
      evento.preventDefault();
      this.selecionar(item, evento);
    }
  }
  linhaDoTempo(i: Item) {
    const eventos = [
      { data: i.r.inicioVigencia, nome: 'Assinatura e início da vigência' },
      { data: i.r.data, nome: 'Publicação no PNCP' },
      { data: i.r.fimVigencia, nome: 'Fim da vigência' },
    ].filter((e): e is { data: string; nome: string } => !!e.data && /^\d{4}-\d{2}-\d{2}/.test(e.data));
    const hoje = new Date().toISOString().slice(0, 10);
    return eventos
      .sort((a, b) => a.data.localeCompare(b.data))
      .map((e) => ({ ...e, texto: dataPublica(e.data), futuro: e.data.slice(0, 10) > hoje }));
  }
  acrescimo(i: Item) {
    const v = numeroOuNulo(i.r.valor), vi = numeroOuNulo(i.valorInicial);
    if (i.r.valorSuspeito || v == null || vi == null || vi <= 0) return null;
    return { valor: v - vi, texto: (v - vi >= 0 ? '+' : '') + porcentagem(v - vi, vi) };
  }
  urlPdfAnalise(id: string) {
    return urlApi(this.dados.urlPdfAnalise(id));
  }

  campos: { id: Filtro; nome: string }[] = [
    { id: 'busca', nome: 'Busca' },
    { id: 'uf', nome: 'Estado' },
    { id: 'municipio', nome: 'Município' },
    { id: 'orgao', nome: 'Órgão' },
    { id: 'fornecedor', nome: 'Fornecedor' },
    { id: 'modalidade', nome: 'Modalidade' },
    { id: 'situacao', nome: 'Instrumento' },
    { id: 'risco', nome: 'Risco' },
    { id: 'min', nome: 'Valor mínimo' },
    { id: 'max', nome: 'Valor máximo' },
    { id: 'inicio', nome: 'Publicado de' },
    { id: 'fim', nome: 'Publicado até' },
    { id: 'alertas', nome: 'Indícios' },
  ];
  filtrosAvancadosAtivos = computed(() => ['fornecedor', 'min', 'max'].filter((k) => this.filtros()[k as Filtro]).length);

  // ---- Colunas: visibilidade, ordem e largura, guardadas no navegador ----
  readonly colunas = COLUNAS;
  private preferenciasColunas = lerArmazenado<{ visiveis?: Coluna[]; larguras?: Partial<Record<Coluna, number>> }>(CHAVE_COLUNAS);
  private colunasEscolhidas = signal<Set<Coluna>>(new Set(
    this.preferenciasColunas?.visiveis?.filter((c) => COLUNAS.some((d) => d.id === c)) ?? PADRAO_VISIVEIS));
  larguras = signal<Record<Coluna, number>>(Object.fromEntries(COLUNAS.map((c) => [
    c.id, Math.max(c.minima, this.preferenciasColunas?.larguras?.[c.id] ?? c.largura)])) as Record<Coluna, number>);
  colunasVisiveis = computed(() => this.colunas.filter((c) => this.colunasEscolhidas().has(c.id)));
  larguraTabela = computed(() => 40 + 52 + this.colunasVisiveis().reduce((t, c) => t + this.larguras()[c.id], 0));
  visivel(c: Coluna) {
    return this.colunasEscolhidas().has(c);
  }
  alternarColuna(c: Coluna) {
    const atual = new Set(this.colunasEscolhidas());
    if (atual.has(c)) {
      if (atual.size > 1) atual.delete(c);
    } else atual.add(c);
    this.colunasEscolhidas.set(atual);
    this.guardarColunas();
  }
  restaurarColunas() {
    this.colunasEscolhidas.set(new Set(PADRAO_VISIVEIS));
    this.larguras.set(Object.fromEntries(COLUNAS.map((c) => [c.id, c.largura])) as Record<Coluna, number>);
    this.guardarColunas();
  }
  private guardarColunas() {
    guardar(CHAVE_COLUNAS, { visiveis: [...this.colunasEscolhidas()], larguras: this.larguras() });
  }
  /** Redimensiona arrastando a borda do cabeçalho. */
  iniciarRedimensionar(evento: PointerEvent, c: DefColuna) {
    evento.preventDefault();
    evento.stopPropagation();
    const alvo = evento.currentTarget as HTMLElement;
    alvo.setPointerCapture(evento.pointerId);
    const x0 = evento.clientX, l0 = this.larguras()[c.id];
    const mover = (e: PointerEvent) =>
      this.larguras.update((l) => ({ ...l, [c.id]: Math.max(c.minima, Math.round(l0 + e.clientX - x0)) }));
    const soltar = () => {
      alvo.removeEventListener('pointermove', mover);
      alvo.removeEventListener('pointerup', soltar);
      alvo.removeEventListener('pointercancel', soltar);
      this.guardarColunas();
    };
    alvo.addEventListener('pointermove', mover);
    alvo.addEventListener('pointerup', soltar);
    alvo.addEventListener('pointercancel', soltar);
  }
  /** Redimensiona pelo teclado: setas mudam 16 px. */
  teclaRedimensionar(evento: KeyboardEvent, c: DefColuna) {
    const passo = evento.key === 'ArrowRight' ? 16 : evento.key === 'ArrowLeft' ? -16 : 0;
    if (!passo) return;
    evento.preventDefault();
    this.larguras.update((l) => ({ ...l, [c.id]: Math.max(c.minima, l[c.id] + passo) }));
    this.guardarColunas();
  }

  // ---- Seleção múltipla ----
  private selecao = signal(new Map<string, Item>());
  chave(i: Item) {
    return i.r.fonte + '|' + i.ficha.id;
  }
  /** Identificador seguro para atributos id do DOM. */
  chaveDom(i: Item) {
    return this.chave(i).replace(/[^A-Za-z0-9_-]/g, '_');
  }
  totalSelecionados = computed(() => this.selecao().size);
  marcado(i: Item) {
    return this.selecao().has(this.chave(i));
  }
  alternarSelecao(i: Item) {
    const m = new Map(this.selecao());
    if (m.has(this.chave(i))) m.delete(this.chave(i));
    else m.set(this.chave(i), i);
    this.selecao.set(m);
  }
  paginaMarcada = computed(() => {
    const v = this.visiveis();
    const n = v.filter((i) => this.selecao().has(this.chave(i))).length;
    return n === 0 ? 'nenhum' : n === v.length ? 'todos' : 'parcial';
  });
  alternarPagina() {
    const m = new Map(this.selecao());
    const marcar = this.paginaMarcada() !== 'todos';
    for (const i of this.visiveis()) {
      if (marcar) m.set(this.chave(i), i);
      else m.delete(this.chave(i));
    }
    this.selecao.set(m);
  }
  limparSelecao() {
    this.selecao.set(new Map());
  }

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((q) => {
      const filtros = { ...inicial };
      for (const chave of FILTROS) filtros[chave] = q.get(chave) || '';
      filtros.uf = filtros.uf.trim().toUpperCase();
      const aba = q.get('aba') as Aba | null;
      this.aba.set(ABAS.some((a) => a.id === aba) ? aba! : 'visao');
      if (JSON.stringify(filtros) !== JSON.stringify(untracked(this.filtros))) {
        this.filtros.set(filtros);
        if (comparar(untracked(this.textoMunicipio)) !== comparar(filtros.municipio)) this.textoMunicipio.set(filtros.municipio);
        this.pagina.set(1);
      }
    });
    // Filtros e aba ficam no endereço: sobrevivem à troca de aba, ao recarregar e podem ser compartilhados.
    effect(() => {
      const filtros = this.filtros(), aba = this.aba(), caso = this.casoId();
      if (untracked(this.detalhe)) return;
      const queryParams: Record<string, string | null> = { caso: caso || null, aba: aba === 'visao' ? null : aba };
      for (const k of FILTROS) queryParams[k] = filtros[k].trim() || null;
      untracked(() => void this.router.navigate([], { relativeTo: this.route, queryParams, replaceUrl: true }));
    });
    // Quando a lista de municípios chega, mostra o nome no lugar do código IBGE.
    effect(() => {
      const codigo = this.filtros().municipio;
      if (/^\d{7}$/.test(codigo) && this.porCodigo().has(codigo) && untracked(this.textoMunicipio) === codigo)
        this.textoMunicipio.set(this.nomeMunicipio(codigo));
    });
    // Uma consulta ao servidor por mudança de filtro, ordem ou página. No modo investigação (?caso=)
    // o caso é carregado uma vez e filtrado no navegador, como antes.
    const consulta = computed(() => JSON.stringify(this.casoId()
      ? { caso: this.casoId() }
      : { detalhe: this.detalhe() ? this.controleDaRota() : null, filtros: this.filtros(), ordem: this.ordem(),
          direcao: this.direcao(), pagina: this.pagina(), porPagina: this.porPagina() }));
    combineLatest([toObservable(consulta).pipe(debounceTime(250), distinctUntilChanged()),
      this.recarregar.pipe(startWith(null))])
      .pipe(
        switchMap(() => {
          // Recarga mantém a tabela visível; só a primeira carga mostra o esqueleto.
          if (!this.itens().length && !this.detalheItem()) this.estado.set('carregando');
          else this.atualizando.set(true);
          return this.carregar();
        }),
        takeUntilDestroyed(),
      )
      .subscribe((estado) => {
        this.estado.set(estado);
        this.atualizando.set(false);
      });
    // Resumo do recorte: o servidor calcula em segundo plano; consulta de novo enquanto calcula.
    const recorte = computed(() => (this.casoId() || this.detalhe() ? null : JSON.stringify(this.parametrosFiltro())));
    combineLatest([toObservable(recorte).pipe(debounceTime(400), distinctUntilChanged()),
      this.recarregarResumo.pipe(startWith(null))])
      .pipe(
        switchMap(([chave]) => {
          if (chave == null) return of(null);
          const anterior = untracked(this.resumoRemoto);
          if (!anterior || anterior.estado !== 'pronto') this.resumoRemoto.set(null);
          return timer(0, 4000).pipe(
            switchMap(() => this.dados.resumo(JSON.parse(chave))),
            takeWhile((r) => r.estado === 'calculando', true),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((r) => this.resumoRemoto.set(r));
    // Situação do município escolhido: sem coleta, coletado sem alertas ou com alertas.
    effect(() => {
      const codigo = this.filtros().municipio;
      if (!/^\d{7}$/.test(codigo) || this.casoId()) {
        this.situacaoMunicipio.set(null);
        return;
      }
      this.dados.municipio(codigo).subscribe((m) => this.situacaoMunicipio.set(m));
    });
    // Análises publicadas da equipe de IA com este contrato como alvo.
    effect(() => {
      const i = this.atual();
      if (!this.detalhe() || !i) return;
      untracked(() => {
        this.analisesFicha.set(null);
        this.objetoAberto.set(false);
        this.dados.analisesDoContrato(i.ficha.id).subscribe((lista) => this.analisesFicha.set(lista));
      });
    });
    this.carregarCobertura();
    const relogio = setInterval(() => {
      if (this.coletando() || this.erroCobertura()) this.carregarCobertura();
    }, 10000);
    this.destroyRef.onDestroy(() => clearInterval(relogio));
  }
  tentar() {
    this.estado.set('carregando');
    this.recarregar.next();
  }
  /** Botão "Atualizar dados": lista, resumo e cobertura de novo. */
  atualizar() {
    this.recarregar.next();
    this.recarregarResumo.next();
    if (!this.modoCaso()) this.carregarCobertura();
  }
  itens = computed(() => this.modoCaso()
    ? this.itensCaso()
    : (this.resultado()?.itens || []).map((x) => this.itemNacional(x)));
  private itensCaso = computed(() => {
    const unicos = new Map<string, Item>();
    for (const caso of [...this.relatorios()].sort((a, b) => b.atualizadoEm - a.atualizadoEm)) {
      const porDocumento = new Map<string, Alerta[]>();
      for (const a of caso.alertas)
        for (const id of a.documentos) porDocumento.set(id, [...(porDocumento.get(id) ?? []), a]);
      for (const r of caso.registros) {
        if (r.tipo !== 'CONTRATO') continue;
        const ficha = fichaContrato(r),
          key = r.fonte + '|' + ficha.id;
        const alertas = porDocumento.get(r.id) ?? [];
        if (!unicos.has(key))
          unicos.set(key, {
            r, caso, ficha, alertas: alertas.length,
            grave: alertas.some((a) => /alta|grave|cr[ií]tic/i.test((a.severidade || '') + ' ' + (a.confianca || ''))),
            risco: calcularRisco(alertas), valorInicial: null,
            evidencia: caso.evidencias.find((e) => e.id === r.evidencia),
          });
      }
    }
    return [...unicos.values()];
  });
  detalhe = computed(() => this.params().has('cnpj') || this.params().has('id'));
  atual = computed(() => {
    const p = this.params();
    if (!this.modoCaso()) return this.detalheItem() || undefined;
    return this.itens().find((i) => {
      const rota = i.ficha.rota;
      return p.has('cnpj')
        ? rota[1] === p.get('cnpj') &&
            rota[2] === p.get('ano') &&
            Number(rota[3]) === Number(p.get('sequencial'))
        : i.r.fonte === p.get('fonte') && i.ficha.id === p.get('id');
    });
  });
  vinculados = computed(() => {
    const i = this.atual();
    return i
      ? i.caso.registros.filter(
          (r) =>
            r.id === i.r.id ||
            r.contrato === i.ficha.id ||
            (!!i.r.licitacao && r.registro === i.r.licitacao),
        )
      : [];
  });
  evidencias = computed(() => {
    const ids = new Set(this.vinculados().map((r) => r.evidencia));
    return this.atual()?.caso.evidencias.filter((e) => ids.has(e.id)) || [];
  });
  alertasItem = computed(() => {
    const ids = new Set(this.vinculados().map((r) => r.id));
    return this.atual()?.caso.alertas.filter((a) => a.documentos.some((id) => ids.has(id))) || [];
  });
  grupos = computed(() => {
    const rs = this.vinculados();
    return [
      {
        nome: 'Histórico e aditivos',
        itens: rs.filter((r) => ['ADITIVO', 'APOSTILAMENTO', 'ALTERACAO'].includes(r.tipo)),
      },
      {
        nome: 'Itens do contrato',
        itens: rs.filter((r) => ['ITEM', 'ITEM_CONTRATO', 'ITEM_LICITACAO'].includes(r.tipo)),
      },
      { nome: 'Documentos', itens: rs.filter((r) => ['DOCUMENTO', 'ANEXO'].includes(r.tipo)) },
    ];
  });
  vinculos = computed(() => {
    const i = this.atual();
    return i ? i.caso.grafo.filter((v) => v.registro === i.r.id) : [];
  });
  origemPNCP = computed(() => this.urlContratacao(this.atual()?.r.licitacao));
  urlContratacao(id?: string) {
    const m = id && /^([A-Z0-9]{14})-1-(\d+)\/(\d{4})$/i.exec(id);
    return m ? 'https://pncp.gov.br/app/editais/' + m[1] + '/' + m[3] + '/' + Number(m[2]) : null;
  }
  rede = computed(() => {
    const links = this.vinculos(),
      item = this.atual();
    if (!item || !links.length) return null;
    const ids = [...new Set(links.flatMap((v) => [v.de, v.para]))];
    const ordem = [item.r.orgao, item.ficha.id, item.r.fornecedor].filter(
      (id) => !!id && ids.includes(id),
    ) as string[];
    const lista = [...new Set([...ordem, ...ids])];
    const nos = lista.map((id, i) => ({
      id,
      x: 44 + i * 120,
      nome: this.nomes(id),
      tipo:
        id === item.r.orgao
          ? 'Órgão'
          : id === item.ficha.id
            ? 'Contrato'
            : id === item.r.fornecedor
              ? 'Fornecedor'
              : 'Entidade',
    }));
    const mapa = new Map(nos.map((n) => [n.id, n]));
    return {
      nos,
      largura: Math.max(140, nos.length * 120 - 32),
      arestas: links.map((v) => ({ a: mapa.get(v.de)!, b: mapa.get(v.para)!, tipo: v.tipo })),
    };
  });
  nomes(id: string) {
    const r = this.atual()?.r;
    return r?.orgao === id
      ? r.nomeOrgao || id
      : r?.fornecedor === id
        ? r.nome || id
        : r?.contrato === id
          ? this.atual()!.ficha.numero
          : id;
  }
  /** Valor de ordenação no navegador (modo investigação), pelas mesmas chaves do servidor. */
  coluna(i: Item, ordem: string): string | number {
    switch (ordem) {
      case 'numero': return i.ficha.numero;
      case 'objeto': return i.ficha.objeto;
      case 'orgao': return i.r.nomeOrgao || '';
      case 'fornecedor': return i.r.nome || i.r.fornecedor || '';
      case 'valor': return i.r.valorSuspeito ? -1 : numeroOuNulo(i.r.valor) ?? -1;
      case 'vigencia': return i.r.fimVigencia || '';
      case 'situacao': return i.r.situacao || '';
      case 'modalidade': return i.r.modalidade || '';
      case 'alertas': return i.alertas;
      case 'risco': return i.risco.pontuacao;
      default: return i.r.data || '';
    }
  }
  /** Contratos que passam por todos os filtros, exceto alertas e risco (base das contagens). */
  private filtradosSemAlerta = computed(() => {
    if (!this.modoCaso()) return this.itens();
    const f = this.filtros();
    const municipio = comparar(f.municipio);
    const nomes = this.nomesMunicipais();
    return this.itens().filter((i) => {
      const r = i.r,
        v = r.valor == null ? NaN : Number(r.valor);
      return (
        contem(
          [i.ficha.numero, i.ficha.id, i.ficha.objeto, r.nome, r.nomeOrgao, r.fornecedor, r.orgao].join(' '),
          f.busca,
        ) &&
        (!municipio || String(r.municipio) === municipio || !!nomes.get(String(r.municipio))?.includes(municipio)) &&
        (!f.uf || r.uf?.toUpperCase() === f.uf) &&
        contem([r.orgao, r.nomeOrgao].join(' '), f.orgao) &&
        contem([r.nome, r.fornecedor].join(' '), f.fornecedor) &&
        (!f.min || v >= +f.min) &&
        (!f.max || v <= +f.max) &&
        (!f.inicio || (!!r.data && r.data >= f.inicio)) &&
        (!f.fim || (!!r.data && r.data <= f.fim)) &&
        contem((r.modalidade || 'Não informada') + ' ' + (r.situacao || ''), f.modalidade) &&
        contem(r.situacao || '', f.situacao)
      );
    });
  });
  private filtradosComRisco = computed(() => {
    const risco = this.filtros().risco;
    return risco ? this.filtradosSemAlerta().filter((i) => i.risco.nivel === risco) : this.filtradosSemAlerta();
  });
  contagemAbas = computed(() => {
    const r = this.resultado();
    if (!this.modoCaso()) return { todos: r?.totalRecorte ?? 0, alertas: r?.comAlertas ?? 0 };
    const lista = this.filtradosComRisco();
    return { todos: lista.length, alertas: lista.filter((i) => i.alertas > 0).length };
  });
  ordenados = computed(() => {
    // No acervo nacional, filtro, ordem e página já vêm do servidor.
    if (!this.modoCaso()) return this.itens();
    const lista = this.filtros().alertas
      ? this.filtradosComRisco().filter((i) => i.alertas > 0)
      : [...this.filtradosComRisco()];
    return lista.sort((a, b) => {
      const x = this.coluna(a, this.ordem()),
        y = this.coluna(b, this.ordem());
      return (
        this.direcao() *
        (typeof x === 'number' && typeof y === 'number'
          ? x - y
          : String(x).localeCompare(String(y), 'pt-BR', { numeric: true }))
      );
    });
  });
  /** No acervo, sem filtro o servidor conta pelo checkpoint da coleta; o resumo (mesmos filtros) traz a contagem exata. */
  totalResultados = computed(() => this.modoCaso() ? this.ordenados().length : this.totais()?.contratos ?? this.resultado()?.total ?? 0);
  paginas = computed(() => Math.max(1, Math.ceil(this.totalResultados() / this.porPagina())));
  paginaAtual = computed(() => Math.min(this.pagina(), this.paginas()));
  visiveis = computed(() => {
    if (!this.modoCaso()) return this.itens();
    const n = this.porPagina(), p = this.paginaAtual();
    return this.ordenados().slice((p - 1) * n, p * n);
  });
  intervalo = computed(() => {
    const total = this.totalResultados(), n = this.porPagina(), p = this.paginaAtual();
    return { de: total ? (p - 1) * n + 1 : 0, ate: Math.min(total, p * n), total };
  });
  /** Números de página com reticências: 1 … 4 5 6 … 20. */
  numerosPagina = computed(() => {
    const total = this.paginas(), atual = this.paginaAtual();
    const nums = new Set([1, total, atual - 1, atual, atual + 1].filter((n) => n >= 1 && n <= total));
    const ordenados = [...nums].sort((a, b) => a - b);
    const saida: (number | null)[] = [];
    ordenados.forEach((n, k) => {
      if (k && n - ordenados[k - 1] > 1) saida.push(null);
      saida.push(n);
    });
    return saida;
  });
  irPara(p: number) {
    this.pagina.set(Math.max(1, Math.min(p, this.paginas())));
  }
  mudarPorPagina(valor: string) {
    this.porPagina.set(Number(valor) || 25);
    this.pagina.set(1);
  }
  ativos = computed(() =>
    this.campos
      .filter((c) => this.filtros()[c.id])
      .map((c) => {
        const v = this.filtros()[c.id];
        return {
          id: c.id,
          nome: c.nome,
          valor: c.id === 'municipio' ? this.nomeMunicipio(v)
            : c.id === 'uf' ? v + ' · ' + this.nomeUf(v)
            : c.id === 'min' || c.id === 'max' ? moeda.format(Number(v))
            : c.id === 'inicio' || c.id === 'fim' ? dataPublica(v)
            : c.id === 'risco' ? nomeNivel(v)
            : c.id === 'alertas' ? 'com indícios'
            : c.id === 'fornecedor' || c.id === 'orgao' ? this.nomeEntidade(v)
            : v,
        };
      }),
  );
  /** Nome conhecido (do resumo ou da página) para um CNPJ usado como filtro. */
  private nomeEntidade(v: string) {
    if (!/^\d{8,}$/.test(v)) return v;
    const f = this.resumo()?.fornecedores?.find((x) => x.documento === v);
    const i = this.itens().find((x) => x.r.fornecedor === v || x.r.orgao === v);
    const nome = f?.nome || (i ? (i.r.fornecedor === v ? i.r.nome : i.r.nomeOrgao) : '');
    return (nome ? nome + ' · ' : '') + documentoFormatado(v);
  }
  filtrar(k: Filtro, v: string) {
    this.filtros.update((f) => ({ ...f, [k]: v }));
    this.pagina.set(1);
  }
  removerFiltro(k: Filtro) {
    this.filtrar(k, '');
    if (k === 'municipio') this.textoMunicipio.set('');
  }
  parametrosAcervo = computed(() => Object.fromEntries(
    Object.entries(this.filtros()).filter(([, valor]) => valor.trim()),
  ));
  limparFiltros() {
    this.filtros.set({ ...inicial });
    this.textoMunicipio.set('');
    this.pagina.set(1);
  }
  /** Aplica um filtro vindo de um gráfico; escolher de novo o mesmo valor o remove. */
  filtrarPorGrafico(k: Filtro, v: string, aba?: Aba) {
    this.filtrar(k, this.filtros()[k] === v ? '' : v);
    if (k === 'uf' && this.filtros().uf) this.escolherUf(v);
    if (aba) this.irParaAba(aba);
  }
  escolherNaRede(e: EscolhaRede) {
    this.filtrar(e.campo, e.valor);
    this.irParaAba('contratos');
  }
  irParaAba(aba: Aba) {
    this.aba.set(aba);
  }
  teclaAbas(evento: KeyboardEvent) {
    const i = ABAS.findIndex((a) => a.id === this.aba());
    const destino = evento.key === 'ArrowRight' ? (i + 1) % ABAS.length
      : evento.key === 'ArrowLeft' ? (i - 1 + ABAS.length) % ABAS.length
      : evento.key === 'Home' ? 0 : evento.key === 'End' ? ABAS.length - 1 : -1;
    if (destino < 0) return;
    evento.preventDefault();
    this.aba.set(ABAS[destino].id);
    setTimeout(() => document.getElementById('aba-' + ABAS[destino].id)?.focus());
  }
  ordenar(c: DefColuna) {
    if (!c.ordem) return;
    this.direcao.set(this.ordem() === c.ordem ? -this.direcao() : c.num || c.id === 'risco' ? -1 : 1);
    this.ordem.set(c.ordem);
    this.pagina.set(1);
  }
  ariaOrdem(c: DefColuna) {
    return !c.ordem ? null : this.ordem() === c.ordem ? (this.direcao() === 1 ? 'ascending' : 'descending') : 'none';
  }
  abrir(i: Item) {
    void this.router.navigate(i.ficha.rota, { queryParams: { caso: i.caso.id || null } });
  }

  // ---- Menus (exportar, colunas e ações da linha) ----
  abrirMenuContrato(evento: MouseEvent, i: Item) {
    evento.stopPropagation();
    const chave = this.chave(i);
    if (this.menuContrato()?.chave === chave) {
      this.menuContrato.set(null);
      return;
    }
    const caixa = (evento.currentTarget as HTMLElement).getBoundingClientRect();
    const largura = 232, altura = 260;
    this.menuContrato.set({
      chave,
      x: Math.max(8, Math.min(window.innerWidth - largura - 8, caixa.right - largura)),
      y: caixa.bottom + altura > window.innerHeight ? Math.max(8, caixa.top - altura) : caixa.bottom + 4,
    });
    this.menuExportar.set(false);
    this.menuColunas.set(false);
    setTimeout(() => document.querySelector<HTMLElement>('#menu-contrato [role=menuitem]')?.focus());
  }
  itemDoMenu = computed(() => {
    const chave = this.menuContrato()?.chave;
    return chave ? this.visiveis().find((i) => this.chave(i) === chave) ?? null : null;
  });
  teclaMenu(evento: KeyboardEvent) {
    const itens = [...(evento.currentTarget as HTMLElement).querySelectorAll<HTMLElement>('[role=menuitem]')];
    const i = itens.indexOf(document.activeElement as HTMLElement);
    const destino = evento.key === 'ArrowDown' ? (i + 1) % itens.length
      : evento.key === 'ArrowUp' ? (i - 1 + itens.length) % itens.length
      : evento.key === 'Home' ? 0 : evento.key === 'End' ? itens.length - 1 : -1;
    if (destino < 0) return;
    evento.preventDefault();
    itens[destino]?.focus();
  }
  alternarMenu(menu: 'exportar' | 'colunas', evento: Event) {
    evento.stopPropagation();
    const sinal = menu === 'exportar' ? this.menuExportar : this.menuColunas;
    const aberto = !sinal();
    this.fecharMenus();
    sinal.set(aberto);
  }
  fecharMenus(evento?: Event) {
    const alvo = evento?.target as HTMLElement | undefined;
    if (alvo?.closest('[data-menu]')) return;
    this.menuContrato.set(null);
    this.menuExportar.set(false);
    this.menuColunas.set(false);
  }
  filtrarEntidade(campo: 'orgao' | 'fornecedor', valor?: string) {
    if (!valor) return;
    this.filtrar(campo, valor);
    this.menuContrato.set(null);
    this.fecharDrawer();
    this.irParaAba('contratos');
  }
  async copiar(texto: string, descricao: string) {
    this.menuContrato.set(null);
    try {
      await navigator.clipboard.writeText(texto);
      this.avisar(descricao + ' copiado.');
    } catch {
      this.avisar('Não foi possível copiar: o navegador bloqueou a área de transferência.');
    }
  }
  private avisar(texto: string) {
    this.aviso.set(texto);
    setTimeout(() => this.aviso() === texto && this.aviso.set(''), 4000);
  }

  // ---- Exportação ----
  /** Exporta todos os contratos filtrados (não só a página) em CSV compatível com Excel pt-BR. */
  async exportarCSV() {
    this.menuExportar.set(false);
    let lista = this.ordenados();
    if (!this.modoCaso()) {
      try {
        const r = await firstValueFrom(this.dados.contratos(this.parametrosServidor(1, 5000)));
        lista = r.itens.map((x) => this.itemNacional(x));
        if (r.total > lista.length)
          alert('O arquivo traz os primeiros ' + lista.length.toLocaleString('pt-BR') + ' de ' +
            r.total.toLocaleString('pt-BR') + ' contratos do recorte. Refine os filtros para exportar o restante.');
      } catch {
        alert('Não foi possível exportar: o serviço de contratos não respondeu.');
        return;
      }
    }
    this.baixarContratos(lista, 'contratos-vigiasus');
  }
  exportarSelecionados() {
    this.menuExportar.set(false);
    this.baixarContratos([...this.selecao().values()], 'contratos-selecionados-vigiasus');
  }
  /** Agregados do recorte (o que os gráficos mostram) em CSV. */
  exportarResumo() {
    this.menuExportar.set(false);
    const r = this.resumo();
    if (!r?.totais) return;
    const t = r.totais;
    const linhas: (string | number)[][] = [
      ['Seção', 'Item', 'Contratos', 'Valor (R$)'],
      ['Totais', 'Contratos no recorte', t.contratos, t.valor.toFixed(2)],
      ['Totais', 'Valor inicial', '', t.valorInicial.toFixed(2)],
      ['Totais', 'Acréscimo sobre o valor inicial', '', t.acrescimo.toFixed(2)],
      ['Totais', 'Contratos com indícios', t.comAlertas, ''],
      ['Totais', 'Indícios distintos', t.indicios, ''],
      ['Totais', 'Contratos com risco elevado ou maior', t.riscoElevado, ''],
      ['Totais', 'Valores implausíveis (fora das somas)', t.valoresSuspeitos, ''],
      ...(r.porMes ?? []).map((m) => ['Por mês', m.mes, m.contratos, m.valor.toFixed(2)]),
      ...(r.porModalidade ?? []).map((m) => ['Por modalidade', m.nome, m.contratos, m.valor.toFixed(2)]),
      ...(r.porInstrumento ?? []).map((m) => ['Por instrumento', m.nome, m.contratos, m.valor.toFixed(2)]),
      ...(r.porUf ?? []).map((m) => ['Por UF', m.uf, m.contratos, m.valor.toFixed(2)]),
      ...(r.fornecedores ?? []).map((f) => ['Principais fornecedores', f.nome + ' (' + documentoFormatado(f.documento) + ')', f.contratos, f.valor.toFixed(2)]),
      ...(r.risco ?? []).map((n) => ['Por nível de risco', nomeNivel(n.nivel), n.contratos, '']),
      ...(r.indicios ?? []).map((c) => ['Indícios por tipo', nomeTipoAlerta(c.tipo), c.contratos, '']),
    ];
    const filtros = this.ativos().map((a) => a.nome + ': ' + a.valor).join(' · ') || 'sem filtros';
    this.baixarCSV([['Recorte', filtros, '', ''], ...linhas].map((l) => l.map((v) => String(v).replace('.', ','))), 'resumo-contratos-vigiasus');
  }
  private baixarContratos(lista: Item[], nome: string) {
    const cabecalho = ['Número', 'Identificador', 'Objeto', 'Órgão', 'CNPJ do órgão', 'Fornecedor',
      'CNPJ/CPF do fornecedor', 'Valor (R$)', 'Valor inicial (R$)', 'Publicação', 'Início da vigência', 'Fim da vigência',
      'Modalidade', 'Instrumento', 'Município', 'UF', 'Alertas vinculados', 'Risco', 'Pontuação de risco', 'Fonte',
      'Link oficial'];
    const reais = (v?: string | null) => (numeroOuNulo(v) != null ? Number(v).toFixed(2).replace('.', ',') : '');
    const linhas = lista.map((i) => [
      i.ficha.numero, i.ficha.id, i.ficha.objeto, i.r.nomeOrgao, documentoFormatado(i.r.orgao),
      i.r.nome, documentoFormatado(i.r.fornecedor), reais(i.r.valor), reais(i.valorInicial),
      i.r.data ? dataPublica(i.r.data) : '', i.r.inicioVigencia ? dataPublica(i.r.inicioVigencia) : '',
      i.r.fimVigencia ? dataPublica(i.r.fimVigencia) : '', i.r.modalidade, i.r.situacao,
      i.r.municipio ? this.porCodigo().get(String(i.r.municipio))?.nome || i.r.municipio : '', i.r.uf,
      i.alertas, nomeNivel(i.risco.nivel), i.risco.pontuacao, i.r.fonte, i.ficha.url,
    ]);
    this.baixarCSV([cabecalho, ...linhas], nome);
  }
  private baixarCSV(linhas: unknown[][], nome: string) {
    const celula = (v: unknown) => {
      const t = String(v ?? '');
      return /[";\n\r]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t;
    };
    const csv = '﻿' + linhas.map((l) => l.map(celula).join(';')).join('\r\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = nome + '-' + new Date().toISOString().slice(0, 10) + '.csv';
    a.click();
    setTimeout(() => URL.revokeObjectURL(url));
  }

  // ---- Formatação para o template ----
  dataTabela(d?: string) {
    return d && /^\d{4}-\d{2}-\d{2}/.test(d) ? dataPublica(d) : '—';
  }
  valorTabela(i: Item) {
    const v = numeroOuNulo(i.r.valor);
    return v != null ? moeda.format(v) : '—';
  }
  valorInicialTabela(i: Item) {
    const v = numeroOuNulo(i.valorInicial);
    return v != null ? moeda.format(v) : '—';
  }
  documento = documentoFormatado;
  codigoIbge(valor: string) {
    return /^\d{7}$/.test(valor);
  }
  tipoDocumento(id?: string) {
    return (id || '').replace(/\D/g, '').length === 11 ? 'CPF' : 'CNPJ';
  }
  data = dataPublica;
  objeto = objetoLegivel;
  moedaCompacta = moedaCompacta;
  moedaCompleta = moedaCompleta;
  numero = numero;
  nomeNivel = nomeNivel;
  nomeTipoAlerta = nomeTipoAlerta;
  nivelCritico = nivelCritico;
  pct = porcentagem;
}

// Mantém o tipo exportado para quem importava Evidencia/Registro daqui.
export type { Evidencia, Registro };
