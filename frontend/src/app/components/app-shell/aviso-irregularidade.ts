import { Component, DestroyRef, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';

interface AlertaNovo {
  id: number;
  titulo?: string;
  regraNome?: string;
  severidade: string;
  severidadeRotulo?: string;
  nomeLocalidade?: string;
  siglaUf?: string;
}

interface Aviso {
  chave: number;
  titulo: string;
  texto: string;
  severidade: string;
  rotulo: string;
  link: string[];
  params: Record<string, string>;
}

const CHAVE_ULTIMO = 'vigiasus.ultimoAlertaVisto';
const INTERVALO = 30_000;
const DURACAO = 12_000;
const MAXIMO = 3;

/**
 * Avisos de novas possíveis irregularidades encontradas pelo monitoramento
 * (GET /api/monitoramento/alertas/novos), no canto da tela. Na primeira visita só
 * registra o último alerta visto; depois avisa o que surgir. Pausa ao passar o mouse
 * ou focar, e some sozinho após 12 s.
 */
@Component({
  selector: 'app-aviso-irregularidade',
  imports: [RouterLink],
  template: `
    <div class="avisos" aria-live="polite" aria-relevant="additions">
      @for (a of avisos(); track a.chave) {
        <div class="aviso" role="status" [attr.data-severidade]="a.severidade"
             (mouseenter)="pausar(a.chave)" (mouseleave)="retomar(a.chave)"
             (focusin)="pausar(a.chave)" (focusout)="retomar(a.chave)">
          <span class="icone" aria-hidden="true">
            <svg viewBox="0 0 24 24"><path d="M12 9v4m0 4h.01M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z"/></svg>
          </span>
          <div class="corpo">
            <p class="titulo">{{ a.titulo }} <span class="selo">{{ a.rotulo }}</span></p>
            <p class="texto">{{ a.texto }}</p>
            <a class="ver" [routerLink]="a.link" [queryParams]="a.params" (click)="fechar(a.chave)">Ver alerta →</a>
          </div>
          <button type="button" class="fechar" aria-label="Fechar aviso" (click)="fechar(a.chave)">✕</button>
          <span class="tempo" aria-hidden="true"></span>
        </div>
      }
    </div>
  `,
  styles: `
    .avisos { position: fixed; right: 20px; bottom: 20px; z-index: 60; display: grid; gap: 10px; width: min(400px, calc(100vw - 32px)); }
    .aviso { position: relative; overflow: hidden; display: grid; grid-template-columns: auto 1fr auto; gap: 12px; padding: 14px 14px 16px;
      border-radius: 10px; background: var(--surface-2); color: var(--text); border: 1px solid var(--border-2);
      border-left: 4px solid #fb923c; box-shadow: 0 16px 40px rgba(0, 0, 0, 0.6); animation: entrar 0.25s ease-out; }
    .aviso[data-severidade='ALTA'] { border-left-color: #f87171; }
    .icone { width: 30px; height: 30px; border-radius: 8px; display: grid; place-items: center; background: rgba(251, 146, 60, 0.14); color: #fb923c; }
    .aviso[data-severidade='ALTA'] .icone { background: rgba(248, 113, 113, 0.14); color: #f87171; }
    .icone svg { width: 17px; height: 17px; fill: none; stroke: currentColor; stroke-width: 2; stroke-linecap: round; stroke-linejoin: round; }
    .corpo { min-width: 0; }
    .titulo { margin: 0; font: 600 14px/1.35 var(--fonte-titulo); display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
    .selo { font: 600 10.5px/1 var(--fonte-texto); text-transform: uppercase; letter-spacing: 0.04em; padding: 3px 6px; border-radius: 99px;
      border: 1px solid rgba(251, 146, 60, 0.45); color: #fb923c; }
    .aviso[data-severidade='ALTA'] .selo { border-color: rgba(248, 113, 113, 0.45); color: #f87171; }
    .texto { margin: 4px 0 8px; font-size: 13px; line-height: 1.45; color: var(--text-dim); display: -webkit-box; -webkit-line-clamp: 3;
      -webkit-box-orient: vertical; overflow: hidden; }
    .ver { font-size: 13px; font-weight: 600; color: var(--accent); text-decoration: none; }
    .ver:hover { text-decoration: underline; }
    .fechar { align-self: start; background: none; border: 0; color: var(--text-muted); font-size: 14px; padding: 2px 4px; border-radius: 5px; cursor: pointer; }
    .fechar:hover { color: var(--text); background: var(--surface-3); }
    :is(.ver, .fechar):focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
    .tempo { position: absolute; left: 0; bottom: 0; height: 3px; width: 100%; background: var(--primaria); transform-origin: left;
      animation: tempo 12s linear forwards; }
    .aviso:hover .tempo, .aviso:focus-within .tempo { animation-play-state: paused; }
    @keyframes entrar { from { opacity: 0; transform: translateY(12px); } }
    @keyframes tempo { to { transform: scaleX(0); } }
    @media (prefers-reduced-motion: reduce) { .aviso { animation: none; } }
  `,
})
export class AvisoIrregularidadeComponent {
  private http = inject(HttpClient);
  avisos = signal<Aviso[]>([]);
  private ultimoId: number | null = null;
  private temporizadores = new Map<number, { fim: number; restante: number; id?: ReturnType<typeof setTimeout> }>();
  private consultando = false;

  constructor() {
    try {
      const salvo = Number(localStorage.getItem(CHAVE_ULTIMO));
      if (Number.isFinite(salvo) && salvo > 0) this.ultimoId = salvo;
    } catch { /* sem armazenamento: começa do zero */ }
    this.consultar();
    const relogio = setInterval(() => {
      if (document.visibilityState === 'visible') this.consultar();
    }, INTERVALO);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(relogio);
      this.temporizadores.forEach(t => clearTimeout(t.id));
    });
  }

  private consultar() {
    if (this.consultando) return;
    this.consultando = true;
    const params: Record<string, string> = this.ultimoId != null ? { depoisDe: String(this.ultimoId) } : {};
    this.http.get<{ ultimoId: number; alertas: AlertaNovo[] }>('/api/monitoramento/alertas/novos', { params })
      .pipe(catchError(() => of(null)))
      .subscribe(r => {
        this.consultando = false;
        if (!r) return;
        const primeira = this.ultimoId == null;
        this.ultimoId = r.ultimoId;
        try { localStorage.setItem(CHAVE_ULTIMO, String(r.ultimoId)); } catch { /* ignora */ }
        if (!primeira && r.alertas.length) this.mostrar(r.alertas);
      });
  }

  private mostrar(alertas: AlertaNovo[]) {
    if (alertas.length > MAXIMO) {
      const altas = alertas.filter(a => a.severidade === 'ALTA').length;
      this.adicionar({
        chave: alertas[alertas.length - 1].id,
        titulo: alertas.length + ' possíveis irregularidades identificadas',
        texto: (altas ? altas + ' de severidade alta. ' : '') + 'O monitoramento encontrou novos sinais para investigar.',
        severidade: altas ? 'ALTA' : 'MEDIA', rotulo: 'Novos', link: ['/app/alertas'], params: {},
      });
      return;
    }
    for (const a of alertas) {
      const local = [a.nomeLocalidade, a.siglaUf].filter(Boolean).join(' · ');
      this.adicionar({
        chave: a.id, titulo: 'Possível irregularidade' + (local ? ' em ' + local : ''),
        texto: a.titulo || a.regraNome || '', severidade: a.severidade, rotulo: a.severidadeRotulo || a.severidade,
        link: ['/app/alertas'], params: { alerta: String(a.id), situacao: '' },
      });
    }
  }

  private adicionar(aviso: Aviso) {
    this.avisos.update(lista => [...lista.filter(a => a.chave !== aviso.chave), aviso].slice(-MAXIMO));
    this.agendar(aviso.chave, DURACAO);
  }

  private agendar(chave: number, ms: number) {
    this.temporizadores.set(chave, { fim: Date.now() + ms, restante: ms, id: setTimeout(() => this.fechar(chave), ms) });
  }

  pausar(chave: number) {
    const t = this.temporizadores.get(chave);
    if (!t?.id) return;
    clearTimeout(t.id);
    t.restante = Math.max(1500, t.fim - Date.now());
    t.id = undefined;
  }

  retomar(chave: number) {
    const t = this.temporizadores.get(chave);
    if (t && !t.id) this.agendar(chave, t.restante);
  }

  fechar(chave: number) {
    clearTimeout(this.temporizadores.get(chave)?.id);
    this.temporizadores.delete(chave);
    this.avisos.update(lista => lista.filter(a => a.chave !== chave));
  }
}
