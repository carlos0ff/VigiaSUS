import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { GrafoPublico, Relatorio } from './grafo-publico';
import { chamadaPesquisa, LinkPesquisaCaso, rotaInvestigacao, urlPesquisa } from './pesquisa-caso';
import { fichaContrato } from './contrato-publico';

interface Fonte {
  fonte: string;
  nome: string;
  filtros: string[];
}
interface Caso {
  id: string;
  objeto: string;
  versao: number;
}
interface Metricas {
  investigacoes: number;
  contratos: number;
  fornecedores: number;
  recursos: string | null;
  despesas: string | null;
  alertasFinanceiros: number;
  alertasSocietarios: number;
  territorial: Record<string, number>;
  evolucao: Record<string, string>;
  valoresQuestionaveis: { alerta: string; valor: string }[];
}
@Component({
  selector: 'app-inteligencia',
  standalone: true,
  imports: [FormsModule, GrafoPublico, RouterLink, LinkPesquisaCaso],
  templateUrl: './inteligencia.html',
  styleUrl: './inteligencia.css',
})
export class InteligenciaComponent implements OnInit {
  private http = inject(HttpClient);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  readonly vistaInvestigacao = this.route.snapshot.data['vista'] as 'grafo' | 'tempo' | undefined;
  private base = '/api/intelligence/public';
  sources = signal<Fonte[]>([]);
  cases = signal<Caso[]>([]);
  reports = signal<Relatorio[]>([]);
  metrics = signal<Metricas | null>(null);
  busy = signal(false);
  error = signal('');
  source = 'pncp';
  params: Record<string, string> = {};
  version = 1;
  filters: Record<string, string> = {};
  filterNames = [
    'municipio',
    'uf',
    'orgao',
    'inicio',
    'fim',
    'cpf',
    'cnpj',
    'contrato',
    'fornecedor',
    'programa',
  ];
  labels: Record<string, string> = {
    municipio: 'Município (código IBGE)',
    uf: 'UF',
    orgao: 'Órgão',
    cnpjOrgao: 'CNPJ do órgão',
    inicio: 'Data inicial',
    fim: 'Data final',
    cnpj: 'CNPJ',
    cpf: 'CPF',
    programa: 'Programa',
    contrato: 'Contrato',
    fornecedor: 'Fornecedor',
    competencia: 'Competência (AAAA-MM)',
    raiz: 'Raiz do CNPJ',
    parte: 'Partição (0–9)',
    arquivo: 'Arquivo (Empresas, Socios ou Estabelecimentos)',
    processo: 'Processo (20 dígitos)',
  };
  fields() {
    return this.sources().find((s) => s.fonte === this.source)?.filtros || [];
  }
  label(k: string) {
    return this.labels[k] || k.charAt(0).toUpperCase() + k.slice(1);
  }
  private get<T>(path: string, params?: HttpParams) {
    return firstValueFrom(this.http.get<T>(this.base + path, { params }));
  }
  async ngOnInit() {
    await this.run(async () => {
      if (this.vistaInvestigacao) {
        this.cases.set(await this.get<Caso[]>('/cases'));
      } else {
        this.sources.set(await this.get<Fonte[]>('/sources'));
        await this.refresh();
      }
      const id = this.route.snapshot.queryParamMap.get('caso') || this.cases()[0]?.id;
      if (id) this.show(await this.get<Relatorio>('/cases/' + encodeURIComponent(id)));
    });
  }
  async run(fn: () => Promise<void>) {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await fn();
    } catch (e) {
      this.error.set(
        e instanceof HttpErrorResponse
          ? e.error?.erro || 'Não foi possível consultar o serviço.'
          : 'Falha ao carregar os dados.',
      );
    } finally {
      this.busy.set(false);
    }
  }
  private async refresh() {
    this.cases.set(await this.get<Caso[]>('/cases'));
    await this.totals();
  }
  async totals() {
    let q = new HttpParams();
    for (const [k, v] of Object.entries(this.filters)) if (v.trim()) q = q.set(k, v.trim());
    this.metrics.set(await this.get<Metricas>('/dashboard', q));
  }
  async applyFilters() {
    await this.run(() => this.totals());
  }
  private show(r: Relatorio) {
    this.reports.set([r]);
    this.version = r.versao;
    if (this.vistaInvestigacao !== 'grafo' || this.route.snapshot.queryParamMap.get('caso') === r.id) return;
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { caso: r.id },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }
  async select(id: string) {
    if (!this.vistaInvestigacao) { await this.router.navigate([rotaInvestigacao], { queryParams: { caso: id } }); return; }
    await this.run(async () => this.show(await this.get<Relatorio>('/cases/' + id)));
  }
  async historical(id: string) {
    await this.run(async () =>
      this.show(await this.get<Relatorio>('/cases/' + id + '/versions/' + this.version)),
    );
  }
  async analyze() {
    await this.run(async () => {
      const r = await firstValueFrom(
        this.http.post<Relatorio>(
          this.base + '/analyze',
          { fonte: this.source, filtros: this.params },
          { headers: { 'X-Requested-With': 'VigiaSUS' } },
        ),
      );
      await this.router.navigate([rotaInvestigacao], { queryParams: { caso: r.id } });
    });
  }
  money(v: string | null) {
    return v === null
      ? 'Sem dado'
      : new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }).format(Number(v));
  }
  entries(o: Record<string, unknown>) {
    return Object.entries(o).map(([k, v]) => k + ' · ' + v);
  }
  temContratos(r: Relatorio) {
    return r.registros.some((item) => item.tipo === 'CONTRATO');
  }
  baixarContratos(r: Relatorio) {
    const contratos = r.registros.filter((item) => item.tipo === 'CONTRATO').map(fichaContrato);
    const fichas = contratos.map((c) =>
      [
        'Contrato ' + c.id,
        'O que foi contratado: ' + c.objeto,
        ...c.campos.map((campo) => campo.nome + ': ' + campo.texto),
        'Fonte: ' + c.fonte,
        c.url || '',
      ]
        .filter(Boolean)
        .join('\r\n'),
    );
    const conteudo = [
      r.objeto,
      'Versão ' + r.versao + ' · ' + contratos.length + ' contrato(s)',
      chamadaPesquisa + ' ' + urlPesquisa(r.id),
      ...fichas,
    ].join('\r\n\r\n');
    this.salvar(
      new Blob(['\uFEFF', conteudo], { type: 'text/plain;charset=utf-8' }),
      'contratos-' + r.id + '-v' + r.versao + '.txt',
    );
  }
  formato = 'txt';
  de = '';
  ate = '';
  profundidade = 'completo';
  exportar(r: Relatorio) {
    const registros = r.registros.filter(
      (item) =>
        (!this.de || (!!item.data && item.data >= this.de)) &&
        (!this.ate || (!!item.data && item.data <= this.ate)),
    );
    const ids = new Set(registros.map((item) => item.id));
    const resumo = {
      investigacao: r.objeto,
      versao: r.versao,
      inicio: this.de || null,
      fim: this.ate || null,
      registros: registros.length,
    };
    const detalhado = this.profundidade === 'completo';
    const nome = 'relatorio-' + r.id + '-v' + r.versao + '.' + this.formato;
    if (this.formato === 'json') {
      const dados =
        detalhado && !this.de && !this.ate
          ? r
          : detalhado
            ? {
                ...resumo,
                registros,
                vinculos: r.grafo.filter((v) => ids.has(v.registro)),
                alertas: r.alertas.filter((a) => a.documentos.some((id) => ids.has(id))),
              }
            : resumo;
      this.salvar(new Blob([JSON.stringify(dados, null, 2)], { type: 'application/json' }), nome);
    } else {
      const linhas = [
        r.objeto,
        'Versão ' + r.versao,
        'Período: ' + (this.de || 'início da consulta') + ' a ' + (this.ate || 'fim da consulta'),
        registros.length + ' registros',
        chamadaPesquisa + ' ' + urlPesquisa(r.id),
      ];
      if (detalhado)
        for (const item of registros) {
          linhas.push(
            '',
            item.tipo + ' · ' + item.registro,
            item.descricao || '',
            ...(item.tipo === 'CONTRATO'
              ? fichaContrato(item).campos.map((c) => c.nome + ': ' + c.texto)
              : [item.data || '', item.nome || '']),
            'Fonte: ' + item.fonte,
          );
        }
      this.salvar(
        new Blob(['\uFEFF', linhas.join('\r\n')], { type: 'text/plain;charset=utf-8' }),
        nome,
      );
    }
  }
  private salvar(arquivo: Blob, nome: string) {
    const url = URL.createObjectURL(arquivo);
    const a = document.createElement('a');
    a.href = url;
    a.download = nome;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}
