import { Component, computed, input } from '@angular/core';

export const rotaInvestigacao = '/app/investigacao';
export const chamadaPesquisa = 'Para pesquisa, consulte a fonte oficial em:';

export function urlPesquisa(id: string) {
  const url = new URL(rotaInvestigacao, 'http://vigiasus.localhost');
  url.searchParams.set('caso', id);
  return url.href;
}

@Component({
  selector: 'app-link-pesquisa-caso',
  template: `<span>{{ chamada }} <a [href]="url()">{{ url() }}</a></span>`,
  styles: [`:host{display:block;max-width:100%;font-size:13px;overflow-wrap:anywhere}a{color:var(--link,#8ab7ff);text-decoration:underline}`],
})
export class LinkPesquisaCaso {
  id = input.required<string>();
  chamada = chamadaPesquisa;
  url = computed(() => urlPesquisa(this.id()));
}
