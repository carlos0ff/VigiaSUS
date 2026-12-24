import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import {
  CatalogoResumo,
  Fonte,
  FonteService,
  Sincronizacao,
} from '../../services/fonte.service';
import { Indicador, IndicadorService } from '../../services/indicador.service';
import { Alerta, AlertaService, PainelAlertas } from '../../services/alerta.service';
import { ResumoTerritorial } from '../../models';

/**
 * Visão geral da plataforma, montada só com o que o backend devolve.
 *
 * Substitui uma tela que exibia contagens fixas e cinco "alertas de desvio"
 * escritos à mão — com estado, valor e tipo de fraude inventados. Aqui não há
 * número no template: se a rota não responde, o bloco diz que não respondeu.
 */
@Component({
  selector: 'app-dashboard',
  imports: [RouterLink],
  templateUrl: './dashboard.html',
})
export class DashboardComponent implements OnInit {
  private fonteService = inject(FonteService);
  private indicadorService = inject(IndicadorService);
  private alertaService = inject(AlertaService);

  carregando = signal(true);
  backendOffline = signal(false);

  catalogo = signal<CatalogoResumo | null>(null);
  territorio = signal<ResumoTerritorial | null>(null);
  indicadores = signal<Indicador[]>([]);
  painel = signal<PainelAlertas | null>(null);
  alertas = signal<Alerta[]>([]);
  fontes = signal<Fonte[]>([]);
  sincronizacoes = signal<Sincronizacao[]>([]);

  /** Indicadores que já têm valores importados; os demais não têm o que mostrar. */
  indicadoresComDados = computed(() => this.indicadores().filter(i => i.totalValores > 0));

  /** Fontes com integração implementada, inclusive as que falharam. */
  fontesIntegradas = computed(() =>
    this.fontes().filter(f => f.status === 'ATIVA' || f.status === 'COM_FALHA'),
  );

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);

    forkJoin({
      catalogo: this.fonteService.resumo(),
      territorio: this.fonteService.resumoTerritorial(),
      indicadores: this.indicadorService.listar(),
      painel: this.alertaService.painel(),
      alertas: this.alertaService.alertas({ situacao: 'ABERTO', tamanho: 5 }),
      fontes: this.fonteService.listar(),
      sincronizacoes: this.fonteService.sincronizacoesRecentes(),
    }).subscribe(r => {
      this.catalogo.set(r.catalogo);
      this.territorio.set(r.territorio);
      this.indicadores.set(r.indicadores);
      this.painel.set(r.painel);
      this.alertas.set(r.alertas?.alertas ?? []);
      this.fontes.set(r.fontes);
      this.sincronizacoes.set(r.sincronizacoes.slice(0, 6));
      this.backendOffline.set(r.catalogo === null);
      this.carregando.set(false);
    });
  }

  /** Total nacional formatado na unidade do indicador. */
  formatarTotal(indicador: Indicador): string {
    const total = indicador.totalUltimoPeriodo;
    if (total === null || total === undefined) return '—';

    if (indicador.unidade === 'Mil Reais') {
      // A série vem em mil reais; o total nacional se lê melhor em trilhões.
      const reais = total * 1_000;
      if (reais >= 1e12) return `R$ ${(reais / 1e12).toLocaleString('pt-BR', { maximumFractionDigits: 2 })} tri`;
      if (reais >= 1e9) return `R$ ${(reais / 1e9).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} bi`;
    }
    if (indicador.unidade === 'Reais') {
      if (total >= 1e12) return `R$ ${(total / 1e12).toLocaleString('pt-BR', { maximumFractionDigits: 2 })} tri`;
      if (total >= 1e9) return `R$ ${(total / 1e9).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} bi`;
    }
    return total.toLocaleString('pt-BR', { maximumFractionDigits: 0 });
  }

  formatarNumero(valor: number | null | undefined): string {
    if (valor === null || valor === undefined) return '—';
    return valor.toLocaleString('pt-BR');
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

  corSeveridade(severidade: string): string {
    switch (severidade) {
      case 'ALTA':
        return '#f87171';
      case 'MEDIA':
        return '#facc15';
      default:
        return '#a78bfa';
    }
  }

  corStatusFonte(status: string): string {
    return status === 'COM_FALHA' ? '#f87171' : 'var(--accent)';
  }

  corStatusExecucao(status: string): string {
    switch (status) {
      case 'CONCLUIDA':
        return 'var(--accent)';
      case 'FALHA':
        return '#f87171';
      case 'IGNORADA':
        return 'var(--text-dim)';
      default:
        return '#facc15';
    }
  }
}
