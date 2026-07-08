package com.winning.ihs.agentrt.rag.ingest;

import com.sun.net.httpserver.HttpServer;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PaddleOcrVlEngineTest {

    @Test
    void structuredRegionsBuildBlocksInReadingOrder() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", exchange -> {
            byte[] body = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/parse-stream", exchange -> {
            String body = "{\"type\":\"job.completed\",\"pageCount\":1,\"imageDir\":\"/tmp/out\","
                    + "\"pages\":[{\"page\":1,\"markdown\":\"\",\"images\":[],"
                    + "\"regions\":["
                    + "{\"regionId\":\"page_1_r0\",\"label\":\"title\",\"bbox\":[10,10,100,30],\"score\":0.95,\"readingOrderIndex\":0,\"text\":\"Heading\",\"cropPath\":\"page_1/crops/r0.png\"},"
                    + "{\"regionId\":\"page_1_r1\",\"label\":\"text\",\"bbox\":[10,40,200,100],\"score\":0.92,\"readingOrderIndex\":1,\"text\":\"Hello world\",\"cropPath\":\"page_1/crops/r1.png\"},"
                    + "{\"regionId\":\"page_1_r2\",\"label\":\"figure\",\"bbox\":[10,110,200,200],\"score\":0.88,\"readingOrderIndex\":2,\"cropPath\":\"page_1/imgs/crop_img.jpg\"}"
                    + "],"
                    + "\"ledger\":{\"detected\":3,\"recognized\":3,\"dropped\":[],\"status\":\"OK\"}}]}\n";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            PaddleOcrVlEngine engine = new PaddleOcrVlEngine("http://127.0.0.1:" + server.getAddress().getPort(), 5, 1);

            var artifact = engine.parse("x".getBytes(StandardCharsets.UTF_8), "x.png", "image/png", Map.of("docId", "doc-1"));

            assertThat(artifact.blocks()).extracting(DocumentBlock::type).containsExactly(
                    DocumentBlock.BlockType.HEADING,
                    DocumentBlock.BlockType.TEXT,
                    DocumentBlock.BlockType.IMAGE
            );
            assertThat(artifact.blocks().get(2).assetPath()).isEqualTo("page_1/imgs/crop_img.jpg");
            assertThat(artifact.blocks().get(2).bbox()).containsExactly(10.0, 110.0, 200.0, 200.0);
            assertThat(artifact.rawJsonPath()).contains("res.json");
        } finally {
            server.stop(0);
        }
    }
}
