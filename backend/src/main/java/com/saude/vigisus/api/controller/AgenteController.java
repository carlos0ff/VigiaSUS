package com.saude.vigisus.api.controller;

import com.saude.vigisus.domain.agente.CicloAgente;
import com.saude.vigisus.domain.agente.TipoCiclo;
import com.saude.vigisus.service.agente.AgenteInteligencia;
import com.saude.vigisus.service.agente.PainelAgente;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping(value={"/api/agente"})
public class AgenteController {
    private static final Logger log = LoggerFactory.getLogger(AgenteController.class);
    private static final long VIDA_CONEXAO_MS = 1800000L;
    private final AgenteInteligencia agente;
    private final PainelAgente painel;
    private final List<SseEmitter> ouvintes = new CopyOnWriteArrayList<SseEmitter>();

    public AgenteController(AgenteInteligencia agente, PainelAgente painel) {
        this.agente = agente;
        this.painel = painel;
    }

    @GetMapping(value={"/painel"})
    public PainelAgente.Painel painel() {
        return this.painel.painel();
    }

    @GetMapping(value={"/ciclos"})
    public List<PainelAgente.Ciclo> ciclos(@RequestParam(defaultValue="50") int limite) {
        return this.painel.historico(limite);
    }

    @PostMapping(value={"/pausar"})
    public PainelAgente.Atividade pausar(@RequestBody(required=false) Map<String, String> corpo) {
        this.agente.pausar(corpo == null ? null : corpo.get("motivo"));
        return this.painel.atividade();
    }

    @PostMapping(value={"/retomar"})
    public PainelAgente.Atividade retomar() {
        this.agente.retomar();
        return this.painel.atividade();
    }

    @PostMapping(value={"/executar"})
    public ResponseEntity<?> executar(@RequestParam(defaultValue="CONTINUO") String tipo) {
        TipoCiclo t;
        try {
            t = TipoCiclo.valueOf(tipo.toUpperCase());
        }
        catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("erro", "Tipo de ciclo desconhecido: " + tipo));
        }
        if (!this.agente.habilitado()) {
            return ResponseEntity.status(409).body(Map.of("erro", "O agente est\u00e1 desabilitado neste ambiente."));
        }
        if (this.agente.estado().isPausado()) {
            return ResponseEntity.status(409).body(Map.of("erro", "O agente est\u00e1 pausado. Retome antes de executar."));
        }
        Optional<CicloAgente> ciclo = this.agente.iniciar(t, "MANUAL");
        if (ciclo.isPresent()) {
            return ResponseEntity.accepted().body(Map.of("cicloId", ciclo.get().getId(), "mensagem", ciclo.get().getFontesDisparadas() + " ingest\u00f5es disparadas."));
        }
        return t == TipoCiclo.SEMANAL ? ResponseEntity.status(409).body(Map.of("erro", "J\u00e1 existe uma varredura semanal em andamento.")) : ResponseEntity.ok(Map.of("mensagem", "Nenhuma fonte com prazo vencido ou retentativa liberada agora; nada foi disparado."));
    }

    @GetMapping(value={"/atividade"}, produces={"text/event-stream"})
    public SseEmitter atividade() {
        SseEmitter emitter = new SseEmitter(1800000L);
        this.ouvintes.add(emitter);
        emitter.onCompletion(() -> this.ouvintes.remove(emitter));
        emitter.onTimeout(() -> this.ouvintes.remove(emitter));
        emitter.onError(e -> this.ouvintes.remove(emitter));
        try {
            emitter.send(SseEmitter.event().name("atividade").data(this.painel.atividade()));
        }
        catch (IOException e2) {
            this.ouvintes.remove(emitter);
        }
        return emitter;
    }

    @Scheduled(fixedDelay=3000L, initialDelay=5000L)
    public void transmitir() {
        PainelAgente.Atividade atual;
        if (this.ouvintes.isEmpty()) {
            return;
        }
        try {
            atual = this.painel.atividade();
        }
        catch (Exception e) {
            log.warn("Atividade do agente indispon\u00edvel: {}", (Object)e.getMessage());
            return;
        }
        for (SseEmitter emitter : this.ouvintes) {
            try {
                emitter.send(SseEmitter.event().name("atividade").data(atual));
            }
            catch (Exception e) {
                this.ouvintes.remove(emitter);
            }
        }
    }
}

