import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { moedaCompacta, moedaCompleta } from '../formato';

export interface VinculoContrato {
  orgao?: string;
  nomeOrgao?: string;
  fornecedor?: string;
  nome?: string;
  valor: number;
  critico: boolean;
}

export interface EscolhaRede {
  campo: 'orgao' | 'fornecedor';
  valor: string;
}

const LIMITE = 12;
const LINHA = 34;

/**
 * Rede bipartida órgão → fornecedor dos contratos carregados: espessura pelo valor somado,
 * traço tracejado em vermelho quando algum contrato do par tem risco elevado ou maior.
 * Cada nó é um botão que filtra o recorte pela entidade.
 */
@Component({
  selector: 'app-rede-vinculos',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (rede(); as r) {
      <div class="rede" [style.height.px]="r.altura">
        <svg class="arestas" [attr.viewBox]="'0 0 100 ' + r.altura" preserveAspectRatio="none" aria-hidden="true">
          @for (a of r.arestas; track a.chave) {
            <path [attr.d]="a.d" [attr.stroke-width]="a.espessura" vector-effect="non-scaling-stroke"
              [class.critica]="a.critico" [class.realce]="foco() && (foco() === a.de || foco() === a.para)"
              [class.apagada]="foco() && foco() !== a.de && foco() !== a.para" />
          }
        </svg>
        @for (n of r.orgaos; track n.id) {
          <button type="button" class="no esquerda" [style.top.px]="n.y" (mouseenter)="foco.set(n.id)" (mouseleave)="foco.set(null)"
            (focus)="foco.set(n.id)" (blur)="foco.set(null)" (click)="escolher.emit({ campo: 'orgao', valor: n.id })"
            [attr.aria-label]="'Filtrar pelo órgão ' + n.nome + ', ' + n.contratos + ' contratos, ' + n.textoCompleto"
            [attr.title]="n.nome + ' · ' + n.contratos + ' contratos · ' + n.textoCompleto">
            <span class="nome">{{ n.nome }}</span><span class="valor">{{ n.texto }}</span>
          </button>
        }
        @for (n of r.fornecedores; track n.id) {
          <button type="button" class="no direita" [style.top.px]="n.y" (mouseenter)="foco.set(n.id)" (mouseleave)="foco.set(null)"
            (focus)="foco.set(n.id)" (blur)="foco.set(null)" (click)="escolher.emit({ campo: 'fornecedor', valor: n.id })"
            [attr.aria-label]="'Filtrar pelo fornecedor ' + n.nome + ', ' + n.contratos + ' contratos, ' + n.textoCompleto"
            [attr.title]="n.nome + ' · ' + n.contratos + ' contratos · ' + n.textoCompleto">
            <span class="nome">{{ n.nome }}</span><span class="valor">{{ n.texto }}</span>
          </button>
        }
      </div>
      <div class="legenda">
        <span><i class="amostra"></i>Contrato entre órgão e fornecedor (espessura pelo valor)</span>
        <span><i class="amostra critica"></i>Par com contrato de risco elevado ou maior</span>
        @if (r.omitidos) { <span>{{ r.omitidos }} entidades menores omitidas</span> }
      </div>
    } @else {
      <p class="vazio">Nenhum vínculo entre órgão e fornecedor nos contratos carregados.</p>
    }
  `,
  styles: `
    :host { display: block; }
    .rede { position: relative; margin: 0 auto; max-width: 960px; }
    .arestas { position: absolute; inset: 0 30%; width: 40%; height: 100%; overflow: visible; }
    path { fill: none; stroke: var(--ci-serie-1); stroke-opacity: .45; transition: stroke-opacity .15s; }
    path.critica { stroke: var(--ci-risco-alto); stroke-dasharray: 5 3; stroke-opacity: .8; }
    path.realce { stroke-opacity: 1; }
    path.apagada { stroke-opacity: .1; }
    .no { position: absolute; display: flex; align-items: center; gap: 8px; width: 30%; height: 28px; padding: 0 8px;
      border: 1px solid var(--ci-borda); border-radius: 6px; background: var(--ci-superficie-2); color: var(--ci-texto);
      font: inherit; font-size: 12px; cursor: pointer; text-align: left; }
    .no:hover { border-color: var(--ci-texto-3); }
    .no:focus-visible { outline: 2px solid var(--ci-foco); outline-offset: 1px; }
    .esquerda { left: 0; border-left: 3px solid var(--ci-no-orgao); }
    .direita { right: 0; border-right: 3px solid var(--ci-no-fornecedor); flex-direction: row-reverse; text-align: right; }
    .nome { flex: 1; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .valor { color: var(--ci-texto-2); font-variant-numeric: tabular-nums; }
    .legenda { display: flex; flex-wrap: wrap; gap: 6px 18px; justify-content: center; margin-top: 12px; font-size: 12px; color: var(--ci-texto-2); }
    .legenda span { display: inline-flex; align-items: center; gap: 6px; }
    .amostra { width: 18px; border-top: 2px solid var(--ci-serie-1); }
    .amostra.critica { border-top: 2px dashed var(--ci-risco-alto); }
    .vazio { margin: 0; padding: 24px 0; font-size: 12px; color: var(--ci-texto-2); text-align: center; }
  `,
})
export class RedeVinculos {
  itens = input.required<VinculoContrato[]>();
  escolher = output<EscolhaRede>();
  foco = signal<string | null>(null);

  rede = computed(() => {
    const orgaos = new Map<string, { id: string; nome: string; valor: number; contratos: number }>();
    const fornecedores = new Map<string, { id: string; nome: string; valor: number; contratos: number }>();
    const pares = new Map<string, { de: string; para: string; valor: number; critico: boolean }>();
    for (const c of this.itens()) {
      if (!c.orgao || !c.fornecedor) continue;
      const v = Number.isFinite(c.valor) ? c.valor : 0;
      const o = orgaos.get(c.orgao) ?? { id: c.orgao, nome: c.nomeOrgao || c.orgao, valor: 0, contratos: 0 };
      o.valor += v; o.contratos++; orgaos.set(c.orgao, o);
      const f = fornecedores.get(c.fornecedor) ?? { id: c.fornecedor, nome: c.nome || c.fornecedor, valor: 0, contratos: 0 };
      f.valor += v; f.contratos++; fornecedores.set(c.fornecedor, f);
      const chave = c.orgao + '>' + c.fornecedor;
      const p = pares.get(chave) ?? { de: c.orgao, para: c.fornecedor, valor: 0, critico: false };
      p.valor += v; p.critico ||= c.critico; pares.set(chave, p);
    }
    if (!pares.size) return null;
    const ordenar = (m: Map<string, { valor: number; contratos: number }>) =>
      [...m.values()].sort((a, b) => b.valor - a.valor || b.contratos - a.contratos);
    const esquerda = ordenar(orgaos).slice(0, LIMITE) as { id: string; nome: string; valor: number; contratos: number }[];
    const direita = ordenar(fornecedores).slice(0, LIMITE) as { id: string; nome: string; valor: number; contratos: number }[];
    const altura = Math.max(esquerda.length, direita.length) * LINHA;
    const posicionar = (lista: typeof esquerda) => {
      const deslocamento = (altura - lista.length * LINHA) / 2;
      return lista.map((n, i) => ({
        ...n, y: deslocamento + i * LINHA, texto: moedaCompacta(n.valor), textoCompleto: moedaCompleta(n.valor),
      }));
    };
    const os = posicionar(esquerda), fs = posicionar(direita);
    const yO = new Map(os.map((n) => [n.id, n.y + 14])), yF = new Map(fs.map((n) => [n.id, n.y + 14]));
    const maximo = Math.max(1, ...[...pares.values()].map((p) => p.valor));
    const arestas = [...pares.values()]
      .filter((p) => yO.has(p.de) && yF.has(p.para))
      .map((p) => {
        const y1 = yO.get(p.de)!, y2 = yF.get(p.para)!;
        return {
          chave: p.de + '>' + p.para, de: p.de, para: p.para, critico: p.critico,
          d: `M0 ${y1} C50 ${y1} 50 ${y2} 100 ${y2}`, espessura: 1 + 4 * Math.sqrt(p.valor / maximo),
        };
      });
    return {
      altura, orgaos: os, fornecedores: fs, arestas,
      omitidos: orgaos.size - os.length + fornecedores.size - fs.length,
    };
  });
}
