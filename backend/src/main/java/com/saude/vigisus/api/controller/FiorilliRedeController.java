package com.saude.vigisus.api.controller;

import com.saude.vigisus.api.dto.fonte.FonteResumoResponse;
import com.saude.vigisus.api.dto.fonte.SincronizacaoResponse;
import com.saude.vigisus.repository.fonte.FonteDadosRepository;
import com.saude.vigisus.service.fonte.FiorilliPortais;
import com.saude.vigisus.service.fonte.FiorilliFila;
import com.saude.vigisus.service.fonte.SincronizacaoService;
import org.springframework.web.bind.annotation.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/fontes/fiorilli")
public class FiorilliRedeController {
    private final FonteDadosRepository fontes;
    private final SincronizacaoService sincronizacao;
    private final FiorilliFila fila;
    public FiorilliRedeController(FonteDadosRepository fontes,SincronizacaoService sincronizacao,FiorilliFila fila) {
        this.fontes=fontes; this.sincronizacao=sincronizacao;this.fila=fila;
    }
    public record CoberturaPortal(String id,String nome,List<String> entidades,String origem,String provedor,String uf,String diretorio,List<FonteResumoResponse> fontes) {}
    @GetMapping("/cobertura") public Map<String,Object> cobertura() {
        var portais=FiorilliPortais.carregar().stream().map(p->new CoberturaPortal(p.id(),p.nome(),p.entidades(),p.base(),p.provedor(),p.uf(),p.diretorio(),
            List.of("contratos","licitacoes").stream().flatMap(t->fontes.findByCodigo(p.codigo(t)).stream())
                .map(FonteResumoResponse::de).toList())).toList();
        long coletados=portais.stream().filter(p->p.fontes().stream().anyMatch(f->f.ultimaSincronizacao()!=null)).count();
        return Map.of("diretorio",FiorilliPortais.DIRETORIO,"portais",portais,"totalPortais",portais.size(),
            "portaisColetados",coletados,"fila",fila.resumo(),"nacional",fontes.findByCodigo("fiorilli-pncp-brasil").map(FonteResumoResponse::de).orElse(null),"limite","Consulta nacional Fiorilli pelo PNCP e coleta direta por instalação. Os portais locais ainda estão em mapeamento, sem alegação de cobertura integral.");
    }
    @PostMapping("/sincronizar") public Map<String,Object> sincronizar() {
        return Map.of("fontesEnfileiradas",fila.enfileirar(),"fila",fila.resumo());
    }
}
