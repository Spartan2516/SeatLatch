package io.github.spartan2516.seatrush;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.json.JsonMapper;

/** Produces a self-contained HTML page by embedding the measured result in a template. */
final class ReportWriter {

    private static final String PLACEHOLDER = "__BENCHMARK_RESULT__";

    private ReportWriter() {
    }

    static String render(BenchmarkResult result) throws IOException {
        try (InputStream template = ReportWriter.class.getResourceAsStream("/report-template.html")) {
            // Escaping "<" keeps any text value from closing the surrounding script element.
            String json = JsonMapper.shared().writeValueAsString(result).replace("<", "\\u003c");
            return new String(template.readAllBytes(), StandardCharsets.UTF_8).replace(PLACEHOLDER, json);
        }
    }
}
