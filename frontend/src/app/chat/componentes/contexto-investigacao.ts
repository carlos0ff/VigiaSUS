import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output } from '@angular/core';
import { AGENTES, CENTRAL, agente } from '../agentes';
import { ChatStore, Conversa, Relatorio } from '../chat.store';
import { AgenteAvatar } from './agente-avatar';
import { Icone } from '../../shared/icone';
import { urlApi } from '../../api-base';

const CLASSES: Record<string, string> = { fato: 'Fato documentado', indicio: 'Indício', hipotese: 'Hipótese', inconclusivo: 'Inconclusivo' };

/**
 * Painel de contexto da conversa: perfil do agente, investigação escolhida, achados, citação
 * aberta (EvidenceCard), contratos, fontes, entidades, ferramentas, execução da análise,
 * evidências fixadas e rastreabilidade. Tudo vem do relatório da análise no serviço intelligence.
 */
@Component({
  selector: 'app-contexto-investigacao',
  imports: [AgenteAvatar, Icone],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './contexto-investigacao.html',
  styleUrl: './contexto-investigacao.css',
})
export class ContextoInvestigacao {
  protected store = inject(ChatStore);
  conversa = input.required<Conversa>();
  fechar = output<void>();
  readonly agentes = AGENTES;
  readonly central = CENTRAL;
  readonly classes = CLASSES;

  ag = computed(() => agente(this.conversa().participante));
  analise = computed(() => this.store.analise(this.conversa().analise));
  estadoRel = computed(() => (this.conversa().analise ? this.store.relatorios()[this.conversa().analise] ?? null : null));
  rel = computed<Relatorio | undefined>(() => this.estadoRel()?.dados);
  secao = (n: number) => this.rel()?.secoes.find((s) => s.numero === n);

  /** Achados da área do agente (Síntese e Prova trabalham sobre todos). */
  achados = computed(() => {
    const r = this.rel();
    if (!r) return [];
    const p = this.conversa().participante;
    const proprios = p === 'central' || p === 'relator' || p === 'evidencias' ? r.achados : r.achados.filter((a) => a.agente === p);
    return proprios.slice(0, 12);
  });
  execucao = computed(() => this.rel()?.agentes ?? []);
  contratos = computed(() => (this.secao(6)?.dados?.contratoVersusPago ?? []).slice(0, 6) as Record<string, string>[]);
  fontes = computed(() => {
    const d = this.secao(4)?.dados;
    return d ? { consultas: (d.consultas ?? []) as { fonte: string; quantidade: number }[], cadastros: (d.cadastros ?? []) as string[][] } : null;
  });
  entidades = computed(() => (this.secao(2)?.dados?.entidades ?? []).slice(0, 10) as
    { pseudonimo: string; natureza: string; papeis: Record<string, number>; sancoes: number; pep: boolean }[]);

  /** Citação aberta: o achado e as evidências que o sustentam (seção 12). */
  citacao = computed(() => {
    const c = this.store.citacao();
    const r = this.rel();
    if (!c || !r || c.analise !== this.conversa().analise) return null;
    const achado = r.achados.find((a) => a.id === c.referencia);
    const porAchado = (this.secao(12)?.dados?.porAchado ?? []).find((x: { achado: string }) => x.achado === c.referencia);
    return { referencia: c.referencia, achado, evidencias: (porAchado?.evidencias ?? []).slice(0, 8) as Record<string, string>[] };
  });
  ultimaResposta = computed(() => [...this.conversa().mensagens].reverse().find((m) => m.papel === 'agente' && m.etapas?.length));

  constructor() {
    effect(() => {
      const id = this.conversa().analise;
      if (id) this.store.relatorio(id);
    });
  }

  status(id: string) {
    if (this.store.agenteOcupado(id as never)) return 'Processando uma resposta';
    const e = this.store.estadoModelo();
    if (!e) return 'Verificando o serviço de IA…';
    if (!e.disponivel) return e.mensagem ?? 'Serviço de IA indisponível';
    return e.carregado ? `Disponível · ${e.modelo} carregado` : `Disponível · ${e.modelo} (carrega na primeira pergunta)`;
  }

  statusPonto(id: string) {
    if (this.store.agenteOcupado(id as never)) return 'ocupado' as const;
    const e = this.store.estadoModelo();
    return e ? (e.disponivel ? 'disponivel' as const : 'indisponivel' as const) : null;
  }

  situacaoNaAnalise(id: string) {
    return this.execucao().find((x) => x.agente === id);
  }

  codinomeDe(id: string) {
    return agente(id)?.codinome ?? '';
  }

  abrirReferencia(ref: string) {
    this.store.citacao.set({ analise: this.conversa().analise, referencia: ref });
  }

  papeis(p: Record<string, number>) {
    return Object.entries(p).map(([k, n]) => `${k} (${n})`).join(', ');
  }

  urlPdf() {
    return urlApi(`/api/intelligence/ia/${this.store.equipe() ? '' : 'publico/'}analises/${this.conversa().analise}/pdf`);
  }

  data(ts?: number | null) {
    return ts ? new Date(ts * 1000).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : '—';
  }

  reais(v?: string) {
    const n = Number(v);
    return v != null && v !== '' && Number.isFinite(n) ? n.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' }) : '—';
  }
}
