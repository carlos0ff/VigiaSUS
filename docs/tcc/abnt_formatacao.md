# Formatação ABNT NBR 14724:2011 — Guia Rápido

## Papel e margens

| Elemento | Valor |
|----------|-------|
| Papel | A4 (21 × 29,7 cm) |
| Margem superior | 3 cm |
| Margem esquerda | 3 cm |
| Margem inferior | 2 cm |
| Margem direita | 2 cm |

## Fonte e espaçamento

| Elemento | Fonte | Tamanho | Espaçamento |
|----------|-------|---------|-------------|
| Texto principal | Times New Roman ou Arial | 12 pt | 1,5 linha |
| Citações longas (> 3 linhas) | Mesma | 10 pt | Simples, recuo 4 cm |
| Notas de rodapé | Mesma | 10 pt | Simples |
| Títulos de seção | Mesma, **negrito** | 12 pt | 1,5 linha |
| Legendas de figuras/tabelas | Mesma | 10 pt | Simples |

## Numeração de páginas

- Contagem começa na folha de rosto (página 1), mas o número só **aparece** a partir da primeira página textual (Introdução)
- Localização: canto superior direito

## Citações (NBR 10520:2023)

**Citação direta curta** (até 3 linhas) — entre aspas no texto:
> Silva (2020, p. 45) afirma que "a corrupção em saúde pública reduz a efetividade dos gastos governamentais".

**Citação direta longa** (mais de 3 linhas) — parágrafo separado, recuo 4 cm, fonte 10 pt, sem aspas:
> A corrupção em saúde pública não apenas desvia recursos financeiros,
> mas compromete a confiança institucional e a qualidade dos serviços
> prestados à população mais vulnerável. (SILVA, 2020, p. 45)

**Citação indireta** (paráfrase):
> Segundo Silva (2020), os desvios em contratos de saúde impactam diretamente a mortalidade infantil.

## Referências (NBR 6023:2018)

**Livro:**
> SOBRENOME, Nome. **Título em negrito**: subtítulo. Edição. Local: Editora, Ano.

**Artigo em periódico:**
> SOBRENOME, Nome. Título do artigo. **Nome do Periódico**, Local, v. X, n. X, p. xx-xx, Ano.

**Documento eletrônico:**
> SOBRENOME, Nome. **Título**. Ano. Disponível em: <URL>. Acesso em: dia mês. ano.

**Lei:**
> BRASIL. **Lei n. XXXX, de dia de mês de ano**. Ementa. Diário Oficial da União, Brasília, dia mês ano.

## Converter este Markdown para ABNT

### Opção 1 — Pandoc + LaTeX (recomendado)
```bash
# Instalar pandoc e abnTeX2
sudo apt install pandoc texlive-full

# Gerar PDF
pandoc tcc_vigisus.md \
  -o tcc_vigisus.pdf \
  --pdf-engine=xelatex \
  -V geometry:top=3cm,bottom=2cm,left=3cm,right=2cm \
  -V fontsize=12pt \
  -V linestretch=1.5 \
  --from markdown
```

### Opção 2 — Word/LibreOffice
Copie o conteúdo do Markdown para o Word e aplique os estilos ABNT manualmente usando os valores desta tabela.

### Opção 3 — Overleaf com abnTeX2
Use o template **abnTeX2** no Overleaf (overleaf.com) e preencha com o conteúdo deste arquivo.
O abnTeX2 aplica todas as regras ABNT automaticamente.
