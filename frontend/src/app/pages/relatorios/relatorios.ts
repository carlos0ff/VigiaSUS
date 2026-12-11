import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  FormatoExportacao,
  Relatorio,
  RelatorioGerado,
  RelatorioService,
} from '../../services/relatorio.service';
import { Indicador, IndicadorService, Localidade } from '../../services/indicador.service';

/** Campos do formulário de criação. */
interface Formulario {
  codigo: string;
  titulo: string;
  descricao: string;
  indicadorCodigo: string;
  siglaUf: string;
  periodoInicio: string;
  periodoFim: string;
  usarPerCapita: boolean;
  observacoes: string;
}

/**
 * Relatórios analíticos: definição, pré-visualização e exportação.
 *
 * A prévia mostra procedência, metodologia e limitações acima da tabela, na
 * mesma ordem em que aparecem no PDF. Quem confere na tela antes de exportar
 * vê o documento que vai circular, não só os números.
 */
@Component({
  selector: 'app-relatorios',
  imports: [FormsModule],
  templateUrl: './relatorios.html',
})
export class RelatoriosComponent implements OnInit {
  private service = inject(RelatorioService);
  private indicadorService = inject(IndicadorService);

  relatorios = signal<Relatorio[]>([]);
  indicadores = signal<Indicador[]>([]);
  ufs = signal<Localidade[]>([]);
  formatos = signal<FormatoExportacao[]>([]);

  carregando = signal(true);
  backendOffline = signal(false);

  previa = signal<RelatorioGerado | null>(null);
  carregandoPrevia = signal(false);
  relatorioAberto = signal<string | null>(null);

  exportando = signal<string | null>(null);
  mensagem = signal<{ texto: string; ok: boolean } | null>(null);

  mostrarFormulario = signal(false);
  salvando = signal(false);

  formulario = signal<Formulario>(this.formularioVazio());

  /** Períodos do indicador escolhido, para os seletores de recorte. */
  periodosDoIndicador = computed(() => {
    const codigo = this.formulario().indicadorCodigo;
    return this.indicadores().find(i => i.codigo === codigo)?.periodos ?? [];
  });

  /** Só oferece a taxa por habitante quando o indicador a admite. */
  indicadorAdmitePerCapita = computed(() => {
    const codigo = this.formulario().indicadorCodigo;
    return this.indicadores().find(i => i.codigo === codigo)?.admitePerCapita ?? false;
  });

  /** Linhas exibidas na prévia; o restante fica para o arquivo exportado. */
  readonly maxLinhasPrevia = 50;

  linhasVisiveis = computed(() => this.previa()?.linhas.slice(0, this.maxLinhasPrevia) ?? []);

  ngOnInit(): void {
    this.indicadorService.listar().subscribe(indicadores => this.indicadores.set(indicadores));
    this.indicadorService.ufs().subscribe(ufs => this.ufs.set(ufs));
    this.service.formatos().subscribe(formatos => this.formatos.set(formatos));
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);

    this.service.listar().subscribe(relatorios => {
      this.relatorios.set(relatorios);
      this.backendOffline.set(relatorios.length === 0 && this.indicadores().length === 0);
      this.carregando.set(false);
    });
  }

  /** Abre ou fecha a prévia de um relatório, montando-a sob demanda. */
  alternarPrevia(relatorio: Relatorio): void {
    if (this.relatorioAberto() === relatorio.codigo) {
      this.relatorioAberto.set(null);
      this.previa.set(null);
      return;
    }

    this.relatorioAberto.set(relatorio.codigo);
    this.previa.set(null);
    this.carregandoPrevia.set(true);

    this.service.previa(relatorio.codigo).subscribe(previa => {
      this.previa.set(previa);
      this.carregandoPrevia.set(false);
    });
  }

  /** Baixa o arquivo no formato pedido. */
  exportar(relatorio: Relatorio, formato: FormatoExportacao, evento: Event): void {
    evento.stopPropagation();
    this.exportando.set(relatorio.codigo + formato);
    this.mensagem.set(null);

    this.service.exportar(relatorio.codigo, formato).subscribe({
      next: blob => {
        this.exportando.set(null);
        this.baixar(blob, `${relatorio.codigo}.${formato.toLowerCase()}`);
      },
      error: () => {
        this.exportando.set(null);
        this.mensagem.set({ texto: 'Não foi possível gerar o arquivo.', ok: false });
      },
    });
  }

  /** Dispara o download no navegador a partir do blob recebido. */
  private baixar(blob: Blob, nome: string): void {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = nome;
    link.click();
    // Sem o revoke, cada exportação deixaria o blob retido em memória.
    URL.revokeObjectURL(url);
  }

  abrirFormulario(): void {
    this.formulario.set(this.formularioVazio());
    this.mostrarFormulario.set(true);
    this.mensagem.set(null);
  }

  fecharFormulario(): void {
    this.mostrarFormulario.set(false);
  }

  atualizarCampo<K extends keyof Formulario>(campo: K, valor: Formulario[K]): void {
    this.formulario.update(f => ({ ...f, [campo]: valor }));
  }

  /** Salva a definição e recarrega a lista. */
  salvar(): void {
    const f = this.formulario();

    if (!f.codigo.trim() || !f.titulo.trim() || !f.indicadorCodigo) {
      this.mensagem.set({ texto: 'Código, título e indicador são obrigatórios.', ok: false });
      return;
    }

    this.salvando.set(true);

    this.service
      .criar({
        codigo: f.codigo.trim(),
        titulo: f.titulo.trim(),
        descricao: f.descricao.trim() || undefined,
        indicadorCodigo: f.indicadorCodigo,
        siglaUf: f.siglaUf || undefined,
        periodoInicio: f.periodoInicio || undefined,
        periodoFim: f.periodoFim || undefined,
        usarPerCapita: f.usarPerCapita && this.indicadorAdmitePerCapita(),
        observacoes: f.observacoes.trim() || undefined,
      })
      .subscribe({
        next: () => {
          this.salvando.set(false);
          this.mostrarFormulario.set(false);
          this.mensagem.set({ texto: 'Relatório criado.', ok: true });
          this.carregar();
        },
        error: () => {
          this.salvando.set(false);
          this.mensagem.set({
            texto: 'Não foi possível criar. Verifique se o código já está em uso.',
            ok: false,
          });
        },
      });
  }

  /** Remove uma definição salva. */
  remover(relatorio: Relatorio, evento: Event): void {
    evento.stopPropagation();

    this.service.remover(relatorio.codigo).subscribe({
      next: () => {
        if (this.relatorioAberto() === relatorio.codigo) {
          this.relatorioAberto.set(null);
          this.previa.set(null);
        }
        this.mensagem.set({ texto: 'Relatório removido.', ok: true });
        this.carregar();
      },
      error: () =>
        this.mensagem.set({ texto: 'Não foi possível remover o relatório.', ok: false }),
    });
  }

  /** Valor da linha conforme a base do relatório, como nos arquivos exportados. */
  valorDaLinha(valor: number, porHabitante: number | null): number | null {
    return this.previa()?.perCapita ? porHabitante : valor;
  }

  formatarValor(valor: number | null): string {
    if (valor === null || valor === undefined) return '—';
    const casas = Math.abs(valor) < 100 ? 2 : 0;
    return valor.toLocaleString('pt-BR', {
      minimumFractionDigits: casas,
      maximumFractionDigits: casas,
    });
  }

  formatarData(iso: string | null): string {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('pt-BR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  }

  private formularioVazio(): Formulario {
    return {
      codigo: '',
      titulo: '',
      descricao: '',
      indicadorCodigo: '',
      siglaUf: '',
      periodoInicio: '',
      periodoFim: '',
      usarPerCapita: false,
      observacoes: '',
    };
  }
}
