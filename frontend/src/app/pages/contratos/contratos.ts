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
import { HttpClient } from '@angular/common/http';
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
} from 'rxjs';
import {
  ContratoPublico,
  fichaContrato,
  moeda,
  objetoLegivel,
} from '../inteligencia/contrato-publico';
import { Alerta, dataPublica, Evidencia, Registro, Relatorio } from '../inteligencia/investigacao-dados';
import { LinkPesquisaCaso } from '../inteligencia/pesquisa-caso';
import { EventosPublicos } from '../inteligencia/eventos-publicos';
import { MapaService } from '../../services/mapa.service';

interface Item {
  r: Registro;
  caso: Relatorio;
  ficha: ReturnType<typeof fichaContrato>;
  alertas: number;
  grave: boolean;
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
  | 'alertas';
type Coluna = 'numero' | 'objeto' | 'fornecedor' | 'valor' | 'data' | 'modalidade' | 'alertas';
/** Um contrato da coleta nacional, já no formato de registro das investigações. */
interface ContratoNacional {
  registro: Registro;
  evidencia: Evidencia;
  alertas: Alerta[];
}
interface RespostaNacional {
  total: number;
  totalRecorte: number;
  comAlertas: number;
  valorTotal: string | null;
  pagina: number;
  tamanho: number;
  itens: ContratoNacional[];
}
export interface CoberturaUf {
  uf: string;
  total: number;
  coletados: number;
  comAlertas: number;
  erros: number;
  contratos: number;
  percentual: number;
}
export interface CoberturaNacional {
  municipiosTotal: number;
  municipiosColetados: number;
  municipiosComAlertas: number;
  ufsComColeta: number;
  ufsTotal: number;
  contratos: number;
  contratosSemMunicipio: number;
  periodo: { inicio: string; coletadoDe: string | null; coletadoAte: string | null; continuoDesde: string | null };
  dias: { total: number; ok: number; pendentes: number; coletando: number; erro: number };
  execucao: {
    estado: 'parado' | 'executando' | 'pausado' | 'cancelado' | 'concluido';
    prioridadeUf: string | null;
    diaAtual: string | null;
    progresso: number;
    ultimaAtividade: number | null;
    concluidoEm: number | null;
    proximaIncremental: number | null;
    ritmo: { diasRestantes: number; segundosPorDia: number } | null;
  };
  municipiosAtualizadosEm: number | null;
  porUf: CoberturaUf[];
  falhas: { dias: { dia: string; erro: string; tentativas: number }[]; municipios: { codigo: number; nome: string; uf: string; erro: string }[] };
}
export interface SituacaoMunicipio {
  codigo: number;
  nome: string;
  uf: string;
  situacao: 'sem-coleta' | 'sem-alertas' | 'com-alertas' | 'erro';
  contratos: number;
  alertas: Alerta[];
  ultimaColeta: number | null;
}
/** Ordenação das colunas da tabela no servidor. */
const ORDEM_SERVIDOR: Record<string, string> = {
  numero: 'numero', objeto: 'objeto', fornecedor: 'fornecedor', valor: 'valor', data: 'data',
  modalidade: 'modalidade', alertas: 'alertas',
};
const inicial: Record<Filtro, string> = {
  municipio: '',
  uf: '',
  busca: '',
  orgao: '',
  fornecedor: '',
  min: '',
  max: '',
  inicio: '',
  fim: '',
  modalidade: '',
  alertas: '',
};
export const UFS = [
  ['AC', 'Acre'], ['AL', 'Alagoas'], ['AP', 'Amapá'], ['AM', 'Amazonas'], ['BA', 'Bahia'],
  ['CE', 'Ceará'], ['DF', 'Distrito Federal'], ['ES', 'Espírito Santo'], ['GO', 'Goiás'],
  ['MA', 'Maranhão'], ['MT', 'Mato Grosso'], ['MS', 'Mato Grosso do Sul'], ['MG', 'Minas Gerais'],
  ['PA', 'Pará'], ['PB', 'Paraíba'], ['PR', 'Paraná'], ['PE', 'Pernambuco'], ['PI', 'Piauí'],
  ['RJ', 'Rio de Janeiro'], ['RN', 'Rio Grande do Norte'], ['RS', 'Rio Grande do Sul'],
  ['RO', 'Rondônia'], ['RR', 'Roraima'], ['SC', 'Santa Catarina'], ['SP', 'São Paulo'],
  ['SE', 'Sergipe'], ['TO', 'Tocantins'],
].map(([sigla, nome]) => ({ sigla, nome }));
const moedaCompacta = new Intl.NumberFormat('pt-BR', {
  style: 'currency',
  currency: 'BRL',
  notation: 'compact',
  maximumFractionDigits: 1,
});
const dataHora = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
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
/** CNPJ 00.000.000/0000-00 ou CPF 000.000.000-00; outros identificadores ficam como vieram. */
export function documentoFormatado(id?: string) {
  const d = (id || '').replace(/\D/g, '');
  if (d.length === 14) return d.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5');
  if (d.length === 11) return d.replace(/^(\d{3})(\d{3})(\d{3})(\d{2})$/, '$1.$2.$3-$4');
  return id || '';
}
@Component({
  selector: 'app-contratos',
  imports: [RouterLink, ContratoPublico, EventosPublicos, LinkPesquisaCaso],
  templateUrl: './contratos.html',
  styleUrls: ['../inteligencia/tema-investigacao.css', './contratos.css'],
  host: { '(document:keydown.escape)': 'fecharDrawer()' },
})
export class ContratosComponent {
  private http = inject(HttpClient);
  private destroyRef = inject(DestroyRef);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private botaoFechar = viewChild<ElementRef<HTMLButtonElement>>('botaoFechar');
  private origemFoco: HTMLElement | null = null;
  readonly ufs = UFS;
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
  private base = '/api/intelligence/public/cases';
  private nacional = '/api/intelligence/public/nacional';
  private recarregar = new Subject<void>();
  params = toSignal(this.route.paramMap, { initialValue: this.route.snapshot.paramMap });
  casoId = toSignal(this.route.queryParamMap.pipe(map((p) => p.get('caso'))), {
    initialValue: this.route.snapshot.queryParamMap.get('caso'),
  });
  estado = signal<'carregando' | 'pronto' | 'erro'>('carregando');
  relatorios = signal<Relatorio[]>([]);
  filtros = signal({ ...inicial });
  ordem = signal<Coluna>('data');
  direcao = signal(-1);
  pagina = signal(1);
  porPagina = signal(25);
  readonly opcoesPorPagina = [10, 25, 50, 100];
  compacta = signal(false);
  selecionado = signal<Item | null>(null);
  mostrarFiltros = signal(false);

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
    this.http.get<CoberturaNacional>(this.nacional + '/cobertura').subscribe({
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
      const c = await firstValueFrom(this.http.post<CoberturaNacional>(
        this.nacional + '/' + acao, acao === 'coletar' ? { uf: uf || null } : {},
        { headers: { 'X-Requested-With': 'VigiaSUS' } },
      ));
      this.coberturaNacional.set(c);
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
  dataHoraUnix(t?: number | null) {
    return t ? dataHora.format(new Date(t * 1000)) : '—';
  }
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
    };
  }
  /** Parâmetros da consulta ao servidor a partir dos filtros, da ordem e da página. */
  private parametrosServidor(pagina: number, tamanho: number): Record<string, string> {
    const f = this.filtros();
    const p: Record<string, string> = {
      pagina: String(pagina), tamanho: String(tamanho),
      ordem: ORDEM_SERVIDOR[this.ordem()] || 'data', direcao: this.direcao() === 1 ? 'asc' : 'desc',
    };
    for (const [k, v] of Object.entries(f)) if (v.trim()) p[k] = v.trim();
    return p;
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
      return this.http.get<Relatorio>(this.base + '/' + encodeURIComponent(caso)).pipe(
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
      return this.http.get<RespostaNacional>(this.nacional + '/contratos', { params: { controle, tamanho: '1' } }).pipe(
        map((r) => {
          this.detalheItem.set(r.itens[0] ? this.itemNacional(r.itens[0]) : null);
          return 'pronto' as const;
        }),
        catchError(() => of('erro' as const)),
      );
    }
    return this.http.get<RespostaNacional>(this.nacional + '/contratos', {
      params: this.parametrosServidor(this.pagina(), this.porPagina()),
    }).pipe(
      map((r) => {
        this.resultado.set(r);
        return 'pronto' as const;
      }),
      catchError(() => of('erro' as const)),
    );
  }

  // ---- Métricas ----
  cobertura = computed(() => {
    const c = this.coberturaNacional();
    return {
      municipios: c?.municipiosColetados ?? 0,
      total: c?.municipiosTotal ?? 0,
      ufs: c?.ufsComColeta ?? 0,
      comAlertas: c?.municipiosComAlertas ?? 0,
    };
  });
  valorTotal = computed(() => !this.modoCaso() && this.resultado()?.valorTotal != null
    ? Number(this.resultado()!.valorTotal)
    : this.ordenados().reduce((soma, i) => {
      const v = Number(i.r.valor);
      return Number.isFinite(v) && i.r.valor != null && i.r.valor !== '' ? soma + v : soma;
    }, 0),
  );
  /** Sem filtro no acervo nacional, somar milhões de contratos a cada página não compensa: mostra-se "—". */
  valorTotalTexto = computed(() =>
    !this.modoCaso() && this.resultado()?.valorTotal == null ? '—' : moedaCompacta.format(this.valorTotal()));
  valorTotalCompleto = computed(() => moeda.format(this.valorTotal()));
  ultimaSincronizacao = computed(() => {
    const t = this.modoCaso()
      ? Math.max(0, ...this.relatorios().map((r) => r.atualizadoEm || 0))
      : this.coberturaNacional()?.execucao.ultimaAtividade || 0;
    return t ? dataHora.format(new Date(t * 1000)) : '';
  });
  totalComAlertas = computed(() => this.modoCaso()
    ? this.itens().filter(i => i.alertas > 0).length
    : this.resultado()?.comAlertas ?? 0);
  alertasSelecionados = computed(() => {
    const item = this.selecionado();
    return item ? item.caso.alertas.filter(a => a.documentos.includes(item.r.id)) : [];
  });

  // ---- Drawer de detalhes ----
  selecionar(item: Item, evento?: Event) {
    this.origemFoco = (evento?.currentTarget as HTMLElement) || null;
    this.selecionado.set(item);
    setTimeout(() => this.botaoFechar()?.nativeElement.focus());
  }
  fecharDrawer() {
    if (!this.selecionado()) return;
    this.selecionado.set(null);
    this.origemFoco?.focus();
  }
  teclaLinha(evento: KeyboardEvent, item: Item) {
    if (evento.key === 'Enter' || evento.key === ' ') {
      evento.preventDefault();
      this.selecionar(item, evento);
    }
  }

  campos: { id: Filtro; nome: string; tipo: string }[] = [
    { id: 'busca', nome: 'Busca', tipo: 'search' },
    { id: 'municipio', nome: 'Município', tipo: 'search' },
    { id: 'uf', nome: 'UF', tipo: 'search' },
    { id: 'orgao', nome: 'Órgão', tipo: 'search' },
    { id: 'fornecedor', nome: 'Fornecedor ou CNPJ', tipo: 'search' },
    { id: 'min', nome: 'Valor mínimo (R$)', tipo: 'number' },
    { id: 'max', nome: 'Valor máximo (R$)', tipo: 'number' },
    { id: 'inicio', nome: 'Publicado de', tipo: 'date' },
    { id: 'fim', nome: 'Publicado até', tipo: 'date' },
    { id: 'modalidade', nome: 'Modalidade', tipo: 'search' },
  ];
  camposAvancados = this.campos.slice(3);
  colunas: { id: Coluna; nome: string }[] = [
    { id: 'numero', nome: 'Nº/Ano' },
    { id: 'objeto', nome: 'Objeto' },
    { id: 'fornecedor', nome: 'Fornecedor' },
    { id: 'valor', nome: 'Valor' },
    { id: 'data', nome: 'Publicação' },
    { id: 'modalidade', nome: 'Modalidade' },
    { id: 'alertas', nome: 'Alertas' },
  ];
  /** null = automático (oculta Modalidade quando a maioria não informa). */
  private colunasEscolhidas = signal<Set<Coluna> | null>(null);
  modalidadeMajoritariamenteVazia = computed(() => {
    const lista = this.itens();
    return lista.length > 0 && lista.filter((i) => !i.r.modalidade).length / lista.length > 0.5;
  });
  colunasVisiveis = computed(() => {
    const escolhidas = this.colunasEscolhidas();
    return escolhidas
      ? this.colunas.filter((c) => escolhidas.has(c.id))
      : this.colunas.filter((c) => c.id !== 'modalidade' || !this.modalidadeMajoritariamenteVazia());
  });
  visivel(c: Coluna) {
    return this.colunasVisiveis().some((v) => v.id === c);
  }
  alternarColuna(c: Coluna) {
    const atual = new Set(this.colunasVisiveis().map((v) => v.id));
    if (atual.has(c)) {
      if (atual.size > 1) atual.delete(c);
    } else atual.add(c);
    this.colunasEscolhidas.set(atual);
  }
  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((q) => {
      const filtros = { ...inicial };
      for (const chave of Object.keys(filtros) as Filtro[]) filtros[chave] = q.get(chave) || '';
      filtros.uf = filtros.uf.trim().toUpperCase();
      this.filtros.set(filtros);
      this.textoMunicipio.set(filtros.municipio);
      this.pagina.set(1);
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
          return this.carregar();
        }),
        takeUntilDestroyed(),
      )
      .subscribe((estado) => this.estado.set(estado));
    // Situação do município escolhido: sem coleta, coletado sem alertas ou com alertas.
    effect(() => {
      const codigo = this.filtros().municipio;
      if (!/^\d{7}$/.test(codigo) || this.casoId()) {
        this.situacaoMunicipio.set(null);
        return;
      }
      this.http.get<SituacaoMunicipio>(this.nacional + '/municipios/' + codigo)
        .pipe(catchError(() => of(null)))
        .subscribe((m) => this.situacaoMunicipio.set(m));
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
  itens = computed(() => this.modoCaso()
    ? this.itensCaso()
    : (this.resultado()?.itens || []).map((x) => this.itemNacional(x)));
  private itensCaso = computed(() => {
    const unicos = new Map<string, Item>();
    for (const caso of [...this.relatorios()].sort((a, b) => b.atualizadoEm - a.atualizadoEm)) {
      const contagem = new Map<string, number>();
      const graves = new Set<string>();
      for (const a of caso.alertas)
        for (const id of a.documentos) {
          contagem.set(id, (contagem.get(id) || 0) + 1);
          if (/alta|grave|cr[ií]tic/i.test((a.severidade || '') + ' ' + (a.confianca || ''))) graves.add(id);
        }
      for (const r of caso.registros) {
        if (r.tipo !== 'CONTRATO') continue;
        const ficha = fichaContrato(r),
          key = r.fonte + '|' + ficha.id;
        if (!unicos.has(key))
          unicos.set(key, { r, caso, ficha, alertas: contagem.get(r.id) || 0, grave: graves.has(r.id) });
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
  origemPNCP = computed(() => {
    const id = this.atual()?.r.licitacao;
    const m = id && /^([A-Z0-9]{14})-1-(\d+)\/(\d{4})$/i.exec(id);
    return m ? 'https://pncp.gov.br/app/editais/' + m[1] + '/' + m[3] + '/' + Number(m[2]) : null;
  });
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
  coluna(i: Item, c: Coluna): string | number {
    switch (c) {
      case 'numero':
        return i.ficha.numero;
      case 'objeto':
        return i.ficha.objeto;
      case 'fornecedor':
        return i.r.nome || i.r.fornecedor || '';
      case 'valor':
        return i.r.valor == null || i.r.valor === '' ? -1 : Number(i.r.valor);
      case 'data':
        return i.r.data || '';
      case 'modalidade':
        return i.r.modalidade || '';
      case 'alertas':
        return i.alertas;
    }
  }
  /** Contratos que passam por todos os filtros, exceto o de alertas (base das abas). */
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
        contem(r.modalidade || 'Não informada', f.modalidade)
      );
    });
  });
  contagemAbas = computed(() => {
    const r = this.resultado();
    if (!this.modoCaso()) return { todos: r?.totalRecorte ?? 0, alertas: r?.comAlertas ?? 0 };
    const lista = this.filtradosSemAlerta();
    return { todos: lista.length, alertas: lista.filter((i) => i.alertas > 0).length };
  });
  ordenados = computed(() => {
    // No acervo nacional, filtro, ordem e página já vêm do servidor.
    if (!this.modoCaso()) return this.itens();
    const lista = this.filtros().alertas
      ? this.filtradosSemAlerta().filter((i) => i.alertas > 0)
      : [...this.filtradosSemAlerta()];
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
  totalResultados = computed(() => this.modoCaso() ? this.ordenados().length : this.resultado()?.total ?? 0);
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
      .map((c) => ({
        id: c.id,
        nome: c.nome,
        valor: c.id === 'municipio' ? this.nomeMunicipio(this.filtros().municipio)
          : c.id === 'min' || c.id === 'max' ? moeda.format(Number(this.filtros()[c.id]))
          : c.id === 'inicio' || c.id === 'fim' ? dataPublica(this.filtros()[c.id])
          : this.filtros()[c.id],
      })),
  );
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
    this.filtros.set({ ...inicial, alertas: this.filtros().alertas });
    this.textoMunicipio.set('');
    this.pagina.set(1);
  }
  ordenar(k: Coluna) {
    this.direcao.set(this.ordem() === k ? -this.direcao() : 1);
    this.ordem.set(k);
    this.pagina.set(1);
  }
  abrir(i: Item) {
    void this.router.navigate(i.ficha.rota, { queryParams: { caso: i.caso.id || null } });
  }
  /** Exporta todos os contratos filtrados (não só a página) em CSV compatível com Excel pt-BR. */
  async exportarCSV() {
    let lista = this.ordenados();
    if (!this.modoCaso()) {
      try {
        const r = await firstValueFrom(this.http.get<RespostaNacional>(this.nacional + '/contratos',
          { params: this.parametrosServidor(1, 5000) }));
        lista = r.itens.map((x) => this.itemNacional(x));
        if (r.total > lista.length)
          alert('O arquivo traz os primeiros ' + lista.length.toLocaleString('pt-BR') + ' de ' +
            r.total.toLocaleString('pt-BR') + ' contratos do recorte. Refine os filtros para exportar o restante.');
      } catch {
        alert('Não foi possível exportar: o serviço de contratos não respondeu.');
        return;
      }
    }
    const celula = (v: unknown) => {
      const t = String(v ?? '');
      return /[";\n\r]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t;
    };
    const cabecalho = ['Número', 'Identificador', 'Objeto', 'Órgão', 'CNPJ do órgão', 'Fornecedor',
      'CNPJ/CPF do fornecedor', 'Valor (R$)', 'Publicação', 'Modalidade', 'Situação', 'Município', 'UF',
      'Alertas vinculados', 'Fonte', 'Link oficial'];
    const linhas = lista.map((i) => [
      i.ficha.numero, i.ficha.id, i.ficha.objeto, i.r.nomeOrgao, documentoFormatado(i.r.orgao),
      i.r.nome, documentoFormatado(i.r.fornecedor),
      i.r.valor && Number.isFinite(Number(i.r.valor)) ? Number(i.r.valor).toFixed(2).replace('.', ',') : '',
      i.r.data ? dataPublica(i.r.data) : '', i.r.modalidade, i.r.situacao,
      i.r.municipio ? this.porCodigo().get(String(i.r.municipio))?.nome || i.r.municipio : '', i.r.uf,
      i.alertas, i.r.fonte, i.ficha.url,
    ]);
    const csv = '﻿' + [cabecalho, ...linhas].map((l) => l.map(celula).join(';')).join('\r\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = 'contratos-vigiasus-' + new Date().toISOString().slice(0, 10) + '.csv';
    a.click();
    setTimeout(() => URL.revokeObjectURL(url));
  }
  dataTabela(d?: string) {
    return d && /^\d{4}-\d{2}-\d{2}/.test(d) ? dataPublica(d) : '—';
  }
  valorTabela(i: Item) {
    const v = Number(i.r.valor);
    return i.r.valor && Number.isFinite(v) ? moeda.format(v) : '—';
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
}
