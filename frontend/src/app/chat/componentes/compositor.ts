import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, input, signal, viewChild } from '@angular/core';
import { AGENTES, Agente, CENTRAL, RESSALVA, SUGESTOES_SEM_ANALISE, agente } from '../agentes';
import { ChatStore, Conversa } from '../chat.store';
import { Icone } from '../../shared/icone';

const LIMITE = 1500;

/**
 * Campo de mensagem: texto expansível (Enter envia, Shift+Enter quebra linha), menções com @ na
 * Central, sugestões do agente, seletor do contexto investigativo, resposta a uma mensagem e
 * botão de interromper. Anexos não aparecem porque o chat do serviço não recebe arquivos.
 */
@Component({
  selector: 'app-compositor',
  imports: [Icone],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (sugestoes().length && !conversa().mensagens.length && !texto()) {
      <div class="sugestoes" role="group" aria-label="Sugestões de perguntas">
        @for (s of sugestoes(); track s) { <button type="button" (click)="usarSugestao(s)">{{ s }}</button> }
      </div>
    }
    @if (conversa().respondendo; as r) {
      <div class="respondendo">
        <div><strong>Respondendo a {{ r.autor }}</strong><span>{{ r.trecho }}</span></div>
        <button type="button" aria-label="Cancelar resposta" (click)="store.responderA(conversa().id, null)"><app-icone nome="x" [tamanho]="14" /></button>
      </div>
    }
    <div class="barra">
      <label class="contexto" [title]="'Contexto investigativo: ' + nomeContexto()">
        <app-icone nome="folder-open" [tamanho]="15" />
        <span class="sr-only">Contexto investigativo</span>
        <select [value]="conversa().analise" (change)="store.mudarContexto($any($event.target).value)">
          <option value="" [selected]="!conversa().analise">Sobre a equipe (sem análise)</option>
          @for (a of store.analises() ?? []; track a.id) {
            <option [value]="a.id" [selected]="a.id === conversa().analise">{{ a.objeto.trim() }} · {{ data(a.finalizadoEm || a.criadoEm) }}</option>
          }
        </select>
      </label>
      <div class="campo">
        <label class="sr-only" [for]="'compositor-' + conversa().id">Mensagem para {{ destino() }}</label>
        <textarea #campo [id]="'compositor-' + conversa().id" [attr.data-compositor]="conversa().id" rows="1" [attr.maxlength]="limite"
          [placeholder]="grupo() ? 'Pergunte à equipe ou mencione @MIDAS, @NEXUS…' : 'Mensagem para ' + destino()"
          [value]="texto()" (input)="digitar($any($event.target).value)" (keydown)="tecla($event)"
          role="combobox" aria-autocomplete="list" [attr.aria-expanded]="opcoes().length > 0" aria-controls="lista-mencoes"
          [attr.aria-activedescendant]="opcoes().length ? 'mencao-' + ativa() : null"></textarea>
        @if (opcoes().length) {
          <ul id="lista-mencoes" class="mencoes" role="listbox" aria-label="Mencionar agente">
            @for (a of opcoes(); track a.id; let k = $index) {
              <li role="option" [id]="'mencao-' + k" [attr.aria-selected]="k === ativa()" [class.ativa]="k === ativa()"
                (mousedown)="$event.preventDefault(); mencionar(a)">
                <i [style.background]="a.cor"></i><strong>{{ a.codinome }}</strong><span>{{ a.titulo }}</span>
              </li>
            }
          </ul>
        }
        @if (texto().length > limite - 200) { <span class="contador" aria-live="polite">{{ texto().length }}/{{ limite }}</span> }
      </div>
      @if (processando()) {
        <button type="button" class="enviar parar" (click)="store.cancelar(conversa().id)" aria-label="Interromper a geração" title="Interromper">
          <app-icone nome="pause" [tamanho]="16" /></button>
      } @else {
        <button type="button" class="enviar" [disabled]="!texto().trim()" (click)="enviar()" aria-label="Enviar mensagem" title="Enviar (Enter)">
          <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true"><path d="M3.4 20.4 21 12 3.4 3.6 3.4 10l12.6 2-12.6 2z" fill="currentColor"/></svg>
        </button>
      }
    </div>
    <p class="ressalva">{{ ressalva }}</p>
  `,
  styles: `
    :host { display: block; padding: 8px 12px 6px; border-top: 1px solid var(--cc-borda); background: var(--cc-lateral); }
    .sugestoes { display: flex; gap: 6px; overflow-x: auto; padding-bottom: 8px; scrollbar-width: none; }
    .sugestoes button { flex: none; max-width: 280px; padding: 5px 10px; border-radius: 14px; border: 1px solid var(--cc-borda-forte);
      background: var(--cc-superficie); color: var(--cc-texto-2); font: 12px var(--cc-fonte); cursor: pointer; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .sugestoes button:hover { color: var(--cc-texto); border-color: var(--cc-primaria); }
    .respondendo { display: flex; align-items: center; gap: 8px; margin-bottom: 6px; padding: 6px 8px; border-left: 3px solid var(--cc-primaria);
      border-radius: 6px; background: var(--cc-superficie); font-size: 12px; }
    .respondendo div { flex: 1; min-width: 0; display: flex; flex-direction: column; }
    .respondendo span { color: var(--cc-texto-2); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .respondendo button { border: 0; background: none; color: var(--cc-texto-2); cursor: pointer; }
    .barra { display: flex; align-items: flex-end; gap: 8px; }
    .contexto { position: relative; flex: none; display: grid; place-items: center; width: 38px; height: 38px; border-radius: 50%;
      color: var(--cc-texto-2); cursor: pointer; }
    .contexto:hover, .contexto:focus-within { background: var(--cc-superficie); color: var(--cc-texto); }
    .contexto select { position: absolute; inset: 0; opacity: 0; cursor: pointer; }
    .campo { position: relative; flex: 1; min-width: 0; }
    textarea { display: block; width: 100%; max-height: 160px; min-height: 40px; padding: 10px 14px; border-radius: 20px;
      border: 1px solid var(--cc-borda); background: var(--cc-superficie); color: var(--cc-texto); font: 14px/1.4 var(--cc-fonte);
      resize: none; outline: none; overflow-y: auto; }
    textarea:focus { border-color: var(--cc-primaria); box-shadow: 0 0 0 3px var(--cc-primaria-fundo); }
    textarea::placeholder { color: var(--cc-texto-3); }
    .contador { position: absolute; right: 14px; bottom: -14px; font-size: 10.5px; color: var(--cc-texto-3); }
    .mencoes { position: absolute; left: 0; bottom: calc(100% + 6px); z-index: 8; width: min(320px, 100%); margin: 0; padding: 4px; list-style: none;
      border: 1px solid var(--cc-borda-forte); border-radius: 10px; background: var(--cc-superficie); box-shadow: var(--cc-sombra); }
    .mencoes li { display: flex; align-items: center; gap: 8px; padding: 7px 8px; border-radius: 6px; font-size: 13px; cursor: pointer; }
    .mencoes li span { color: var(--cc-texto-3); font-size: 12px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .mencoes li.ativa, .mencoes li:hover { background: var(--cc-superficie-2); }
    .mencoes i { width: 10px; height: 10px; border-radius: 50%; flex: none; }
    .enviar { flex: none; width: 40px; height: 40px; display: grid; place-items: center; border: 0; border-radius: 50%;
      background: var(--cc-primaria); color: #fff; cursor: pointer; }
    .enviar:hover:not(:disabled) { background: var(--cc-primaria-hover); }
    .enviar:disabled { background: var(--cc-superficie-2); color: var(--cc-texto-3); cursor: default; }
    .enviar.parar { background: var(--cc-erro); }
    button:focus-visible, .contexto:focus-within { outline: 2px solid var(--cc-foco); outline-offset: 2px; }
    .ressalva { margin: 6px 4px 0; font-size: 10.5px; line-height: 1.35; color: var(--cc-texto-3); text-align: center; }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `,
})
export class Compositor {
  protected store = inject(ChatStore);
  conversa = input.required<Conversa>();
  private campo = viewChild.required<ElementRef<HTMLTextAreaElement>>('campo');
  readonly limite = LIMITE;
  readonly ressalva = RESSALVA;

  texto = signal('');
  private consulta = signal<string | null>(null);
  ativa = signal(0);

  grupo = computed(() => this.conversa().participante === 'central');
  processando = computed(() => !!this.store.processando(this.conversa().id));
  destino = computed(() => (this.grupo() ? CENTRAL.curto : agente(this.conversa().participante)?.codinome ?? ''));
  sugestoes = computed(() => {
    if (!this.conversa().analise) return SUGESTOES_SEM_ANALISE;
    return this.grupo() ? CENTRAL.sugestoes : agente(this.conversa().participante)?.sugestoes ?? [];
  });
  opcoes = computed(() => {
    const q = this.consulta();
    return q === null || !this.grupo() ? [] : AGENTES.filter((a) => a.codinome.startsWith(q.toUpperCase()));
  });

  constructor() {
    // O rascunho é da conversa: trocar de conversa (ou de modo) traz o texto ainda não enviado.
    let atual = '';
    effect(() => {
      const c = this.conversa();
      if (c.id !== atual || (c.rascunho && c.rascunho !== this.texto())) {
        if (c.id !== atual || !this.texto()) this.texto.set(c.rascunho);
        atual = c.id;
        queueMicrotask(() => this.ajustarAltura());
      }
    });
  }

  digitar(valor: string) {
    this.texto.set(valor);
    this.store.rascunho(this.conversa().id, valor);
    this.ajustarAltura();
    const el = this.campo().nativeElement;
    const antes = valor.slice(0, el.selectionStart ?? valor.length);
    const m = /(?:^|\s)@([A-Za-z]*)$/.exec(antes);
    this.consulta.set(m ? m[1] : null);
    this.ativa.set(0);
  }

  tecla(ev: KeyboardEvent) {
    const opcoes = this.opcoes();
    if (opcoes.length && (ev.key === 'ArrowDown' || ev.key === 'ArrowUp')) {
      ev.preventDefault();
      this.ativa.set((this.ativa() + (ev.key === 'ArrowDown' ? 1 : -1) + opcoes.length) % opcoes.length);
      return;
    }
    if (opcoes.length && (ev.key === 'Enter' || ev.key === 'Tab')) {
      ev.preventDefault();
      this.mencionar(opcoes[this.ativa()]);
      return;
    }
    if (ev.key === 'Escape' && opcoes.length) {
      ev.stopPropagation();
      this.consulta.set(null);
      return;
    }
    if (ev.key === 'Enter' && !ev.shiftKey && !ev.isComposing) {
      ev.preventDefault();
      this.enviar();
    }
  }

  mencionar(a: Agente) {
    const el = this.campo().nativeElement;
    const pos = el.selectionStart ?? this.texto().length;
    const antes = this.texto().slice(0, pos).replace(/@([A-Za-z]*)$/, '@' + a.codinome + ' ');
    const novo = antes + this.texto().slice(pos);
    this.texto.set(novo);
    this.store.rascunho(this.conversa().id, novo);
    this.consulta.set(null);
    queueMicrotask(() => {
      el.focus();
      el.setSelectionRange(antes.length, antes.length);
    });
  }

  usarSugestao(s: string) {
    this.texto.set(s);
    this.enviar();
  }

  enviar() {
    const t = this.texto().trim();
    if (!t || this.processando()) return;
    this.texto.set('');
    this.consulta.set(null);
    void this.store.enviar(this.conversa().id, t);
    queueMicrotask(() => this.ajustarAltura());
  }

  nomeContexto() {
    const a = this.store.analise(this.conversa().analise);
    return a ? a.objeto.trim() : 'sem análise';
  }

  data(ts: number) {
    return new Date(ts * 1000).toLocaleDateString('pt-BR');
  }

  private ajustarAltura() {
    const el = this.campo()?.nativeElement;
    if (!el) return;
    el.style.height = 'auto';
    el.style.height = Math.min(160, el.scrollHeight + 2) + 'px';
  }
}
