import {
  Component, ElementRef, viewChild, input,
  afterNextRender, signal, inject, OnInit,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin, of, switchMap } from 'rxjs';
import cytoscape from 'cytoscape';

import { CnesService } from '../../services/cnes.service';
import { BnafarService } from '../../services/bnafar.service';
import { ApiService } from '../../services/api.service';
import { CnesEstabelecimento, ufFromCode, tipoUnidade, BnafarItem, AlertaBackend, DespesaDto, TcuDto } from '../../models';

type Tab = 'grafo' | 'info' | 'investimentos' | 'desvios';

interface Connection { id: string; label: string; type: string; typeColor: string; rel: string; }
interface Transfer   { year: string; program: string; value: string; source: string; status?: 'normal' | 'suspeito' | 'desviado'; }
interface Alert      { id: string; severity: 'alto' | 'medio' | 'baixo'; title: string; detail: string; value?: string; }

/**
 * Estado inicial antes da resposta. Todo campo começa como "—": esta tela
 * nunca exibe um estabelecimento de demonstração no lugar do pesquisado.
 */
const ENTIDADE_VAZIA = {
  id: '', name: '—', type: '—', typeColor: 'var(--accent)',
  code: '—', cnpj: '—', city: '—', state: '—', region: '—',
  beds: '—', uf: '—', phones: '—', address: '—',
  sus: '—', teaching: '—', ehr: '—', urgency: '—',
};


@Component({
  selector: 'app-analysis',
  imports: [RouterLink],
  templateUrl: './analysis.html',
})
export class AnalysisComponent implements OnInit {
  id = input<string>('');

  private cnesService   = inject(CnesService);
  private bnafarService = inject(BnafarService);
  private apiService    = inject(ApiService);
  private cytoscapeContainer = viewChild<ElementRef<HTMLDivElement>>('cytoscapeContainer');
  private cy: cytoscape.Core | null = null;

  activeTab = signal<Tab>('grafo');
  loading   = signal(true);
  /** De onde vieram os dados exibidos; nunca há terceira opção simulada. */
  apiSource = signal<'backend' | 'datasus'>('backend');

  /** Mensagem quando nenhuma origem real respondeu; a tela não mostra nada no lugar. */
  erro = signal<string | null>(null);

  entity      = signal({ ...ENTIDADE_VAZIA });
  tcu         = signal<TcuDto | null>(null);
  connections: Connection[] = [];
  transfers:   Transfer[]   = [];
  alerts:      Alert[]      = [];

  readonly tabs: { value: Tab; label: string; alert?: boolean }[] = [
    { value: 'grafo',        label: 'Grafo' },
    { value: 'info',         label: 'Informações' },
    { value: 'investimentos',label: 'Repasses e estoque' },
    { value: 'desvios',      label: 'Sinais', alert: true },
  ];

  private graphElements: cytoscape.ElementDefinition[] = [];

  constructor() {
    afterNextRender(() => {
      if (this.activeTab() === 'grafo' && !this.loading()) {
        this.mountGraph();
      }
    });
  }

  ngOnInit(): void {
    const cnesCode = this.id() || '2078015';

    // Tenta o backend primeiro (dados reais + sinais detectados). Se ele não
    // responder, consulta o DATASUS direto. Se nenhum dos dois responder, a
    // tela mostra o erro — nunca um estabelecimento ou alerta de demonstração.
    this.apiService.getAnalise(cnesCode).pipe(
      switchMap(backendData => {
        if (backendData) {
          return of({ type: 'backend' as const, data: backendData });
        }
        return forkJoin({
          estabelecimento: this.cnesService.buscarEstabelecimento(cnesCode),
          estoque:         this.bnafarService.buscarEstoque(cnesCode),
        }).pipe(
          switchMap(({ estabelecimento, estoque }) =>
            of({ type: 'datasus' as const, estabelecimento, estoque })
          )
        );
      })
    ).subscribe(result => {
      if (result.type === 'backend') {
        this.buildFromApi(result.data.cnes, result.data.estoque, result.data.alertas, result.data.despesas, result.data.tcu);
        this.apiSource.set('backend');
      } else if (result.type === 'datasus' && result.estabelecimento) {
        this.buildFromApi(result.estabelecimento, result.estoque);
        this.apiSource.set('datasus');
      } else {
        this.erro.set(
          `Não foi possível obter o estabelecimento CNES ${cnesCode}: nem o backend do VigiaSUS ` +
          `nem a API do DATASUS responderam. Nada é exibido no lugar — esta tela não mostra dados simulados.`,
        );
      }
      this.loading.set(false);
      setTimeout(() => this.mountGraph(), 50);
    });
  }

  private buildFromApi(
    est: CnesEstabelecimento,
    estoque: BnafarItem[],
    backendAlertas?: AlertaBackend[],
    despesas?: DespesaDto[],
    tcuDto?: TcuDto,
  ): void {
    const uf     = ufFromCode(est.codigo_uf);
    const tipo   = tipoUnidade(est.codigo_tipo_unidade);
    const gestao = {
      E: 'Gestão Estadual', M: 'Gestão Municipal',
      D: 'Dupla Gestão',    S: 'Sem Gestão',
    }[est.tipo_gestao] ?? est.tipo_gestao;

    this.entity.set({
      id:      String(est.codigo_cnes),
      name:    est.nome_fantasia || est.nome_razao_social,
      type:    tipo, typeColor: '#60a5fa',
      code:    `CNES ${est.codigo_cnes}`,
      cnpj:    est.numero_cnpj
        ? est.numero_cnpj.replace(/(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})/, '$1.$2.$3/$4-$5')
        : '—',
      city:    String(est.codigo_municipio), state: uf, region: `${uf} — ${gestao}`,
      beds:    '—', uf, phones: est.numero_telefone_estabelecimento || '—',
      address: `${est.endereco_estabelecimento || ''}, ${est.numero_estabelecimento || ''}`.trim().replace(/^,\s*|,\s*$/, '') || '—',
      sus:     est.estabelecimento_faz_atendimento_ambulatorial_sus,
      teaching: est.descricao_natureza_juridica_estabelecimento || '—',
      ehr: '—', urgency: '—',
    });

    if (despesas && despesas.length > 0) {
      this.transfers = despesas.map(d => ({
        year:    d.ano ?? '—',
        program: d.funcao ?? d.tipoDocumento ?? '—',
        value:   d.valorPago != null
          ? `R$ ${d.valorPago.toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
          : '—',
        source:  d.orgao ?? 'Transparência',
        status:  'normal' as const,
      }));
    } else {
      this.transfers = estoque.slice(0, 10).map(m => ({
        year:    m.data_posicao_estoque?.split('-')[0] ?? '—',
        program: m.descricao_produto ?? m.codigo_catmat,
        value:   `${m.quantidade_estoque} un.`,
        source:  m.sigla_sistema_origem ?? 'BNAFAR',
        status:  'normal' as const,
      }));
    }
    this.tcu.set(tcuDto ?? null);

    this.connections = [
      { id: 'uf',   label: `Estado — ${uf}`, type: 'Estado',  typeColor: '#94a3b8', rel: 'Unidade federativa' },
      { id: 'gest', label: gestao,            type: 'Gestão',  typeColor: '#fb923c', rel: 'Tipo de gestão' },
      { id: 'tipo', label: tipo,              type: 'Tipo',    typeColor: '#a78bfa', rel: 'Tipo de unidade' },
      ...estoque.slice(0, 5).map((m, i) => ({
        id: `med_${i}`, label: m.descricao_produto ?? m.codigo_catmat,
        type: 'Medicamento', typeColor: '#facc15', rel: 'Estoque BNAFAR',
      })),
    ];

    this.alerts = (backendAlertas ?? []).map(a => ({
      id: a.id, severity: a.severidade,
      title: a.titulo, detail: a.detalhe, value: a.valor,
    }));

    const centerLabel = (est.nome_fantasia || est.nome_razao_social).split(' ').slice(0, 3).join(' ');
    const nodes: cytoscape.NodeDefinition[] = [
      { data: { id: 'center', label: centerLabel, size: 40, color: '#6ea8fe', border: '#a5c8ff', nodeType: 'hospital' }, classes: 'center' },
      { data: { id: 'uf',   label: uf,                                         size: 18, color: '#94a3b8', border: '#cbd5e1', nodeType: 'estado' } },
      { data: { id: 'gest', label: gestao.split(' ').slice(0, 2).join(' '),    size: 20, color: '#fb923c', border: '#fdba74', nodeType: 'gestao' } },
      { data: { id: 'tipo', label: tipo.split(' ').slice(0, 3).join(' '),      size: 18, color: '#a78bfa', border: '#c4b5fd', nodeType: 'tipo' } },
    ];
    const edges: cytoscape.EdgeDefinition[] = [
      { data: { source: 'center', target: 'uf',   label: 'localizado_em', edgeType: 'normal' } },
      { data: { source: 'center', target: 'gest', label: 'gerido_por',    edgeType: 'normal' } },
      { data: { source: 'center', target: 'tipo', label: 'é_do_tipo',     edgeType: 'normal' } },
    ];

    const porPrograma = new Map<string, number>();
    estoque.forEach(m => {
      const prog = m.descricao_programa_saude ?? m.sigla_programa_saude ?? m.sigla_sistema_origem ?? 'BNAFAR';
      porPrograma.set(prog, (porPrograma.get(prog) ?? 0) + (m.quantidade_estoque ?? 0));
    });
    let idx = 0;
    porPrograma.forEach((qtd, prog) => {
      const nodeId = `med_${idx}`;
      nodes.push({ data: { id: nodeId, label: prog.split(' ').slice(0, 3).join(' '), size: 14, color: '#facc15', border: '#fde047', nodeType: 'medicamento' } });
      edges.push({ data: { source: 'center', target: nodeId, label: `${qtd} un.`, edgeType: 'normal' } });
      idx++;
    });

    this.graphElements = [...nodes, ...edges];
  }

  barWidth(value: number, max: number): string {
    return `${Math.round((value / max) * 100)}%`;
  }

  severityColor(s: Alert['severity']): string {
    return { alto: '#ef4444', medio: '#f97316', baixo: '#facc15' }[s];
  }
  severityLabel(s: Alert['severity']): string {
    return { alto: 'ALTO', medio: 'MÉDIO', baixo: 'BAIXO' }[s];
  }
  statusColor(s?: Transfer['status']): string {
    return { normal: '#60a5fa', suspeito: '#f97316', desviado: '#ef4444' }[s ?? 'normal'];
  }
  statusLabel(s?: Transfer['status']): string {
    return { normal: 'Normal', suspeito: 'Suspeito', desviado: 'Desviado' }[s ?? 'normal'];
  }

  private mountGraph(): void {
    const container = this.cytoscapeContainer();
    if (!container || this.cy) return;

    this.cy = cytoscape({
      container: container.nativeElement,
      style: [
        {
          selector: 'node',
          style: {
            'background-color': 'data(color)',
            'label': 'data(label)',
            'color': '#dde8df',
            'font-size': '10px',
            'font-family': 'JetBrains Mono, monospace',
            'text-valign': 'bottom',
            'text-halign': 'center',
            'text-margin-y': 6,
            'text-max-width': '120px',
            'text-wrap': 'ellipsis',
            'width': 'data(size)',
            'height': 'data(size)',
            'border-width': 2,
            'border-color': 'data(border)',
            'border-opacity': 0.6,
          },
        },
        {
          selector: 'node.center',
          style: {
            'background-color': '#60a5fa',
            'border-color': '#93c5fd',
            'border-width': 3,
            'font-size': '11px',
            'font-weight': 'bold',
          },
        },
        {
          selector: 'node.suspicious',
          style: {
            'background-color': '#ef4444',
            'border-color': '#fca5a5',
            'border-width': 2,
            'border-style': 'dashed',
            'shape': 'diamond',
          },
        },
        {
          selector: 'node.money-laundering',
          style: {
            'background-color': '#dc2626',
            'border-color': '#f87171',
            'border-width': 3,
            'border-style': 'dashed',
            'shape': 'pentagon',
          },
        },
        {
          selector: 'edge',
          style: {
            'width': 1.5,
            'line-color': 'rgba(96, 165, 250,0.25)',
            'curve-style': 'bezier',
            'label': 'data(label)',
            'color': '#52635a',
            'font-size': '9px',
            'font-family': 'JetBrains Mono, monospace',
            'text-rotation': 'autorotate',
            'text-margin-y': -8,
            'target-arrow-shape': 'triangle',
            'target-arrow-color': 'rgba(96, 165, 250,0.25)',
            'arrow-scale': 0.8,
          },
        },
        {
          selector: 'edge.suspicious-edge',
          style: {
            'line-color': 'rgba(249,115,22,0.5)',
            'target-arrow-color': 'rgba(249,115,22,0.5)',
            'line-style': 'dashed',
            'color': '#f97316',
            'width': 2,
          },
        },
        {
          selector: 'edge.money-edge',
          style: {
            'line-color': 'rgba(239,68,68,0.6)',
            'target-arrow-color': 'rgba(239,68,68,0.6)',
            'line-style': 'dotted',
            'color': '#ef4444',
            'width': 2.5,
          },
        },
        {
          selector: ':selected',
          style: {
            'border-color': '#60a5fa',
            'border-width': 3,
            'line-color': 'rgba(96, 165, 250,0.6)',
          },
        },
      ],
      elements: this.graphElements,
      layout: {
        name: 'cose',
        animate: true,
        animationDuration: 600,
        randomize: false,
        nodeRepulsion: 10000,
        gravity: 0.3,
        padding: 40,
      } as unknown as cytoscape.LayoutOptions,
      userZoomingEnabled: true,
      userPanningEnabled: true,
      minZoom: 0.3,
      maxZoom: 3,
    });
  }

  setTab(tab: Tab): void {
    this.activeTab.set(tab);
    if (tab === 'grafo' && !this.cy && !this.loading()) {
      setTimeout(() => this.mountGraph(), 50);
    }
  }
}
