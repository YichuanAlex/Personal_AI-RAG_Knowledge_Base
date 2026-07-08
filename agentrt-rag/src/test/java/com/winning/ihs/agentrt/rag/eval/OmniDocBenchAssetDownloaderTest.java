package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class OmniDocBenchAssetDownloaderTest {
    private static final ObjectMapper mapper = new ObjectMapper();

    @Test
    void downloadImagesForConvertedGoldenWhenConfigured() throws Exception {
        String goldenDirProp = System.getProperty("omnidocbench.goldenDir");
        String outputDirProp = System.getProperty("omnidocbench.assetDir");
        String baseUrl = System.getProperty("omnidocbench.baseUrl", "https://hf-mirror.com/datasets/opendatalab/OmniDocBench/resolve/main/images/");
        int limit = Integer.parseInt(System.getProperty("omnidocbench.limit", "10"));
        assumeTrue(goldenDirProp != null && outputDirProp != null,
                "set -Domnidocbench.goldenDir and -Domnidocbench.assetDir to download assets");

        Path goldenDir = Path.of(goldenDirProp);
        Path outputDir = Path.of(outputDirProp);
        Files.createDirectories(outputDir);
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .build();
        int downloaded = 0;
        int found = 0;
        int missed = 0;
        try (var stream = Files.list(goldenDir)) {
            for (Path goldenPath : stream.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                if (found >= limit) break;
                GoldenDocument golden = mapper.readValue(goldenPath.toFile(), GoldenDocument.class);
                String imageName = golden.getSourcePath().substring(golden.getSourcePath().indexOf(':') + 1);
                Path target = outputDir.resolve(imageName);
                if (Files.exists(target)) {
                    found++;
                    continue;
                }
                String url = baseUrl + URLEncoder.encode(imageName, StandardCharsets.UTF_8).replace("+", "%20");
                HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() == 200) {
                    Files.copy(response.body(), target);
                    downloaded++;
                    found++;
                } else {
                    missed++;
                }
            }
        }
        System.out.println("OmniDocBench assets: found=" + found + " downloaded=" + downloaded + " missed=" + missed);
        assertFalse(found == 0, "no assets downloaded or found");
    }
}
