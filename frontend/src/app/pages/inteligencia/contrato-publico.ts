import { Component, computed, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { dataPublica, nomeContrato, Registro } from './investigacao-dados';

export const moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });

export function fichaContrato(r: Registro) {
  const id = r.contrato || r.registro;
  const numero = r.fonte === 'pncp' && /^([A-Z0-9]{12}\d{2})-2-(\d+)\/(\d{4})$/i.exec(id);
  const fonte =
    r.fonte === 'pncp'
      ? 'Portal Nacional de Contratações Públicas'
      : r.fonte === 'transparencia'
        ? 'Portal da Transparência'
        : r.fonte;
  const url = numero
    ? 'https://pncp.gov.br/app/contratos/' + numero[1] + '/' + numero[3] + '/' + Number(numero[2])
    : r.fonte === 'transparencia' && /^\d+$/.test(id)
      ? 'https://portaldatransparencia.gov.br/contratos/' + id
      : null;
  const valor = r.valor?.trim();
  const data = r.data?.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  const campos = [
    {
      nome: 'Órgão contratante',
      texto: r.nomeOrgao || (r.orgao ? 'Código do órgão ' + r.orgao : 'Não informado'),
    },
    {
      nome: 'Fornecedor',
      texto: r.nome || (r.fornecedor ? 'Identificação ' + r.fornecedor : 'Não informado'),
    },
    {
      nome: 'Valor contratado',
      texto:
        valor && Number.isFinite(Number(valor)) ? moeda.format(Number(valor)) : 'Não informado',
    },
    {
      nome: r.fonte === 'pncp' ? 'Data de publicação' : 'Data do registro',
      texto: data ? [data[3], data[2], data[1]].join('/') : 'Não informada',
    },
  ];
  const rota = numero
    ? ['/app/investigacao/contratos', numero[1], numero[3], String(Number(numero[2]))]
    : ['/app/investigacao/contratos/registro', r.fonte, id];
  return {
    id,
    rota,
    numero: nomeContrato(id).replace(/^Contrato /, ''),
    objeto: r.descricao || 'Objeto não informado pela fonte.',
    campos,
    fonte,
    url,
  };
}

export function objetoLegivel(texto: string) {
  if (texto !== texto.toLocaleUpperCase('pt-BR')) return texto;
  return texto
    .toLocaleLowerCase('pt-BR')
    .replace(/(^|[.!?]\s+)(\p{L})/gu, (_, a, b) => a + b.toUpperCase())
    .replace(/\b(sus|cnpj|cpf|pncp|ubs|ti|uti|cnes|uf|anvisa|hnbra)\b/gi, (v) => v.toUpperCase());
}
@Component({
  selector: 'app-contrato-publico',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './contrato-publico.html',
  styles: [
    `
      article {
        border: 1px solid var(--border);
        background: var(--surface-2);
        border-radius: 8px;
        padding: 16px;
        overflow-wrap: anywhere;
      }
      header,
      .links {
        display: flex;
        align-items: center;
        gap: 8px;
        flex-wrap: wrap;
      }
      .badge {
        color: var(--contrato, #34d399);
        background: #19332d;
        padding: 2px 8px;
        border-radius: 4px;
        font-size: 11px;
      }
      small,
      dt,
      .status {
        color: var(--text-muted);
        font-size: 12px;
      }
      h3 {
        margin: 8px 0;
        font-size: 20px;
        font-weight: 650;
      }
      .valor {
        display: block;
        font-size: clamp(23px, 2.4vw, 36px);
        font-weight: 650;
        line-height: 1.2;
        font-variant-numeric: tabular-nums;
      }
      dl {
        display: grid;
        grid-template-columns: repeat(auto-fit, minmax(min(100%, 155px), 1fr));
        gap: 12px;
        margin: 16px 0;
      }
      dd {
        margin: 2px 0;
      }
      code {
        font-size: 12px;
      }
      button,
      a {
        color: var(--link, #8ab7ff);
      }
      button {
        margin-left: 6px;
        font-size: 12px;
        cursor: pointer;
      }
      details {
        border-top: 1px solid var(--border);
        padding: 12px 0;
      }
      summary {
        cursor: pointer;
        font-weight: 600;
      }
      summary small {
        font-weight: 400;
        margin-left: 6px;
      }
      p {
        margin-top: 8px;
        line-height: 1.65;
      }
      .links {
        font-size: 13px;
        justify-content: space-between;
      }
      .links a {
        text-decoration: underline;
        text-underline-offset: 3px;
      }
    `,
  ],
})
export class ContratoPublico {
  registro = input.required<Registro>();
  caso = input<string | undefined>();
  pagina = input(false);
  ficha = computed(() => fichaContrato(this.registro()));
  copiado = signal('');
  objetoLegivel = objetoLegivel;
  data = dataPublica;
  async copiar() {
    try {
      await navigator.clipboard.writeText(this.ficha().id);
      this.copiado.set('Copiado');
    } catch {
      this.copiado.set('Selecione o identificador e copie.');
    }
  }
}
