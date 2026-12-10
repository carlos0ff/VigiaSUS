import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { map, of, startWith, switchMap, Observable } from 'rxjs';
import { ItemPainel, MapaService, PainelMunicipio, PainelUf, PerfilTerritorial } from '../../services/mapa.service';
import { FinancasSaudeComponent } from './financas-saude';
import { GavetaEstabelecimentosComponent } from './gaveta-estabelecimentos';
import { emReais, fonteCurta, numero, periodoCurto, reaisAbreviado, reaisExato } from './formato';

/** Nome de exibição e ícone de cada indicador do CNES; o número continua vindo do backend. */
const REDE: Record<string, { nome: string; icone: string }> = {
  'unidades-basicas': { nome: 'Unidades Básicas de Saúde',
    icone: 'M3 10.5L12 4l9 6.5V20a1 1 0 01-1 1h-5v-6H9v6H4a1 1 0 01-1-1v-9.5zM12 8.5v4M10 10.5h4' },
  'unidades-moveis-urgencia': { nome: 'Unidades Móveis de Urgência / SAMU',
    icone: 'M3 16V8a1 1 0 011-1h10v9M14 10h4l3 3v3h-7M7 18.5a1.5 1.5 0 100-3 1.5 1.5 0 000 3zM17 18.5a1.5 1.5 0 100-3 1.5 1.5 0 000 3zM7 10.5h4M9 8.5v4' },
  'policlinicas': { nome: 'Policlínicas',
    icone: 'M4 21V7l8-4 8 4v14M9 21v-5h6v5M12 8v4M10 10h4' },
  'hospitais': { nome: 'Hospitais Gerais e Especializados',
    icone: 'M4 21V5a1 1 0 011-1h14a1 1 0 011 1v16M2 21h20M12 7.5v5M9.5 10h5M9 21v-4h6v4' },
  'caps': { nome: 'Centros de Atenção Psicossocial - CAPS',
    icone: 'M12 20s-7-4.35-7-10a4 4 0 017-2.65A4 4 0 0119 10c0 5.65-7 10-7 10z' },
  'pronto-atendimento': { nome: 'Unidades de Pronto Atendimento - UPA',
    icone: 'M12 8v4l2.5 2.5M21 12a9 9 0 11-18 0 9 9 0 0118 0z' },
};

/** Ordem do bloco econômico e fiscal; indicadores fora da lista vão ao fim. */
const ORDEM_ECONOMIA = ['pib-municipal', 'despesa-total-empenhada', 'vab-administracao-saude-educacao'];
const NOMES_ECONOMIA: Record<string, string> = {
  'pib-municipal': 'PIB Municipal (a preços correntes)',
  'despesa-total-empenhada': 'Despesa Municipal Total Empenhada',
  'vab-administracao-saude-educacao': 'VAB (Administração, Defesa, Educação e Saúde)',
};

/**
 * Ficha de um município ou de um estado.
 *
 * Tudo o que aparece vem das rotas do mapa: o painel (indicadores importados e
 * finanças da DCA) e o perfil (área, densidade, porte e região de saúde,
 * consultados nas fontes oficiais). Sem resposta, o campo diz que não há dado.
 */
@Component({
  selector: 'app-territorio',
  imports: [RouterLink, FinancasSaudeComponent, GavetaEstabelecimentosComponent],
  templateUrl: './territorio.html',
  styleUrls: ['./territorio.css'],
})
export class TerritorioComponent {
  private route = inject(ActivatedRoute);
  private mapa = inject(MapaService);

  municipal = !!this.route.snapshot.data['municipal'];

  private codigo = toSignal(this.route.paramMap.pipe(map(p => p.get('codigo') || '')), { initialValue: '' });

  painel = toSignal(this.route.paramMap.pipe(switchMap(params => {
    const id = params.get('codigo') || '';
    const consulta: Observable<PainelMunicipio | PainelUf | null> = this.municipal
      ? (/^\d{7}$/.test(id) ? this.mapa.municipio(+id) : of(null))
      : (/^\d{2}$/.test(id) ? this.mapa.uf(+id) : of(null));
    return consulta.pipe(startWith(undefined));
  })));

  perfil = toSignal(this.route.paramMap.pipe(switchMap(params => {
    const id = params.get('codigo') || '';
    const valido = this.municipal ? /^\d{7}$/.test(id) : /^\d{2}$/.test(id);
    return (valido ? this.mapa.perfil(+id) : of(null)).pipe(startWith(undefined));
  })));

  /** Indicador cujo painel lateral está aberto. */
  gaveta = signal<ItemPainel | null>(null);

  readonly numero = numero;
  readonly periodoCurto = periodoCurto;
  readonly fonteCurta = fonteCurta;
  readonly reaisExato = reaisExato;

  /** Rede assistencial: maior contagem primeiro; empates na ordem do catálogo. */
  rede = computed(() => {
    const p = this.painel();
    if (!p) return [];
    const ordem = Object.keys(REDE);
    return [...p.saude].sort((a, b) =>
      b.valor - a.valor || this.posicao(ordem, a.codigo) - this.posicao(ordem, b.codigo));
  });

  totalRede = computed(() => this.rede().reduce((s, i) => s + i.valor, 0));

  /** Contexto econômico e fiscal (só municípios têm esses indicadores). */
  economia = computed(() => {
    const p = this.painel();
    if (!p || !('financeiro' in p)) return [];
    return [...p.economia, ...p.financeiro].sort((a, b) =>
      this.posicao(ORDEM_ECONOMIA, a.codigo) - this.posicao(ORDEM_ECONOMIA, b.codigo));
  });

  codigoUf = computed(() => this.codigo().slice(0, 2));

  nomeRede(i: ItemPainel): string {
    return REDE[i.codigo]?.nome ?? i.nome;
  }

  iconeRede(i: ItemPainel): string {
    return REDE[i.codigo]?.icone ?? 'M4 21V5a1 1 0 011-1h14a1 1 0 011 1v16M2 21h20';
  }

  nomeEconomia(i: ItemPainel): string {
    return NOMES_ECONOMIA[i.codigo] ?? i.nome;
  }

  /** Valor abreviado; unidades não monetárias saem com a unidade da fonte. */
  valorCurto(i: ItemPainel): string {
    const r = emReais(i.valor, i.unidade);
    return r != null ? reaisAbreviado(r) : `${numero(i.valor)} ${i.unidade}`;
  }

  valorExato(i: ItemPainel): string {
    const r = emReais(i.valor, i.unidade);
    return r != null ? reaisExato(r) : `${numero(i.valor, 2)} ${i.unidade}`;
  }

  /** Taxa por habitantes, quando a fonte admite, para o texto de apoio do card. */
  taxa(i: ItemPainel): string | null {
    if (i.taxa == null) return null;
    const r = emReais(i.taxa, i.unidade);
    return r != null ? `${reaisExato(r)} por habitante` : `${numero(i.taxa, 1)} ${i.unidadeTaxa.toLowerCase()}`;
  }

  regiaoSaude(p: PerfilTerritorial): string | null {
    if (!p.regiaoSaude) return null;
    // "XII REGIÃO DE SAÚDE" → "XII Região de Saúde": numerais romanos ficam em maiúsculas.
    const romano = /^(x{0,3})(ix|iv|v?i{0,3})$/i;
    return p.regiaoSaude.toLowerCase().split(/\s+/).map((w, i) =>
      w && romano.test(w) ? w.toUpperCase()
        : i > 0 && ['de', 'da', 'do', 'das', 'dos', 'e'].includes(w) ? w
        : w.charAt(0).toUpperCase() + w.slice(1)).join(' ');
  }

  private posicao(ordem: string[], codigo: string): number {
    const i = ordem.indexOf(codigo);
    return i < 0 ? ordem.length : i;
  }
}
