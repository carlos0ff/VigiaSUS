import { Component, ElementRef, OnInit, afterNextRender, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { FonteService } from '../../services/fonte.service';

interface Stat {
  value: string;
  label: string;
  source: string;
}

interface Feature {
  iconPath: string;
  title: string;
  description: string;
  tag: string;
}

interface DataSource {
  codigo: string;
  abbr: string;
  full: string;
  description: string;
  badge: string;
  color: string;
}

@Component({
  selector: 'app-landing',
  imports: [RouterLink],
  templateUrl: './landing.html'
})
export class LandingComponent implements OnInit {
  private fonteService = inject(FonteService);

  private canvasRef = viewChild<ElementRef<HTMLCanvasElement>>('networkCanvas');

  /**
   * Números de destaque, lidos do backend a cada visita.
   *
   * Substituem quatro valores fixos no código — entre eles uma "estimativa
   * desviada" e um total de "casos investigados" atribuídos a CGU, TCU e PGR
   * sem fonte alguma. Enquanto o backend não responde, aparece "—".
   */
  stats = signal<Stat[]>([
    { value: '—', label: 'Fontes catalogadas', source: 'Central de Fontes' },
    { value: '—', label: 'Fontes integradas', source: 'com ingestão real' },
    { value: '—', label: 'Municípios na base', source: 'IBGE' },
    { value: '—', label: 'Registros importados', source: 'todas as fontes' },
  ]);

  /** Situação real de cada base listada, por código do catálogo. */
  statusFontes = signal<Record<string, string>>({});

  /**
   * Módulos que existem de fato. A lista anterior anunciava mapa de
   * profissionais, análise de AIH e detecção de lavagem de dinheiro, que a
   * plataforma não tem.
   */
  features: Feature[] = [
    {
      iconPath: 'M4 7v10c0 2.21 3.582 4 8 4s8-1.79 8-4V7M4 7c0 2.21 3.582 4 8 4s8-1.79 8-4M4 7c0-2.21 3.582-4 8-4s8 1.79 8 4',
      title: 'Central de Fontes',
      description: 'Catálogo das bases públicas com órgão responsável, método de integração, status real e histórico de cada sincronização.',
      tag: 'Catálogo'
    },
    {
      iconPath: 'M9 17V7m4 10V11m4 6V9M5 21h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v14a2 2 0 002 2z',
      title: 'Explorador de Dados',
      description: 'Indicadores municipais com filtros por território e período, taxa por habitante e procedência ao lado de cada número.',
      tag: 'IBGE / CNES'
    },
    {
      iconPath: 'M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-2 10v-5a1 1 0 00-1-1h-2a1 1 0 00-1 1v5m4 0H9',
      title: 'Análise de Estabelecimento',
      description: 'Cadastro do CNES cruzado com o estoque do BNAFAR, as despesas do Portal da Transparência e as certidões do TCU.',
      tag: 'CNES / BNAFAR / TCU'
    },
    {
      iconPath: 'M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9',
      title: 'Monitoramento',
      description: 'Regras de variação e de limiar que levantam sinais para investigação — com corte de população e sem tratar dado preliminar como fechado.',
      tag: 'Sinais'
    },
    {
      iconPath: 'M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z',
      title: 'Relatórios',
      description: 'Recortes exportáveis em CSV, XLSX e PDF, sempre com fonte, metodologia, período de referência e limitações apuradas.',
      tag: 'CSV / XLSX / PDF'
    },
    {
      iconPath: 'M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15',
      title: 'Ingestão Agendada',
      description: 'Cada fonte é ressincronizada conforme a frequência que declara, e as regras de alerta são reavaliadas quando chega dado novo.',
      tag: 'Automação'
    }
  ];

  sources: DataSource[] = [
    { abbr: 'CNES', codigo: 'cnes',   full: 'Cadastro Nacional de Estabelecimentos de Saúde', description: 'Hospitais, clínicas, laboratórios e profissionais',     badge: '',   color: '#5b6bff' },
    { abbr: 'SINAN', codigo: 'sinan',  full: 'Sistema de Informação de Agravos de Notificação', description: 'Notificações de doenças e agravos compulsórios',         badge: '',  color: '#facc15' },
    { abbr: 'SIM', codigo: 'sim',    full: 'Sistema de Informações sobre Mortalidade',         description: 'Declarações de óbito desde 1979',                        badge: '',       color: '#f87171' },
    { abbr: 'SINASC', codigo: 'sinasc', full: 'Sistema de Informações sobre Nascidos Vivos',      description: 'Declarações de nascido vivo e indicadores maternos',     badge: '',      color: '#5b6bff' },
    { abbr: 'SIH', codigo: 'sih', full: 'Sistema de Informações Hospitalares do SUS',       description: 'Autorizações de internação hospitalar (AIH)',             badge: '',    color: '#a78bfa' },
    { abbr: 'SIOPS', codigo: 'siops', full: 'Sistema de Informações sobre Orçamentos Públicos em Saúde', description: 'Gastos públicos em saúde de estados e municípios', badge: '', color: '#38bdf8' },
    { abbr: 'ANVISA', codigo: 'anvisa', full: 'Agência Nacional de Vigilância Sanitária',         description: 'Registros sanitários, irregularidades e apreensões',     badge: '',  color: '#fb923c' },
    { abbr: 'BNAFAR', codigo: 'bnafar', full: 'Base Nacional de Dados da Assistência Farmacêutica',                description: 'Posição de estoque de medicamentos por estabelecimento',    badge: '',  color: '#22d3ee' },
  ];

  constructor() {
    afterNextRender(() => {
      this.initAnimation();
    });
  }

  ngOnInit(): void {
    forkJoin({
      catalogo: this.fonteService.resumo(),
      territorio: this.fonteService.resumoTerritorial(),
      fontes: this.fonteService.listar(),
    }).subscribe(({ catalogo, territorio, fontes }) => {
      if (catalogo) {
        this.stats.set([
          { value: catalogo.totalFontes.toLocaleString('pt-BR'), label: 'Fontes catalogadas', source: 'Central de Fontes' },
          { value: catalogo.fontesAtivas.toLocaleString('pt-BR'), label: 'Fontes integradas', source: 'com ingestão real' },
          { value: territorio ? territorio.municipios.toLocaleString('pt-BR') : '—', label: 'Municípios na base', source: 'IBGE' },
          { value: catalogo.registrosTotais.toLocaleString('pt-BR'), label: 'Registros importados', source: 'todas as fontes' },
        ]);
      }
      this.statusFontes.set(Object.fromEntries(fontes.map(f => [f.codigo, f.statusRotulo])));
    });
  }

  /** Situação da base no catálogo, ou traço enquanto o backend não responde. */
  statusDe(codigo: string): string {
    return this.statusFontes()[codigo] ?? '—';
  }

  private initAnimation(): void {
    const el = this.canvasRef();
    if (!el) return;

    const canvas = el.nativeElement;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const resize = () => {
      canvas.width = canvas.offsetWidth * devicePixelRatio;
      canvas.height = canvas.offsetHeight * devicePixelRatio;
      ctx.scale(devicePixelRatio, devicePixelRatio);
    };
    resize();

    const logicalW = () => canvas.offsetWidth;
    const logicalH = () => canvas.offsetHeight;

    type NodeType = 'hospital' | 'ubs' | 'doctor' | 'lab' | 'pill' | 'chart';
    const typeColors: Record<NodeType, string> = {
      hospital: '#5b6bff',
      ubs:      '#38bdf8',
      doctor:   '#22d3ee',
      lab:      '#5b6bff',
      pill:     '#a78bfa',
      chart:    '#facc15',
    };
    const types: NodeType[] = ['hospital', 'ubs', 'doctor', 'lab', 'pill', 'chart'];

    const nodes = Array.from({ length: 55 }, () => {
      const type = types[Math.floor(Math.random() * types.length)];
      return {
        x:   Math.random() * logicalW(),
        y:   Math.random() * logicalH(),
        vx:  (Math.random() - 0.5) * 0.35,
        vy:  (Math.random() - 0.5) * 0.35,
        r:   Math.random() * 2.5 + 1.5,
        opacity: Math.random() * 0.45 + 0.25,
        type,
        color: typeColors[type],
      };
    });

    let animId: number;
    const draw = () => {
      const w = logicalW();
      const h = logicalH();
      ctx.clearRect(0, 0, w, h);

      for (let i = 0; i < nodes.length; i++) {
        for (let j = i + 1; j < nodes.length; j++) {
          const a = nodes[i], b = nodes[j];
          const dist = Math.hypot(a.x - b.x, a.y - b.y);
          if (dist < 140) {
            const alpha = (1 - dist / 140) * 0.18;
            ctx.strokeStyle = `rgba(91, 107, 255, ${alpha})`;
            ctx.lineWidth = 0.7;
            ctx.beginPath();
            ctx.moveTo(a.x, a.y);
            ctx.lineTo(b.x, b.y);
            ctx.stroke();
          }
        }
      }

      for (const n of nodes) {
        if (n.type === 'hospital') {
          ctx.fillStyle = `rgba(91, 107, 255, ${n.opacity})`;
          ctx.beginPath();
          // Draw cross shape for hospitals
          const s = n.r;
          ctx.fillRect(n.x - s / 3, n.y - s, s * 0.67, s * 2);
          ctx.fillRect(n.x - s, n.y - s / 3, s * 2, s * 0.67);
        } else {
          const colors: Record<string, string> = {
            ubs:   `rgba(52, 211, 153, ${n.opacity})`,
            doctor:`rgba(34, 211, 238, ${n.opacity})`,
            lab:   `rgba(91, 107, 255, ${n.opacity})`,
            pill:  `rgba(167, 139, 250, ${n.opacity})`,
            chart: `rgba(250, 204, 21, ${n.opacity})`,
          };
          ctx.fillStyle = colors[n.type] ?? `rgba(91, 107, 255, ${n.opacity})`;
          ctx.beginPath();
          ctx.arc(n.x, n.y, n.r, 0, Math.PI * 2);
          ctx.fill();
        }

        n.x += n.vx;
        n.y += n.vy;
        if (n.x < -10)  { n.x = w + 10; }
        if (n.x > w+10) { n.x = -10; }
        if (n.y < -10)  { n.y = h + 10; }
        if (n.y > h+10) { n.y = -10; }
      }

      animId = requestAnimationFrame(draw);
    };
    draw();

    window.addEventListener('resize', () => {
      cancelAnimationFrame(animId);
      resize();
      draw();
    });
  }
}
