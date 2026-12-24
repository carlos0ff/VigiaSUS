package com.saude.vigisus.service.fonte;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;

class HttpPublicoTest {
    @Test void limitaBytesDuranteTransferencia() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            byte[] body="[123456789012345678901234567890]".getBytes();
            exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();
        });
        server.start();
        try {
            assertThrows(IllegalStateException.class,()->HttpPublico.get(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/"),5,5));
        } finally { server.stop(0); }
    }
    @Test void prazoAbrangeCorpoDepoisDosCabecalhos() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            try {
                exchange.sendResponseHeaders(200,10);exchange.getResponseBody().write('[');exchange.getResponseBody().flush();
                Thread.sleep(2500);
                exchange.getResponseBody().write("12345678]".getBytes());
            } catch(Exception ignored) { } finally { exchange.close(); }
        });
        server.start();
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(2),()->assertThrows(IllegalStateException.class,
                ()->HttpPublico.get(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/"),100,1)));
        } finally { server.stop(0); }
    }
}
