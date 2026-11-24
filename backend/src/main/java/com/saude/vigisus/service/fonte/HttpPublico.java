package com.saude.vigisus.service.fonte;

import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;

/** Cliente compartilhado, com limite de bytes durante a leitura e prazo para a resposta inteira. */
public final class HttpPublico {
    private static final HttpClient CLIENT=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(8)).build();
    public static HttpResponse<byte[]> get(URI uri,int limite,int segundos) throws Exception {
        var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(segundos))
            .header("Accept","application/json").GET().build();
        var future=CLIENT.sendAsync(request,info->new Limitado(limite));
        try {
            return future.get(segundos,TimeUnit.SECONDS);
        } catch(TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("A origem excedeu o prazo de "+segundos+" segundos. A conexão foi cancelada.",e);
        } catch(ExecutionException e) {
            throw new IllegalStateException("Não foi possível concluir a resposta da origem: "+e.getCause().getMessage(),e.getCause());
        } catch(InterruptedException e) {
            future.cancel(true);Thread.currentThread().interrupt();throw e;
        }
    }
    private static final class Limitado implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> destino=HttpResponse.BodySubscribers.ofByteArray();
        private final int limite;
        private Flow.Subscription assinatura;
        private long tamanho;
        private boolean encerrado;
        Limitado(int limite) { this.limite=limite; }
        @Override public CompletionStage<byte[]> getBody() { return destino.getBody(); }
        @Override public void onSubscribe(Flow.Subscription assinatura) { this.assinatura=assinatura;destino.onSubscribe(assinatura); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            if(encerrado) return;
            for(var buffer:buffers) tamanho+=buffer.remaining();
            if(tamanho>limite) {
                encerrado=true;assinatura.cancel();destino.onError(new IllegalStateException("Resposta excedeu o limite de "+limite+" bytes"));
            } else destino.onNext(buffers);
        }
        @Override public void onError(Throwable erro) { if(!encerrado) { encerrado=true;destino.onError(erro); } }
        @Override public void onComplete() { if(!encerrado) { encerrado=true;destino.onComplete(); } }
    }
    private HttpPublico() {}
}
