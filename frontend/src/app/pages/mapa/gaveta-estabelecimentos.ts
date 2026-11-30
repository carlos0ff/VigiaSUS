import { Component, ElementRef, HostListener, computed, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { startWith, switchMap } from 'rxjs';
import { FichaEstabelecimento, ItemPainel, MapaService, ResultadoLista } from '../../services/mapa.service';
import { numero, periodoCurto } from './formato';

/** Remove acentos e caixa, para a busca achar "farmacia" em "FARMÁCIA". */
function normalizar(t: string | null | undefined): string {
  return (t ?? '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
}

/**
 * Painel lateral com as unidades de um indicador do CNES num município.
 *
 * A lista é lida na hora da API do CNES, pelo backend, com o mesmo critério da
 * contagem do card (tipos de unidade do catálogo, sem as desabilitadas). Se a
 * API falhar, o painel mostra o erro — não há lista de reserva.
 */
@Component({
  selector: 'app-gaveta-estabelecimentos',
  template: `
  <div class="fundo" (click)="fechar.emit()" aria-hidden="true"></div>
  <aside class="gaveta" role="dialog" aria-modal="true" [attr.aria-labelledby]="'gaveta-titulo'">
    <header class="topo">
      <div class="min-w-0">
        <p class="sobre">Rede assistencial · CNES</p>
        <h2 id="gaveta-titulo">{{ titulo() }}</h2>
        <p class="sub">{{ municipio() }} · {{ numero(item().valor) }} no retrato de {{ periodoCurto(item().periodo) }}</p>
      </div>
      <button #fecharBtn type="button" class="fechar" (click)="fechar.emit()" aria-label="Fechar painel">
        <svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M4 4l8 8M12 4l-8 8" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>
      </button>
    </header>

    @let r = resultado();
    @if (r === undefined) {
      <div class="estado" role="status">
        <span class="giro" aria-hidden="true"></span> Consultando o cadastro do CNES…
      </div>
    } @else if (!r.ok) {
      <div class="estado erro" role="alert">
        <strong>Não foi possível listar as unidades.</strong>
        <span>{{ r.erro }}</span>
        <button type="button" class="tentar" (click)="tentar.update(n => n + 1)">Tentar de novo</button>
      </div>
    } @else {
      <div class="filtros">
        <label class="busca">
          <svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M21 21l-5-5m2-6a7 7 0 11-14 0 7 7 0 0114 0z" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>
          <span class="sr-only">Buscar por nome, CNES ou endereço</span>
          <input type="search" placeholder="Nome, código CNES ou endereço" [value]="busca()"
                 (input)="busca.set($any($event.target).value)" />
        </label>
        <label class="sr-only" for="filtro-bairro">Bairro</label>
        <select id="filtro-bairro" [value]="bairro()" (change)="bairro.set($any($event.target).value)">
          <option value="">Todos os bairros</option>
          @for (b of bairros(); track b) { <option [value]="b">{{ b }}</option> }
        </select>
      </div>
      <p class="contagem">
        {{ filtradas().length }} de {{ r.lista.itens.length }} unidade{{ r.lista.itens.length === 1 ? '' : 's' }} ativa{{ r.lista.itens.length === 1 ? '' : 's' }}
        @if (r.lista.desabilitados) { · {{ r.lista.desabilitados }} desabilitada{{ r.lista.desabilitados === 1 ? '' : 's' }} omitida{{ r.lista.desabilitados === 1 ? '' : 's' }} }
      </p>

      <ul class="lista">
        @for (f of filtradas(); track f.codigoCnes) {
          <li>
            <div class="linha1">
              <strong>{{ f.nomeFantasia || f.razaoSocial || 'Sem nome no cadastro' }}</strong>
              @if (f.atendeSus === 'SIM') { <span class="selo sus">SUS</span> }
            </div>
            @if (f.razaoSocial && f.razaoSocial !== f.nomeFantasia) { <p class="razao">{{ f.razaoSocial }}</p> }
            <p class="end">{{ f.endereco || 'Endereço não informado' }}@if (f.bairro) { · {{ f.bairro }} }</p>
            <p class="meta">
              <span class="mono">CNES {{ f.codigoCnes }}</span>
              @if (f.esfera) { <span>· {{ esfera(f.esfera) }}</span> }
              @if (f.dataAtualizacao) { <span>· atualizado {{ data(f.dataAtualizacao) }}</span> }
            </p>
          </li>
        } @empty {
          <li class="vazio">Nenhuma unidade corresponde ao filtro.</li>
        }
      </ul>

      <footer class="rodape">
        @if (r.lista.itens.length !== item().valor) {
          <p>O card mostra o retrato de {{ periodoCurto(item().periodo) }} ({{ numero(item().valor) }}); o cadastro consultado agora tem {{ r.lista.itens.length }}. A diferença vem de unidades abertas, fechadas ou desabilitadas depois da última sincronização.</p>
        }
        @if (r.lista.truncado) { <p>A listagem parou no teto de registros por tipo de unidade; pode haver mais.</p> }
        <p>{{ r.lista.fonte }} · tipos de unidade {{ r.lista.tipos.join(', ') }} · consultado em {{ dataHora(r.lista.consultadoEm) }}. Telefones e e-mails do cadastro não são exibidos.</p>
      </footer>
    }
  </aside>
  `,
  styles: [`
    :host { position: fixed; inset: 0; z-index: 60; display: block; }
    .fundo { position: absolute; inset: 0; background: rgba(8, 7, 6, 0.6); backdrop-filter: blur(2px); animation: aparece .15s ease-out; }
    .gaveta {
      position: absolute; top: 0; right: 0; bottom: 0; width: min(480px, 100%);
      display: flex; flex-direction: column; background: var(--surface);
      border-left: 1px solid var(--border-2); box-shadow: -24px 0 48px rgba(0,0,0,.45);
      animation: desliza .2s cubic-bezier(.2,.8,.2,1);
    }
    @keyframes desliza { from { transform: translateX(24px); opacity: 0; } to { transform: none; opacity: 1; } }
    @keyframes aparece { from { opacity: 0; } to { opacity: 1; } }
    .topo { display: flex; gap: 12px; align-items: flex-start; justify-content: space-between; padding: 18px 20px 14px; border-bottom: 1px solid var(--border); }
    .sobre { font-size: 11px; letter-spacing: .06em; text-transform: uppercase; color: var(--text-muted); }
    h2 { font-size: 17px; font-weight: 600; color: var(--text); margin-top: 2px; line-height: 1.3; }
    .sub { font-size: 12px; color: var(--text-dim); margin-top: 2px; }
    .fechar { width: 30px; height: 30px; flex: none; display: grid; place-items: center; border-radius: 6px; color: var(--text-dim); background: transparent; border: 1px solid var(--border); }
    .fechar:hover { background: var(--surface-3); color: var(--text); }
    .fechar svg { width: 14px; height: 14px; }
    .filtros { display: flex; gap: 8px; padding: 12px 20px 0; }
    .busca { flex: 1; min-width: 0; position: relative; display: flex; align-items: center; }
    .busca svg { position: absolute; left: 9px; width: 14px; height: 14px; color: var(--text-muted); pointer-events: none; }
    input, select { font-size: 12px; color: var(--text); background: var(--bg); border: 1px solid var(--border); border-radius: 6px; padding: 7px 9px; min-width: 0; }
    input { width: 100%; padding-left: 28px; }
    select { max-width: 42%; }
    input:focus, select:focus { outline: none; border-color: var(--accent-borda); box-shadow: 0 0 0 3px var(--accent-glow); }
    .contagem { font-size: 11px; color: var(--text-muted); padding: 8px 20px; }
    .lista { flex: 1; overflow: auto; padding: 0 12px 12px; list-style: none; margin: 0; }
    .lista li { padding: 10px 8px; border-bottom: 1px solid var(--border); }
    .lista li:last-child { border-bottom: none; }
    .linha1 { display: flex; gap: 8px; align-items: baseline; justify-content: space-between; }
    .linha1 strong { font-size: 13px; font-weight: 550; color: var(--text); }
    .razao, .end { font-size: 12px; color: var(--text-dim); margin-top: 2px; }
    .meta { font-size: 11px; color: var(--text-muted); margin-top: 4px; display: flex; flex-wrap: wrap; gap: 4px; }
    .selo { flex: none; font-size: 10px; font-weight: 600; padding: 1px 6px; border-radius: 4px; }
    .sus { color: var(--accent); background: var(--accent-glow); border: 1px solid var(--accent-borda); }
    .vazio { font-size: 12px; color: var(--text-muted); text-align: center; padding: 24px 0 !important; }
    .rodape { padding: 10px 20px 14px; border-top: 1px solid var(--border); font-size: 11px; color: var(--text-muted); display: grid; gap: 4px; }
    .estado { padding: 28px 20px; font-size: 13px; color: var(--text-dim); display: flex; gap: 10px; align-items: center; }
    .erro { flex-direction: column; align-items: flex-start; color: #fca5a5; }
    .erro span { color: var(--text-dim); font-size: 12px; }
    .tentar { font-size: 12px; padding: 6px 10px; border-radius: 6px; border: 1px solid var(--border-2); background: var(--surface-2); color: var(--text); }
    .giro { width: 14px; height: 14px; border-radius: 50%; border: 2px solid var(--border-2); border-top-color: var(--accent); animation: gira .7s linear infinite; }
    @keyframes gira { to { transform: rotate(360deg); } }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `],
})
export class GavetaEstabelecimentosComponent {
  private mapa = inject(MapaService);

  codigoIbge = input.required<number>();
  municipio = input.required<string>();
  item = input.required<ItemPainel>();
  titulo = input.required<string>();
  fechar = output<void>();

  busca = signal('');
  bairro = signal('');
  tentar = signal(0);

  private fecharBtn = viewChild<ElementRef<HTMLButtonElement>>('fecharBtn');

  readonly numero = numero;
  readonly periodoCurto = periodoCurto;

  private pedido = computed(() => ({ codigo: this.codigoIbge(), indicador: this.item().codigo, n: this.tentar() }));

  resultado = toSignal(
    toObservable(this.pedido).pipe(
      switchMap(p => this.mapa.estabelecimentos(p.codigo, p.indicador).pipe(startWith(undefined))),
    ),
    { initialValue: undefined as ResultadoLista | undefined },
  );

  private itens = computed<FichaEstabelecimento[]>(() => {
    const r = this.resultado();
    return r && r.ok ? r.lista.itens : [];
  });

  bairros = computed(() =>
    [...new Set(this.itens().map(f => f.bairro).filter((b): b is string => !!b))].sort((a, b) => a.localeCompare(b, 'pt-BR')));

  filtradas = computed(() => {
    const termo = normalizar(this.busca().trim());
    const bairro = this.bairro();
    return this.itens().filter(f =>
      (!bairro || f.bairro === bairro) &&
      (!termo || [f.nomeFantasia, f.razaoSocial, f.codigoCnes, f.endereco, f.bairro].some(c => normalizar(c).includes(termo))));
  });

  constructor() {
    effect(() => this.fecharBtn()?.nativeElement.focus());
  }

  @HostListener('document:keydown.escape')
  aoEsc(): void {
    this.fechar.emit();
  }

  esfera(e: string): string {
    return e.charAt(0) + e.slice(1).toLowerCase();
  }

  data(iso: string): string {
    const [a, m, d] = iso.split('-');
    return d && m && a ? `${d}/${m}/${a}` : iso;
  }

  dataHora(iso: string): string {
    return new Date(iso).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
  }
}
