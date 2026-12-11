package com.saude.vigisus.service.fonte;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class HttpPublico {
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(8L)).build();

    public static HttpResponse<byte[]> get(URI uri, int limite, int segundos) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(segundos)).header("Accept", "application/json").GET().build();
        CompletableFuture<HttpResponse<byte[]>> future = CLIENT.sendAsync(request, info -> new Limitado(limite));
        try {
            return future.get(segundos, TimeUnit.SECONDS);
        }
        catch (TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("A origem excedeu o prazo de " + segundos + " segundos. A conex\u00e3o foi cancelada.", e);
        }
        catch (ExecutionException e) {
            throw new IllegalStateException("N\u00e3o foi poss\u00edvel concluir a resposta da origem: " + e.getCause().getMessage(), e.getCause());
        }
        catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    private HttpPublico() {
    }

    private static final class Limitado
    implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> destino = HttpResponse.BodySubscribers.ofByteArray();
        private final int limite;
        private Flow.Subscription assinatura;
        private long tamanho;
        private boolean encerrado;

        Limitado(int limite) {
            this.limite = limite;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return this.destino.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription assinatura) {
            this.assinatura = assinatura;
            this.destino.onSubscribe(assinatura);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            if (this.encerrado) {
                return;
            }
            for (ByteBuffer buffer : buffers) {
                this.tamanho += (long)buffer.remaining();
            }
            if (this.tamanho > (long)this.limite) {
                this.encerrado = true;
                this.assinatura.cancel();
                this.destino.onError(new IllegalStateException("Resposta excedeu o limite de " + this.limite + " bytes"));
            } else {
                this.destino.onNext(buffers);
            }
        }

        @Override
        public void onError(Throwable erro) {
            if (!this.encerrado) {
                this.encerrado = true;
                this.destino.onError(erro);
            }
        }

        @Override
        public void onComplete() {
            if (!this.encerrado) {
                this.encerrado = true;
                this.destino.onComplete();
            }
        }
    }
}

