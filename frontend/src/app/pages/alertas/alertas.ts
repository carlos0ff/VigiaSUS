import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, Subscription, debounceTime, distinctUntilChanged, switchMap, of } from 'rxjs';
import {
  Alerta,
  AlertaService,
  Classificacao,
  Contagem,
  DetalheAlerta,
  FiltrosAlerta,
  PaginaAlertas,
  RegraAlerta,
  ResumoAlertas,
  SeveridadeAlerta,
  SituacaoAlerta,
} from '../../services/alerta.service';
import { Localidade } from '../../models';

/** Opção de filtro exibida como chip. */
interface Opcao<T> {
  value: T | '';
  label: string;
}

/** Filtros da tela. O município guarda o registro do IBGE, não só o nome. */
interface Filtros {
  uf: string;
  municipio: Localidade | null;
  regra: string;
  periodo: string;
  situacao: SituacaoAlerta | '';
  severidade: SeveridadeAlerta | '';
}

const FILTROS_PADRAO: Filtros = {
  uf: '', municipio: null, regra: '', periodo: '', situacao: 'ABERTO', severidade: '',
};

/** Cor de cada classificação de confiabilidade. */
const COR_CLASSIFICACAO: Record<Classificacao, string> = {
  OFICIAL: '#60a5fa',
  INTEGRADO: '#a78bfa',
  EM_VALIDACAO: '#facc15',
  DEMONSTRATIVO: '#a8a29e',
};

/**
 * Monitoramento: sinais gerados pelas regras, com recorte territorial.
 *
 * Os filtros têm dois estados. O rascunho é o que está nos campos; o aplicado
 * é o que foi enviado ao servidor e está refletido na lista, nos indicadores e
 * no endereço da página. Só "Aplicar filtros" passa de um para o outro, de
 * modo que os números na tela sempre correspondem a um recorte inteiro, nunca
 * a um filtro pela metade.
 *
 * Estado e município são identificados pela sigla e pelo código do IBGE — o
 * nome serve só para exibir. Isso evita confundir municípios homônimos, como
 * os vários "Bom Jesus".
 *
 * Todo sinal é uma hipótese para investigação. A tela mostra de onde veio o
 * dado e em que estágio de validação ele está, e nunca o apresenta como
 * irregularidade comprovada.
 */
@Component({
  selector: 'app-alertas',
  imports: [FormsModule, RouterLink],
  templateUrl: './alertas.html',
})
export class AlertasComponent implements OnInit, OnDestroy {
  private service = inject(AlertaService);
  private http = inject(HttpClient);

  /** Cobertura do monitoramento: municípios com dados importados e com alertas, sobre o total do IBGE. */
  cobertura = signal<{ municipiosTotal: number; municipiosColetados: number; municipiosComAlertas: number;
    ufsComColeta: number; ufsTotal: number; criterio: string } | null>(null);
  /** Situação do município filtrado: distingue "sem coleta" de "coletado sem alertas". */
  situacaoMunicipio = signal<{ codigo: number; nome: string; uf: string;
    situacao: 'sem-coleta' | 'sem-alertas' | 'com-alertas'; alertas: number } | null>(null);
  private router = inject(Router);
  private route = inject(ActivatedRoute);

  resumo = signal<ResumoAlertas | null>(null);
  pagina = signal<PaginaAlertas | null>(null);
  regras = signal<RegraAlerta[]>([]);
  ufs = signal<Localidade[]>([]);

  carregando = signal(true);
  backendOffline = signal(false);
  /** Explicação do servidor quando um filtro territorial é recusado. */
  erroFiltro = signal<string | null>(null);
  avaliando = signal(false);
  mensagemAvaliacao = signal<string | null>(null);

  /** O que está nos campos, ainda não enviado. */
  rascunho = signal<Filtros>({ ...FILTROS_PADRAO });
  /** O recorte em vigor: lista, indicadores e endereço refletem este. */
  aplicado = signal<Filtros>({ ...FILTROS_PADRAO });
  paginaAtual = signal(0);

  // Campo de município
  textoMunicipio = signal('');
  sugestoes = signal<Localidade[]>([]);
  municipiosDaUf = signal<Localidade[]>([]);
  campoMunicipioAberto = signal(false);
  private buscas = new Subject<string>();
  private assinaturaBusca?: Subscription;

  /** Sinal aberto no painel de detalhe. */
  detalhe = signal<DetalheAlerta | null>(null);
  carregandoDetalhe = signal(false);
  observacao = signal('');
  salvando = signal<number | null>(null);

  situacoes: Opcao<SituacaoAlerta>[] = [
    { value: 'ABERTO', label: 'Abertos' },
    { value: 'EM_ANALISE', label: 'Em análise' },
    { value: 'CONFIRMADO', label: 'Confirmados' },
    { value: 'DESCARTADO', label: 'Descartados' },
    { value: '', label: 'Todos' },
  ];

  severidades: Opcao<SeveridadeAlerta>[] = [
    { value: '', label: 'Todas' },
    { value: 'ALTA', label: 'Alta' },
    { value: 'MEDIA', label: 'Média' },
    { value: 'BAIXA', label: 'Baixa' },
  ];

  desfechos: { situacao: SituacaoAlerta; label: string }[] = [
    { situacao: 'EM_ANALISE', label: 'Em análise' },
    { situacao: 'CONFIRMADO', label: 'Confirmar' },
    { situacao: 'DESCARTADO', label: 'Descartar' },
  ];

  alertas = computed(() => this.pagina()?.alertas ?? []);
  percentualDependencia(a: Alerta): number | null {
    if (!/transferências do sus recebidas da união/i.test(a.titulo)) return null;
    const correspondencia = a.titulo.match(/([\d.,]+)\s*%/);
    return correspondencia ? Number(correspondencia[1].replace(',', '.')) : null;
  }
  faixaDependencia(valor: number): string {
    return valor >= 180 ? 'Altíssimo' : valor >= 130 ? 'Crítico' : 'Alto';
  }
  corDependencia(valor: number): string {
    return valor >= 180 ? '#f87171' : valor >= 130 ? '#fb923c' : '#fbbf24';
  }
  totalPaginas = computed(() => this.pagina()?.totalPaginas ?? 0);

  /** Períodos conhecidos, para o seletor. Vêm do resumo sem recorte de período. */
  periodos = signal<string[]>([]);

  /** Opções do campo de município: a busca digitada ou, sem texto, os municípios da UF escolhida. */
  opcoesMunicipio = computed<Localidade[]>(() =>
    this.textoMunicipio().trim().length >= 2 ? this.sugestoes() : this.municipiosDaUf());

  /** Se os campos diferem do recorte em vigor (há algo a aplicar). */
  haPendencia = computed(() => chave(this.rascunho()) !== chave(this.aplicado()));

  /** Se o recorte em vigor é diferente do padrão (há algo a limpar). */
  haFiltro = computed(() => chave(this.aplicado()) !== chave(FILTROS_PADRAO));

  ngOnInit(): void {
    this.http.get<NonNullable<ReturnType<typeof this.cobertura>>>('/api/monitoramento/cobertura')
      .subscribe({ next: c => this.cobertura.set(c), error: () => this.cobertura.set(null) });
    this.service.regras().subscribe(regras => this.regras.set(regras));
    this.service.ufs().subscribe(ufs => this.ufs.set(ufs));

    this.assinaturaBusca = this.buscas
      .pipe(
        debounceTime(250),
        distinctUntilChanged(),
        switchMap(termo => (termo.length >= 2
          ? this.service.buscarMunicipios(termo, this.rascunho().uf || undefined)
          : of([]))),
      )
      .subscribe(municipios => this.sugestoes.set(municipios));

    this.restaurarDoEndereco();
  }

  ngOnDestroy(): void {
    this.assinaturaBusca?.unsubscribe();
  }

  // ─── Filtros ──────────────────────────────────────────────────────────────

  /** Lê os filtros do endereço, para que um link ou o botão voltar reabram o mesmo recorte. */
  private restaurarDoEndereco(): void {
    const q = this.route.snapshot.queryParamMap;
    const filtros: Filtros = {
      uf: (q.get('uf') ?? '').toUpperCase(),
      municipio: null,
      regra: q.get('regra') ?? '',
      periodo: q.get('periodo') ?? '',
      situacao: q.has('situacao') ? (q.get('situacao') as SituacaoAlerta | '') : 'ABERTO',
      severidade: (q.get('severidade') ?? '') as SeveridadeAlerta | '',
    };
    this.paginaAtual.set(Math.max(0, Number(q.get('pagina') ?? 0) || 0));

    const codigo = q.get('municipio');
    if (codigo && /^\d{7}$/.test(codigo)) {
      // O endereço guarda só o código IBGE; o nome vem da base territorial.
      this.service.buscarMunicipios(codigo).subscribe(encontrados => {
        const municipio = encontrados.find(m => String(m.codigoIbge) === codigo) ?? null;
        this.iniciarCom({ ...filtros, municipio, uf: municipio?.siglaUf ?? filtros.uf });
      });
    } else {
      this.iniciarCom(filtros);
    }
  }

  private iniciarCom(filtros: Filtros): void {
    this.rascunho.set({ ...filtros });
    this.aplicado.set({ ...filtros });
    this.textoMunicipio.set(filtros.municipio ? rotuloMunicipio(filtros.municipio) : '');
    if (filtros.uf) this.carregarMunicipiosDaUf(filtros.uf);
    this.carregar();
  }

  /** Muda um campo do rascunho. Nada é consultado até "Aplicar filtros". */
  alterar<K extends keyof Filtros>(campo: K, valor: Filtros[K]): void {
    this.rascunho.update(r => ({ ...r, [campo]: valor }));
  }

  /** Troca de estado: carrega os municípios dele e descarta um município de outro estado. */
  escolherUf(sigla: string): void {
    const atual = this.rascunho().municipio;
    const manter = atual && atual.siglaUf === sigla ? atual : null;
    this.rascunho.update(r => ({ ...r, uf: sigla, municipio: manter }));
    if (!manter) this.textoMunicipio.set('');
    this.sugestoes.set([]);
    if (sigla) this.carregarMunicipiosDaUf(sigla);
    else this.municipiosDaUf.set([]);
  }

  private carregarMunicipiosDaUf(sigla: string): void {
    this.service.municipiosDaUf(sigla).subscribe(lista => {
      // Ignora a resposta se o estado já foi trocado enquanto ela vinha.
      if (this.rascunho().uf === sigla) this.municipiosDaUf.set(lista);
    });
  }

  /** Texto digitado no campo de município: desfaz a escolha anterior e dispara a busca. */
  digitarMunicipio(texto: string): void {
    this.textoMunicipio.set(texto);
    this.campoMunicipioAberto.set(true);
    if (this.rascunho().municipio) this.alterar('municipio', null);
    this.buscas.next(texto.trim());
  }

  /** Escolhe um município e preenche o estado dele automaticamente. */
  escolherMunicipio(municipio: Localidade): void {
    const sigla = municipio.siglaUf ?? '';
    const mudouUf = sigla !== this.rascunho().uf;
    this.rascunho.update(r => ({ ...r, municipio, uf: sigla }));
    this.textoMunicipio.set(rotuloMunicipio(municipio));
    this.campoMunicipioAberto.set(false);
    this.sugestoes.set([]);
    if (mudouUf && sigla) this.carregarMunicipiosDaUf(sigla);
  }

  fecharCampoMunicipio(): void {
    // Pequeno atraso: o clique numa sugestão acontece depois do blur do campo.
    setTimeout(() => {
      this.campoMunicipioAberto.set(false);
      // Texto solto, sem município escolhido, não é filtro: volta ao que está em vigor no rascunho.
      const escolhido = this.rascunho().municipio;
      this.textoMunicipio.set(escolhido ? rotuloMunicipio(escolhido) : '');
    }, 150);
  }

  /** Envia o rascunho ao servidor, reinicia a paginação e grava o recorte no endereço. */
  aplicarFiltros(): void {
    this.aplicado.set({ ...this.rascunho() });
    this.paginaAtual.set(0);
    this.detalhe.set(null);
    this.gravarNoEndereco();
    this.carregar();
  }

  limparFiltros(): void {
    this.rascunho.set({ ...FILTROS_PADRAO });
    this.textoMunicipio.set('');
    this.sugestoes.set([]);
    this.municipiosDaUf.set([]);
    this.aplicarFiltros();
  }

  /** Atalho dos quadros de distribuição: aplica na hora o grupo clicado. */
  filtrarPor(campo: 'uf' | 'regra' | 'periodo', valor: string): void {
    if (campo === 'uf') this.escolherUf(valor);
    else this.alterar(campo, valor);
    this.aplicarFiltros();
  }

  /** Atalho do quadro "por município": o código IBGE identifica o município sem ambiguidade. */
  filtrarPorMunicipio(grupo: Contagem): void {
    this.service.buscarMunicipios(grupo.codigo).subscribe(encontrados => {
      const municipio = encontrados.find(m => String(m.codigoIbge) === grupo.codigo);
      if (!municipio) return;
      this.escolherMunicipio(municipio);
      this.aplicarFiltros();
    });
  }

  private gravarNoEndereco(): void {
    const f = this.aplicado();
    this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {
        uf: f.uf || null,
        municipio: f.municipio?.codigoIbge ?? null,
        regra: f.regra || null,
        periodo: f.periodo || null,
        // "Abertos" é o padrão e não precisa ir ao endereço; "Todos" precisa.
        situacao: f.situacao === 'ABERTO' ? null : f.situacao,
        severidade: f.severidade || null,
        pagina: this.paginaAtual() || null,
      },
      replaceUrl: true,
    });
  }

  private filtrosDaConsulta(): FiltrosAlerta {
    const f = this.aplicado();
    return {
      uf: f.uf || undefined,
      municipio: f.municipio?.codigoIbge,
      regra: f.regra || undefined,
      periodo: f.periodo || undefined,
      situacao: f.situacao || undefined,
      severidade: f.severidade || undefined,
    };
  }

  // ─── Dados ────────────────────────────────────────────────────────────────

  /** Recarrega indicadores e lista com o recorte em vigor. Os dois usam os mesmos filtros. */
  carregar(): void {
    const municipio = this.aplicado().municipio;
    this.situacaoMunicipio.set(null);
    if (municipio) {
      this.http.get<NonNullable<ReturnType<typeof this.situacaoMunicipio>>>(
        '/api/monitoramento/cobertura/municipios/' + municipio.codigoIbge)
        .subscribe({ next: m => this.situacaoMunicipio.set(m), error: () => this.situacaoMunicipio.set(null) });
    }
    this.carregando.set(true);
    this.erroFiltro.set(null);
    const filtros = this.filtrosDaConsulta();

    this.service.resumo(filtros).subscribe({
      next: resumo => {
        this.resumo.set(resumo);
        this.backendOffline.set(false);
        // As opções de período não podem encolher para o período já escolhido.
        if (!filtros.periodo) this.periodos.set(resumo.porPeriodo.map(p => p.codigo));
        else if (!this.periodos().includes(filtros.periodo)) this.periodos.update(p => [filtros.periodo!, ...p]);
      },
      error: erro => {
        this.resumo.set(null);
        if (erro?.status === 400) {
          this.erroFiltro.set(erro.error?.message ?? 'O servidor recusou este filtro.');
          this.backendOffline.set(false);
        } else {
          this.backendOffline.set(true);
        }
      },
    });

    this.service
      .alertas({ ...filtros, pagina: this.paginaAtual(), tamanho: 20 })
      .subscribe(pagina => {
        this.pagina.set(pagina);
        this.carregando.set(false);
      });
  }

  irPara(pagina: number): void {
    if (pagina < 0 || pagina >= this.totalPaginas()) return;
    this.paginaAtual.set(pagina);
    this.detalhe.set(null);
    this.gravarNoEndereco();
    this.carregar();
  }

  /** Dispara a avaliação das regras e relata o resultado em linguagem direta. */
  avaliar(): void {
    this.avaliando.set(true);
    this.mensagemAvaliacao.set(null);

    this.service.avaliar().subscribe({
      next: resultado => {
        this.avaliando.set(false);
        this.mensagemAvaliacao.set(
          `${resultado.regrasAvaliadas} regras avaliadas sobre ${resultado.localidadesAvaliadas} localidades: ` +
            `${resultado.alertasNovos} sinais novos, ${resultado.alertasRepetidos} já registrados.`,
        );
        this.carregar();
      },
      error: () => {
        this.avaliando.set(false);
        this.mensagemAvaliacao.set('Não foi possível falar com o backend.');
      },
    });
  }

  // ─── Detalhe ──────────────────────────────────────────────────────────────

  /** Abre ou fecha o detalhe de um sinal, buscando as evidências que o geraram. */
  alternarDetalhe(alerta: Alerta): void {
    if (this.detalhe()?.alerta.id === alerta.id) {
      this.detalhe.set(null);
      return;
    }
    // Mostra já o que a lista tem; as evidências chegam em seguida.
    this.detalhe.set({ alerta, evidencias: [] });
    this.observacao.set(alerta.observacao ?? '');
    this.carregandoDetalhe.set(true);
    this.service.detalhe(alerta.id).subscribe(detalhe => {
      this.carregandoDetalhe.set(false);
      // Ignora a resposta se outro sinal foi aberto enquanto esta vinha.
      if (detalhe && this.detalhe()?.alerta.id === alerta.id) this.detalhe.set(detalhe);
    });
  }

  fecharDetalhe(): void {
    this.detalhe.set(null);
  }

  /** Registra o desfecho da investigação com a anotação digitada. */
  registrarDesfecho(alerta: Alerta, situacao: SituacaoAlerta): void {
    this.salvando.set(alerta.id);

    this.service.atualizarSituacao(alerta.id, situacao, this.observacao()).subscribe({
      next: () => {
        this.salvando.set(null);
        this.detalhe.set(null);
        this.carregar();
      },
      error: () => {
        this.salvando.set(null);
        this.mensagemAvaliacao.set('Não foi possível registrar o desfecho.');
      },
    });
  }

  // ─── Apresentação ─────────────────────────────────────────────────────────

  /** Quantidade de um grupo do resumo, ou zero. */
  quantidade(grupos: Contagem[] | undefined, codigo: string): number {
    return grupos?.find(g => g.codigo === codigo)?.quantidade ?? 0;
  }

  rotuloMunicipio = rotuloMunicipio;

  corSeveridade(severidade: SeveridadeAlerta): string {
    switch (severidade) {
      case 'ALTA':
        return '#f87171';
      case 'MEDIA':
        return '#facc15';
      default:
        return '#a8a29e';
    }
  }

  corSituacao(situacao: SituacaoAlerta): string {
    switch (situacao) {
      case 'CONFIRMADO':
        return '#60a5fa';
      case 'DESCARTADO':
        return '#a8a29e';
      case 'EM_ANALISE':
        return '#a78bfa';
      default:
        return '#facc15';
    }
  }

  corClassificacao(classificacao: string): string {
    return COR_CLASSIFICACAO[classificacao as Classificacao] ?? '#a8a29e';
  }

  /** Largura da barra de um grupo em relação ao maior da lista. */
  proporcao(grupo: Contagem, grupos: Contagem[]): number {
    const maior = Math.max(...grupos.map(g => g.quantidade), 1);
    return (grupo.quantidade / maior) * 100;
  }

  formatarVariacao(variacao: number | null): string {
    if (variacao === null || variacao === undefined) return '—';
    const sinal = variacao > 0 ? '+' : '';
    return `${sinal}${variacao.toLocaleString('pt-BR', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    })}%`;
  }

  formatarValor(valor: number | null): string {
    if (valor === null || valor === undefined) return '—';
    const casas = Math.abs(valor) < 100 ? 2 : 0;
    return valor.toLocaleString('pt-BR', {
      minimumFractionDigits: casas,
      maximumFractionDigits: casas,
    });
  }

  /** Valor de uma evidência na unidade dela; reais ganham o símbolo e duas casas. */
  formatarEvidencia(valor: number, unidade: string): string {
    if (unidade === 'Reais') {
      return valor.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });
    }
    return `${this.formatarValor(valor)} ${unidade}`;
  }

  formatarData(iso: string | null): string {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('pt-BR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  }
}

/** "Bom Jesus (PI)": o estado acompanha o nome para distinguir homônimos. */
function rotuloMunicipio(m: Localidade): string {
  return m.siglaUf ? `${m.nome} (${m.siglaUf})` : m.nome;
}

/** Texto único de um conjunto de filtros, para comparar rascunho, aplicado e padrão. */
function chave(f: Filtros): string {
  return [f.uf, f.municipio?.codigoIbge ?? '', f.regra, f.periodo, f.situacao, f.severidade].join('|');
}
