import { Component, computed, input, linkedSignal, output, signal } from '@angular/core';
import { Alerta, fontesDoCaso, Relatorio } from './investigacao-dados';

const moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const niveis: Record<string, string> = { critico: 'Crítico', alto: 'Alto', medio: 'Médio', baixo: 'Baixo' };
function nivel(a: Alerta) {
  const chave = (a.severidade || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
  return niveis[chave] || 'Sem nível';
}

@Component({
  selector: 'app-insights-publicos', standalone: true, templateUrl: './insights-publicos.html', styleUrl: './insights-publicos.css',
})
export class InsightsPublicos {
  relatorio = input.required<Relatorio>();
  localizar = output<string[]>(); verTempo = output<void>();
  filtro = linkedSignal(() => { this.relatorio(); return 'Todos'; });
  aberto = signal('');
  fontes = computed(() => fontesDoCaso(this.relatorio()));
  filtros = computed(() => {
    const alertas = this.relatorio().alertas;
    const contagens = new Map<string, number>();
    for (const a of alertas) contagens.set(nivel(a), (contagens.get(nivel(a)) || 0) + 1);
    return ['Todos','Crítico','Alto','Médio',...['Baixo','Sem nível'].filter(n => contagens.has(n))]
      .map(nome => ({ nome, qtd: nome === 'Todos' ? alertas.length : contagens.get(nome) || 0 }));
  });
  visiveis = computed(() => {
    const ordem = ['Crítico', 'Alto', 'Médio', 'Baixo', 'Sem nível'];
    return this.relatorio().alertas
      .filter(a => this.filtro() === 'Todos' || nivel(a) === this.filtro())
      .slice()
      .sort((a, b) => ordem.indexOf(nivel(a)) - ordem.indexOf(nivel(b)));
  });
  nivel = nivel;
  regra(tipo: string) { return tipo.replace(/_/g, ' ').toLocaleLowerCase('pt-BR'); }
  valor(valor: string | null) { return valor?.trim() && Number.isFinite(Number(valor)) ? moeda.format(Number(valor)) : null; }
  alternar(id: string) { this.aberto.update(atual => atual === id ? '' : id); }
}
