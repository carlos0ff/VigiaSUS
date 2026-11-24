import {
  Component,
  computed,
  effect,
  ElementRef,
  input,
  output,
  signal,
  untracked,
  viewChildren,
} from '@angular/core';
import { ContratoPublico, moeda } from './contrato-publico';
import { Alerta, dataPublica, Evidencia, nomeContrato, Registro } from './investigacao-dados';

interface Evento {
  id: string;
  tipo: string;
  dia: string;
  titulo: string;
  fornecedor: string;
  valor?: string | null;
  fonte: string;
  registro?: Registro;
  alerta?: Alerta;
}
@Component({
  selector: 'app-eventos-publicos',
  standalone: true,
  imports: [ContratoPublico],
  templateUrl: './eventos-publicos.html',
  styleUrl: './eventos-publicos.css',
})
export class EventosPublicos {
  registros = input.required<Registro[]>();
  evidencias = input.required<Evidencia[]>();
  alertas = input<Alerta[]>([]);
  selecionado = input('');
  caso = input<string | undefined>();
  selecionar = output<string>();
  compacta = signal(false);
  tipo = signal('');
  de = signal('');
  ate = signal('');
  fornecedor = signal('');
  fechados = signal(new Set<string>());
  aberto = signal('');
  elementos = viewChildren<ElementRef<HTMLElement>>('evento');
  data = dataPublica;
  moeda = moeda;
  eventos = computed(() => {
    const lista: Evento[] = this.registros().map((r) => ({
      id: r.id,
      tipo: r.tipo,
      dia: r.data || '',
      titulo:
        r.tipo === 'CONTRATO' ? nomeContrato(r.contrato || r.registro) : r.descricao || r.registro,
      fornecedor: r.nome || r.fornecedor || '',
      valor: r.valor,
      fonte: r.fonte,
      registro: r,
    }));
    for (const a of this.alertas()) {
      const doc = this.registros().find((r) => a.documentos.includes(r.id));
      lista.push({
        id: a.id,
        tipo: 'ALERTA',
        dia: '',
        titulo: a.descricao,
        fornecedor: doc?.nome || '',
        valor: a.valor,
        fonte: a.fontes.join(' · '),
        alerta: a,
      });
    }
    return lista;
  });
  tipos = computed(() => [...new Set(this.eventos().map((e) => e.tipo))].sort());
  grupos = computed(() => {
    const grupos = new Map<string, Evento[]>(),
      q = this.fornecedor().trim().toLowerCase();
    for (const e of this.eventos()) {
      if (
        (this.tipo() && e.tipo !== this.tipo()) ||
        (this.de() && (!e.dia || e.dia < this.de())) ||
        (this.ate() && (!e.dia || e.dia > this.ate())) ||
        (q && !(e.fornecedor + ' ' + (e.registro?.fornecedor || '')).toLowerCase().includes(q))
      )
        continue;
      const dia = grupos.get(e.dia) || [];
      dia.push(e);
      grupos.set(e.dia, dia);
    }
    return [...grupos].sort(([a], [b]) => (a || '9999').localeCompare(b || '9999'));
  });
  maior = computed(() => Math.max(1, ...this.grupos().map(([, items]) => items.length)));
  constructor() {
    effect((onCleanup) => {
      const id = this.selecionado();
      if (!id) return;
      const evento = this.eventos().find((e) => e.id === id);
      if (!evento) return;
      untracked(() => {
        const s = new Set(this.fechados());
        s.delete(evento.dia);
        this.fechados.set(s);
      });
      const frame = requestAnimationFrame(() =>
        this.elementos()
          .find((el) => el.nativeElement.dataset['id'] === id)
          ?.nativeElement.scrollIntoView({ block: 'nearest' }),
      );
      onCleanup(() => cancelAnimationFrame(frame));
    });
  }
  grupo(d: string) {
    const s = new Set(this.fechados());
    if (!s.delete(d)) s.add(d);
    this.fechados.set(s);
  }
  abrir(e: Evento) {
    const novo = this.aberto() !== e.id;
    this.aberto.set(novo ? e.id : '');
    if (novo) {
      const id = e.registro?.id || e.alerta?.documentos[0];
      if (id) this.selecionar.emit(id);
    }
  }
  icone(t: string) {
    return (
      (
        { CONTRATO: '▤', ADITIVO: '＋', PUBLICACAO: '◷', SANCAO: '⚖', ALERTA: '⚑' } as Record<
          string,
          string
        >
      )[t] || '◆'
    );
  }
  origem(id: string) {
    return this.evidencias().find((e) => e.id === id)?.origem;
  }
}
