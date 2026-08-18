package com.saude.vigisus.client.cnes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Resposta da API CNES para um estabelecimento de saúde.
 *
 * <p>Mapeada diretamente do endpoint
 * {@code /cnes/estabelecimentos/{cnes}} da API de Dados Abertos do Ministério da Saúde.
 * Campos ausentes na resposta são desserializados como {@code null}.</p>
 *
 * @param codigo_cnes                                  código CNES de 7 dígitos
 * @param nome_fantasia                                nome fantasia do estabelecimento
 * @param nome_razao_social                            razão social
 * @param numero_cnpj                                  CNPJ com máscara
 * @param tipo_gestao                                  tipo de gestão (M = municipal, E = estadual, D = dupla)
 * @param descricao_esfera_administrativa              esfera administrativa (federal, estadual, municipal)
 * @param codigo_tipo_unidade                          código numérico do tipo de unidade conforme tabela CNES
 * @param codigo_cep_estabelecimento                   CEP
 * @param endereco_estabelecimento                     logradouro
 * @param numero_estabelecimento                       número do endereço
 * @param bairro_estabelecimento                       bairro
 * @param numero_telefone_estabelecimento              telefone de contato
 * @param estabelecimento_faz_atendimento_ambulatorial_sus indicador de atendimento SUS ambulatorial ("SIM"/"NÃO")
 * @param codigo_estabelecimento_saude                 código alternativo de identificação
 * @param codigo_uf                                    código IBGE da UF
 * @param codigo_municipio                             código IBGE do município
 * @param estabelecimento_possui_atendimento_hospitalar indicador de internação hospitalar
 * @param descricao_natureza_juridica_estabelecimento  natureza jurídica (ex.: fundação pública, empresa privada)
 * @param data_atualizacao                             data do último registro no CNES
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CnesResponse(
        Integer codigo_cnes,
        String nome_fantasia,
        String nome_razao_social,
        String numero_cnpj,
        String tipo_gestao,
        String descricao_esfera_administrativa,
        Integer codigo_tipo_unidade,
        String codigo_cep_estabelecimento,
        String endereco_estabelecimento,
        String numero_estabelecimento,
        String bairro_estabelecimento,
        String numero_telefone_estabelecimento,
        String estabelecimento_faz_atendimento_ambulatorial_sus,
        String codigo_estabelecimento_saude,
        Integer codigo_uf,
        Integer codigo_municipio,
        Integer estabelecimento_possui_atendimento_hospitalar,
        String descricao_natureza_juridica_estabelecimento,
        String data_atualizacao
) {}
