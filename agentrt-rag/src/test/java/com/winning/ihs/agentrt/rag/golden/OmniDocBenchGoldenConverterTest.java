package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OmniDocBenchGoldenConverterTest {
    private static final ObjectMapper mapper = new ObjectMapper();

    @TempDir
    Path tempDir;

    @Test
    void convertsOmniDocBenchPageToGolden() throws Exception {
        Path input = tempDir.resolve("omni.json");
        Files.writeString(input, """
                [{
                  "layout_dets": [
                    {"category_type":"title","ignore":false,"order":1,"anno_id":1,"text":"Report Title"},
                    {"category_type":"text_block","ignore":false,"order":2,"anno_id":2,"text":"Main paragraph"},
                    {"category_type":"table","ignore":false,"order":3,"anno_id":3,"html":"<table><tr><td>A</td><td>B</td></tr></table>"},
                    {"category_type":"page_number","ignore":false,"order":4,"anno_id":4,"text":"Page 1"}
                  ],
                  "page_info": {"page_no":0,"image_path":"demo.pdf_0.jpg","page_attribute":{"data_source":"research_report"}}
                }]
                """);

        List<GoldenDocument> docs = new OmniDocBenchGoldenConverter().convert(input, 10);

        assertEquals(1, docs.size());
        GoldenDocument doc = docs.get(0);
        assertEquals("demo-pdf-0", doc.getDocId());
        assertEquals("research_report", doc.getDocType());
        assertEquals(1, doc.getPages().get(0).getRegions().getTitle());
        assertEquals(1, doc.getPages().get(0).getRegions().getText());
        assertEquals(1, doc.getPages().get(0).getRegions().getTable());
        assertEquals(List.of("title", "text", "table"), doc.getPages().get(0).getReadingOrder());
        assertEquals(1, doc.getPages().get(0).getTables().size());
        assertTrue(doc.getPages().get(0).getTextAnchors().stream().anyMatch(a -> "must_not_contain".equals(a.getType())));
        assertTrue(GoldenValidator.validate(doc).isValid());
    }

    @Test
    void writesConvertedGoldenFiles() throws Exception {
        Path input = tempDir.resolve("omni.json");
        Path output = tempDir.resolve("out");
        Files.writeString(input, """
                [{
                  "layout_dets": [{"category_type":"text_block","ignore":false,"order":1,"anno_id":1,"text":"Hello"}],
                  "page_info": {"page_no":0,"image_path":"hello.pdf_0.jpg","page_attribute":{"data_source":"book"}}
                }]
                """);

        List<Path> files = new OmniDocBenchGoldenConverter().write(input, output, 10);

        assertEquals(1, files.size());
        assertTrue(Files.exists(files.get(0)));
        GoldenDocument doc = mapper.readValue(files.get(0).toFile(), GoldenDocument.class);
        assertEquals("hello-pdf-0", doc.getDocId());
    }
}
