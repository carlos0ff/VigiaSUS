import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Observable, interval } from 'rxjs';
import {
  AgenteService, AtividadeAgente, CicloAgente, CoberturaIndicadores, IntegracaoAgente, PainelAgente, ResultadoComando,
} from './agente.service';
import { CoberturaNacional } from '../contratos/contratos-dados';

/** "45 s", "12 min", "3 h 05", "2 d 4 h". */
export function duracao(segundos: number | null | undefined): string {
  if (segundos == null || !isFinite(segundos)) return '—';
  const s = Math.max(0, Math.round(segundos));
  if (s < 60) return `${s} s`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m} min`;
  const h = Math.floor(m / 60);
  return h < 48 ? `${h} h ${String(m % 60).padStart(2, '0')}` : `${Math.floor(h / 24)} d ${h % 24} h`;
}

/** "agora", "há 5 min", "em 2 h 10". */
export function relativo(data: string | null | undefined, agora = Date.now()): string {
  if (!data) return '—';
  const diff = (new Date(data).getTime() - agora) / 1000;
  const texto = duracao(Math.abs(diff));
  return Math.abs(diff) < 30 ? 'agora' : diff < 0 ? `há ${texto}` : `em ${texto}`;
}

/**
 * VigiaSUS Intelligence: estado do agente autônomo de coleta, atividade ao vivo, cobertura,
 * integrações e histórico de ciclos. Recuperada do build publicado (build-vps/), cujo
 * código-fonte não estava no repositório.
 */
@Component({
  selector: 'app-agente',
  imports: [RouterLink],
  templateUrl: './agente.html',
  styleUrl: './agente.css',
})
export class AgenteComponent implements OnInit {
  private api = inject(AgenteService);
  private destroy = inject(DestroyRef);

  painel = signal<PainelAgente | null | undefined>(undefined);
  atividade = signal<AtividadeAgente | null>(null);
  aoVivo = signal<'conectando' | 'conectado' | 'reconectando'>('conectando');
  coberturaInd = signal<CoberturaIndicadores | null | undefined>(undefined);
  coberturaPncp = signal<CoberturaNacional | null | undefined>(undefined);
  agora = signal(Date.now());
  ocupado = signal(false);
  aviso = signal<{ ok: boolean; texto: string } | null>(null);
  filtro = signal<'todas' | 'falha' | 'sincronizadas'>('todas');
  cicloAberto = signal<number | null>(null);
  readonly duracao = duracao;
  readonly pendentes = { situacao: 'ABERTO' };

  integracoes = computed<IntegracaoAgente[]>(() => {
    const p = this.painel();
    if (!p) return [];
    const f = this.filtro();
    return p.integracoes.filter((i) =>
      f === 'todas' ? true : f === 'falha' ? i.status === 'COM_FALHA' || i.falhasSeguidas > 0 : !!i.ultimaSincronizacao);
  });
  contagemFalha = computed(() =>
    this.painel()?.integracoes.filter((i) => i.status === 'COM_FALHA' || i.falhasSeguidas > 0).length ?? 0);

  private assinaturaExecucoes = '';

  ngOnInit() {
    this.carregar();
    this.api.coberturaIndicadores().subscribe((c) => this.coberturaInd.set(c));
    this.api.coberturaPncp().subscribe((c) => this.coberturaPncp.set(c));
    this.api.atividade().pipe(takeUntilDestroyed(this.destroy)).subscribe((a) => {
      if (a === 'erro') {
        this.aoVivo.set('reconectando');
        return;
      }
      this.aoVivo.set('conectado');
      this.atividade.set(a);
      // Quando uma ingestão começa ou termina, o painel (contagens e tabelas) é recarregado.
      const assinatura = a.execucoes.map((e) => e.id + e.status).join(',') + '|' +
        a.ciclosAbertos.map((c) => c.id + c.status).join(',') + '|' + a.concluidasHoje + '/' + a.falhasHoje + '|' + a.pausado;
      if (this.assinaturaExecucoes && assinatura !== this.assinaturaExecucoes) this.carregar();
      this.assinaturaExecucoes = assinatura;
    });
    interval(1000).pipe(takeUntilDestroyed(this.destroy)).subscribe(() => this.agora.set(Date.now()));
    interval(60000).pipe(takeUntilDestroyed(this.destroy)).subscribe(() => this.carregar());
  }

  carregar() {
    this.api.painel().subscribe((p) => {
      this.painel.set(p);
      if (p && !this.atividade()) this.atividade.set(p.atividade);
    });
  }

  ativ(p: PainelAgente): AtividadeAgente {
    return this.atividade() ?? p.atividade;
  }

  executar(tipo: 'CONTINUO' | 'SEMANAL') {
    if (tipo === 'SEMANAL' && !confirm('Disparar agora a varredura completa de todas as fontes habilitadas? ' +
      'Ela consulta todas as APIs integradas e pode levar horas (o SICONFI sozinho leva cerca de 2h30).')) return;
    this.comando(this.api.executar(tipo));
  }

  alternarPausa() {
    const p = this.painel();
    if (!p) return;
    if (p.estado.pausado) {
      this.comando(this.api.retomar());
      return;
    }
    const motivo = prompt('Motivo da pausa (opcional, fica registrado):');
    if (motivo !== null) this.comando(this.api.pausar(motivo));
  }

  private comando(acao: Observable<ResultadoComando>) {
    this.ocupado.set(true);
    acao.subscribe((r) => {
      this.ocupado.set(false);
      this.aviso.set({ ok: r.ok, texto: r.mensagem });
      this.carregar();
    });
  }

  rel(data: string | null | undefined) {
    return relativo(data, this.agora());
  }

  decorrido(inicio: string) {
    return duracao((this.agora() - new Date(inicio).getTime()) / 1000);
  }

  data(d: string | null | undefined) {
    return d ? new Date(d).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' }) : '—';
  }

  num(n: number | null | undefined) {
    return n == null ? '—' : n.toLocaleString('pt-BR');
  }

  pct(n: number | null | undefined) {
    return n == null ? '—' : n.toLocaleString('pt-BR', { maximumFractionDigits: 1 }) + '%';
  }

  duracaoCiclo(c: CicloAgente) {
    const fim = c.finalizadoEm ? new Date(c.finalizadoEm).getTime() : this.agora();
    return duracao((fim - new Date(c.iniciadoEm).getTime()) / 1000);
  }

  rotuloStatusFonte(i: IntegracaoAgente) {
    return ({ ATIVA: 'Ativa', COM_FALHA: 'Com falha', PENDENTE: 'Pendente', DESATIVADA: 'Desativada' } as Record<string, string>)[i.status] ?? i.status;
  }

  rotuloExecucao(s: string | null) {
    return ({ CONCLUIDA: 'Concluída', FALHA: 'Falhou', EM_EXECUCAO: 'Em execução', AGENDADA: 'Na fila' } as Record<string, string>)[s ?? ''] ?? '—';
  }
}
