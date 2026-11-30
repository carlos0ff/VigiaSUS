import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { AGENTES, CENTRAL, Participante, agente } from '../agentes';
import { ChatStore, Conversa, Mensagem, normalizar } from '../chat.store';
import { textoPuro } from '../markdown';
import { AgenteAvatar } from './agente-avatar';
import { Icone } from '../../shared/icone';

type Filtro = 'todas' | 'naoLidas' | 'grupos' | 'agentes' | 'favoritas';
interface Linha {
  participante: Participante;
  conversa: Conversa | null;
  titulo: string;
  sub: string;
  ultima: Mensagem | null;
}

/**
 * Lista de conversas: Central de Investigação, um item por agente no contexto atual, conversas
 * de outros contextos (histórico de investigações), fixadas e arquivadas; pesquisa no histórico.
 */
@Component({
  selector: 'app-lista-conversas',
  imports: [AgenteAvatar, Icone, NgTemplateOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="busca">
      <app-icone nome="search" [tamanho]="15" />
      <label class="sr-only" [for]="idBusca">Pesquisar conversas e mensagens</label>
      <input [id]="idBusca" type="search" placeholder="Pesquisar conversas e mensagens" [value]="termo()"
        (input)="termo.set($any($event.target).value)" />
    </div>
    <div class="filtros" role="tablist" aria-label="Filtrar conversas">
      @for (f of filtros; track f.id) {
        <button type="button" role="tab" [attr.aria-selected]="filtro() === f.id" (click)="filtro.set(f.id)">
          {{ f.nome }}@if (f.id === 'naoLidas' && store.naoLidas()) { <span class="contagem">{{ store.naoLidas() }}</span> }
        </button>
      }
    </div>

    <div class="rolagem">
      @if (termo().trim()) {
        <p class="secao">Mensagens encontradas</p>
        @for (r of resultados(); track r.mensagem.id) {
          <button type="button" class="item" (click)="abrirResultado(r.conversa)">
            <app-agente-avatar [participante]="r.mensagem.agente ?? r.conversa.participante" [tamanho]="38" />
            <span class="meio">
              <span class="linha1"><strong>{{ store.titulo(r.conversa) }}</strong><time>{{ hora(r.mensagem.em) }}</time></span>
              <span class="linha2">{{ store.autor(r.mensagem) }}: {{ trecho(r.mensagem.texto) }}</span>
            </span>
          </button>
        } @empty { <p class="vazio">Nada encontrado no histórico desta aba.</p> }
      } @else {
        @if (fixadas().length) {
          <p class="secao"><app-icone nome="check" [tamanho]="11" /> Fixadas</p>
          @for (l of fixadas(); track l.conversa!.id) { <ng-container *ngTemplateOutlet="item; context: { $implicit: l }" /> }
        }
        <p class="secao">{{ contextoAtual() }}</p>
        @for (l of principais(); track l.participante) { <ng-container *ngTemplateOutlet="item; context: { $implicit: l }" /> }
        @empty { <p class="vazio">Nenhuma conversa neste filtro.</p> }
        @if (outras().length) {
          <p class="secao">Histórico de investigações</p>
          @for (l of outras(); track l.conversa!.id) { <ng-container *ngTemplateOutlet="item; context: { $implicit: l }" /> }
        }
        @if (arquivadas().length) {
          <button type="button" class="secao botao-secao" [attr.aria-expanded]="verArquivadas()" (click)="verArquivadas.set(!verArquivadas())">
            Arquivadas ({{ arquivadas().length }}) <app-icone [nome]="verArquivadas() ? 'chevron-down' : 'chevron-right'" [tamanho]="12" />
          </button>
          @if (verArquivadas()) {
            @for (l of arquivadas(); track l.conversa!.id) { <ng-container *ngTemplateOutlet="item; context: { $implicit: l }" /> }
          }
        }
      }
    </div>

    <ng-template #item let-l>
      <div class="item-caixa" [class.ativo]="l.conversa && l.conversa.id === store.atualId()">
        <button type="button" class="item" (click)="abrir(l)" [attr.aria-current]="l.conversa && l.conversa.id === store.atualId() ? 'true' : null">
          <app-agente-avatar [participante]="l.participante" [tamanho]="42" [status]="statusDe(l.participante)" />
          <span class="meio">
            <span class="linha1">
              <strong>{{ l.titulo }}</strong>
              @if (l.conversa?.favorita) { <span class="estrela" title="Favorita" aria-label="Favorita">★</span> }
              <time>{{ l.ultima ? hora(l.ultima.em) : '' }}</time>
            </span>
            <span class="linha2">
              @if (l.conversa && store.processando(l.conversa.id); as p) {
                <span class="digitando">{{ codinome(p.agente) }} processando…</span>
              } @else if (l.ultima) {
                <span class="ultima">{{ l.ultima.papel === 'usuario' ? 'Você: ' : (l.participante === 'central' ? codinome(l.ultima.agente) + ': ' : '') }}{{ trecho(l.ultima.texto) }}</span>
              } @else { <span class="ultima">{{ l.sub }}</span> }
              @if (l.conversa?.naoLidas) { <span class="badge" [attr.aria-label]="l.conversa.naoLidas + ' não lidas'">{{ l.conversa.naoLidas }}</span> }
            </span>
          </span>
        </button>
        @if (l.conversa) {
          <button type="button" class="mais" [attr.aria-label]="'Opções da conversa ' + l.titulo" aria-haspopup="menu"
            [attr.aria-expanded]="menu() === l.conversa.id" (click)="alternarMenu(l.conversa.id, $event)">
            <app-icone nome="ellipsis" [tamanho]="15" />
          </button>
          @if (menu() === l.conversa.id) {
            <div class="menu" role="menu" (keydown.escape)="menu.set(null)">
              <button type="button" role="menuitem" (click)="acao(l.conversa, 'fixada')">{{ l.conversa.fixada ? 'Desafixar' : 'Fixar' }}</button>
              <button type="button" role="menuitem" (click)="acao(l.conversa, 'favorita')">{{ l.conversa.favorita ? 'Remover dos favoritos' : 'Favoritar' }}</button>
              <button type="button" role="menuitem" (click)="acao(l.conversa, 'arquivada')">{{ l.conversa.arquivada ? 'Desarquivar' : 'Arquivar' }}</button>
              @if (l.conversa.naoLidas) { <button type="button" role="menuitem" (click)="store.marcarLida(l.conversa.id); menu.set(null)">Marcar como lida</button> }
              <button type="button" role="menuitem" class="perigo" (click)="excluir(l.conversa)">Apagar conversa</button>
            </div>
          }
        }
      </div>
    </ng-template>
  `,
  styleUrl: './lista-conversas.css',
})
export class ListaConversas {
  protected store = inject(ChatStore);
  /** Prefixo dos ids (mini e tela cheia podem coexistir na página). */
  idBusca = 'busca-' + Math.random().toString(36).slice(2, 7);
  escolher = output<void>();
  termo = signal('');
  filtro = signal<Filtro>('todas');
  menu = signal<string | null>(null);
  verArquivadas = signal(false);
  readonly filtros: { id: Filtro; nome: string }[] = [
    { id: 'todas', nome: 'Todas' }, { id: 'naoLidas', nome: 'Não lidas' }, { id: 'grupos', nome: 'Grupos' },
    { id: 'agentes', nome: 'Agentes' }, { id: 'favoritas', nome: 'Favoritas' },
  ];

  private linha(participante: Participante, c: Conversa | null): Linha {
    const a = agente(participante);
    return {
      participante, conversa: c,
      titulo: participante === 'central' ? CENTRAL.curto : a!.codinome,
      sub: participante === 'central' ? 'ATLAS, ARGOS, MIDAS, NEXUS, SENTINEL e ORACLE' : a!.titulo,
      ultima: c?.mensagens.at(-1) ?? null,
    };
  }

  private passa(l: Linha) {
    const f = this.filtro();
    return f === 'todas' || (f === 'naoLidas' && !!l.conversa?.naoLidas) || (f === 'grupos' && l.participante === 'central')
      || (f === 'agentes' && l.participante !== 'central') || (f === 'favoritas' && !!l.conversa?.favorita);
  }

  /** Central + um item por agente no contexto atual (conversa mais recente de cada um). */
  principais = computed(() => {
    const ctx = this.store.analiseAtual();
    const ativas = this.store.conversas().filter((c) => c.analise === ctx && !c.arquivada && !c.fixada);
    const porPart = (p: Participante) => ativas.filter((c) => c.participante === p).sort((a, b) => b.atualizadaEm - a.atualizadaEm)[0] ?? null;
    const ids = ['central', ...AGENTES.map((a) => a.id)] as Participante[];
    const fixadosHere = new Set(this.store.conversas().filter((c) => c.fixada && c.analise === ctx && !c.arquivada).map((c) => c.participante));
    return ids.filter((p) => !fixadosHere.has(p) || ativas.some((c) => c.participante === p))
      .map((p) => this.linha(p, porPart(p))).filter((l) => this.passa(l));
  });
  fixadas = computed(() => this.store.conversas().filter((c) => c.fixada && !c.arquivada)
    .map((c) => this.linha(c.participante, c)).filter((l) => this.passa(l)));
  /** Conversas de outros contextos, e conversas extras ("nova conversa") do contexto atual. */
  outras = computed(() => {
    const principaisIds = new Set(this.principais().map((l) => l.conversa?.id));
    return this.store.conversas()
      .filter((c) => !c.arquivada && !c.fixada && c.mensagens.length && !principaisIds.has(c.id))
      .sort((a, b) => b.atualizadaEm - a.atualizadaEm)
      .map((c) => ({ ...this.linha(c.participante, c), sub: this.nomeContexto(c.analise) }))
      .filter((l) => this.passa(l));
  });
  arquivadas = computed(() => this.store.conversas().filter((c) => c.arquivada).map((c) => this.linha(c.participante, c)));
  resultados = computed(() => this.store.pesquisar(this.termo()));
  contextoAtual = computed(() => this.nomeContexto(this.store.analiseAtual()));

  nomeContexto(id: string) {
    if (!id) return 'Sobre a equipe (sem análise)';
    const a = this.store.analise(id);
    return a ? a.objeto.trim() : 'Análise ' + id.slice(0, 8);
  }

  abrir(l: Linha) {
    this.menu.set(null);
    if (l.conversa) this.store.selecionar(l.conversa.id);
    else this.store.abrir(l.participante);
    this.escolher.emit();
  }

  abrirResultado(c: Conversa) {
    this.store.selecionar(c.id);
    this.escolher.emit();
  }

  alternarMenu(id: string, ev: Event) {
    ev.stopPropagation();
    this.menu.set(this.menu() === id ? null : id);
  }

  acao(c: Conversa, campo: 'fixada' | 'favorita' | 'arquivada') {
    this.store.alternar(c.id, campo);
    this.menu.set(null);
  }

  excluir(c: Conversa) {
    this.menu.set(null);
    if (confirm('Apagar esta conversa? As mensagens saem desta aba e não podem ser recuperadas.')) this.store.excluir(c.id);
  }

  statusDe(p: Participante): 'disponivel' | 'ocupado' | 'indisponivel' | null {
    if (p === 'central') return this.store.pendentes().length ? 'ocupado' : null;
    if (this.store.agenteOcupado(p)) return 'ocupado';
    const e = this.store.estadoModelo();
    return e ? (e.disponivel ? 'disponivel' : 'indisponivel') : null;
  }

  codinome(id?: string) {
    return agente(id)?.codinome ?? '';
  }

  trecho(t: string) {
    return normalizar(t) ? textoPuro(t).replace(/\s+/g, ' ').slice(0, 90) : '';
  }

  hora(em: number) {
    const d = new Date(em), hoje = new Date();
    if (d.toDateString() === hoje.toDateString()) return d.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    const ontem = new Date(hoje.getTime() - 86_400_000);
    if (d.toDateString() === ontem.toDateString()) return 'ontem';
    return d.toLocaleDateString('pt-BR', { day: '2-digit', month: '2-digit' });
  }
}

