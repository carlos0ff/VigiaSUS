# Descoberta pública da rede Fiorilli

Requer Python 3 e requests. Execute `python3 tools/fiorilli/discover_brasil.py` e depois `python3 tools/fiorilli/validate_brasil.py`. A descoberta começa na relação oficial dos representantes e segue links públicos de diretórios e sites governamentais. Respostas de diretório são armazenadas em cache local para evitar tráfego repetido. Exclua somente esse cache se precisar de uma descoberta inteiramente atualizada.

O resultado `fiorilli-portais.json` é candidato à revisão: referências de origem, erros e estado da compatibilidade são preservados. Não publique um endereço como coletado só por tê-lo descoberto. Confira identidade, UF e formato antes de atualizar o manifesto em `backend/src/main/resources/catalogo/fiorilli-portais.json` e as linhas correspondentes de `fontes.csv`. A fila nacional e o cadastro dos adaptadores leem o manifesto no próximo início do backend.

Este processo não consulta sistemas autenticados e não varre portas. O escopo é nacional, mas a ausência de um cliente nas páginas públicas impede alegar uma relação completa de todas as instalações Fiorilli.
