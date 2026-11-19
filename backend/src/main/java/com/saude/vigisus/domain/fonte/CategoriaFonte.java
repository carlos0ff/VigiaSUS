package com.saude.vigisus.domain.fonte;

/**
 * Agrupamento temático das bases públicas catalogadas na plataforma.
 *
 * <p>A categoria organiza a Central de Fontes e permite filtrar o
 * Explorador de Dados sem depender do órgão responsável.</p>
 */
public enum CategoriaFonte {

    /** Portais agregadores de dados abertos do governo federal. */
    PORTAIS_CENTRAIS("Portais centrais de dados abertos"),

    /** Séries e estatísticas do Banco Central do Brasil. */
    BANCO_CENTRAL("Banco Central do Brasil"),

    /** Cadastros públicos da Receita Federal (CNPJ, Simples, estabelecimentos). */
    RECEITA_FEDERAL("Receita Federal"),

    /** Bases do Portal da Transparência e da CGU. */
    TRANSPARENCIA_CGU("Portal da Transparência / CGU"),

    /** Execução orçamentária e financeira do Tesouro Nacional. */
    TESOURO_NACIONAL("Tesouro Nacional / Finanças públicas"),

    /** Sistemas de informação em saúde do DATASUS e do Ministério da Saúde. */
    SAUDE_DATASUS("Saúde — DATASUS"),

    /** Microdados e repasses educacionais (INEP, FNDE). */
    EDUCACAO("Educação"),

    /** Dados eleitorais e partidários do TSE. */
    JUSTICA_ELEITORAL("Justiça Eleitoral — TSE"),

    /** Bases processuais e cadastrais do CNJ. */
    PODER_JUDICIARIO("Poder Judiciário — CNJ"),

    /** Dados ambientais relevantes para a vigilância em saúde. */
    MEIO_AMBIENTE("Meio ambiente"),

    /** Vínculos formais e movimentação do mercado de trabalho. */
    TRABALHO_EMPREGO("Trabalho e emprego"),

    /** Benefícios previdenciários e fundos de pensão. */
    PREVIDENCIA("Previdência e assistência social"),

    /** Demonstrações e negociações do mercado de capitais. */
    MERCADO_FINANCEIRO("Mercado financeiro"),

    /** Estatísticas nacionais e malhas territoriais do IBGE. */
    IBGE("IBGE — estatísticas nacionais"),

    /** Séries econômicas e indicadores sociais do Ipea. */
    IPEA("Ipea"),

    /** Infraestrutura logística e frota de veículos. */
    INFRAESTRUTURA("Infraestrutura e transportes"),

    /** Dados setoriais das agências reguladoras federais. */
    AGENCIAS_REGULADORAS("Agências reguladoras"),

    /** Malhas, imagens de satélite e cadastros georreferenciados. */
    GEOESPACIAL("Dados geoespaciais"),

    /** Publicações oficiais da União e dos estados. */
    DIARIOS_OFICIAIS("Diários oficiais"),

    /** APIs consolidadas do Gov.br Conecta. */
    APIS_GOVERNAMENTAIS("APIs governamentais consolidadas"),

    /** Estatísticas de criminalidade e ocorrências. */
    SEGURANCA_PUBLICA("Segurança pública"),

    /** Bases que não se enquadram nas demais categorias. */
    OUTROS("Outros");

    private final String rotulo;

    CategoriaFonte(String rotulo) 
    {
        this.rotulo = rotulo;
    }

    /**
     * @return nome legível da categoria, usado na interface
     */
    public String getRotulo() 
    {
        return rotulo;
    }
}
