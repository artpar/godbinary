package com.god.llm.tool.native_;

import com.god.llm.tool.ToolDefinition;
import com.god.llm.tool.ToolRegistry;
import com.god.llm.tool.ToolResult;
import com.god.llm.tool.ToolUse;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Web fetch tool for retrieving content from URLs.
 * Supports HTML (converted to text) and PDF extraction.
 */
public class WebFetchTool {
    private static final Logger log = LoggerFactory.getLogger(WebFetchTool.class);

    private static final int DEFAULT_TIMEOUT_SECONDS = 30;
    private static final int DEFAULT_MAX_CONTENT_LENGTH = 100_000; // ~100KB

    private final HttpClient httpClient;
    private final int maxContentLength;
    private final Set<String> allowedDomains;
    private final Set<String> blockedDomains;

    public WebFetchTool() {
        this(DEFAULT_MAX_CONTENT_LENGTH, Set.of(), Set.of());
    }

    public WebFetchTool(int maxContentLength, Set<String> allowedDomains, Set<String> blockedDomains) {
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
        this.maxContentLength = maxContentLength;
        this.allowedDomains = new HashSet<>(allowedDomains);
        this.blockedDomains = new HashSet<>(blockedDomains);
    }

    /**
     * Get the tool definition.
     */
    public ToolDefinition getDefinition() {
        return ToolDefinition.builder("web_fetch")
            .description("Fetch content from a URL. " +
                "HTML pages are converted to readable text. " +
                "PDF files have their text extracted. " +
                "Returns the content along with metadata.")
            .property("url", "string", "The URL to fetch")
            .required("url")
            .build();
    }

    /**
     * Register this tool with a registry.
     */
    public void registerWith(ToolRegistry registry) {
        registry.register(getDefinition(), this::execute);
    }

    /**
     * Fetch content from a URL.
     */
    public ToolResult execute(ToolUse use) {
        String urlStr = use.getString("url");

        if (urlStr == null || urlStr.isBlank()) {
            return ToolResult.error(use.id(), "url is required");
        }

        // Normalize URL
        if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
            urlStr = "https://" + urlStr;
        }

        try {
            URI uri = URI.create(urlStr);

            // Check domain restrictions
            String host = uri.getHost();
            if (host == null) {
                return ToolResult.error(use.id(), "Invalid URL: no host");
            }

            if (!allowedDomains.isEmpty() && !isDomainAllowed(host)) {
                return ToolResult.error(use.id(),
                    "Domain not allowed: " + host + ". Allowed domains: " + allowedDomains);
            }

            if (isDomainBlocked(host)) {
                return ToolResult.error(use.id(),
                    "Domain blocked: " + host);
            }

            log.info("Fetching URL: {}", uri);

            // Build request
            HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS))
                .header("User-Agent", "GOD-Binary/1.0 (Java WebFetch Tool)")
                .header("Accept", "text/html,application/xhtml+xml,application/pdf,*/*")
                .GET()
                .build();

            // Execute request
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());

            int statusCode = response.statusCode();
            if (statusCode >= 400) {
                return ToolResult.error(use.id(),
                    "HTTP error: " + statusCode + " " + getStatusMessage(statusCode));
            }

            // Determine content type
            String contentType = response.headers()
                .firstValue("Content-Type")
                .orElse("text/html");

            byte[] body = response.body();
            String content;

            if (contentType.contains("application/pdf")) {
                content = extractPdfText(body);
            } else if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
                content = extractHtmlText(body, uri.toString());
            } else if (contentType.startsWith("text/")) {
                content = new String(body);
            } else {
                return ToolResult.error(use.id(),
                    "Unsupported content type: " + contentType);
            }

            // Truncate if too long
            if (content.length() > maxContentLength) {
                content = content.substring(0, maxContentLength) + "\n\n[Content truncated at " + maxContentLength + " characters]";
            }

            log.info("Fetched {} ({} chars)", uri, content.length());

            // Build result
            String result = String.format(
                "{\"url\":%s,\"content_type\":%s,\"content\":%s,\"length\":%d}",
                escapeJsonString(uri.toString()),
                escapeJsonString(contentType),
                escapeJsonString(content),
                content.length()
            );

            return ToolResult.success(use.id(), result);

        } catch (IllegalArgumentException e) {
            return ToolResult.error(use.id(), "Invalid URL: " + e.getMessage());
        } catch (IOException e) {
            log.error("IO error fetching URL", e);
            return ToolResult.error(use.id(), "Failed to fetch URL: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ToolResult.error(use.id(), "Request interrupted");
        } catch (Exception e) {
            log.error("Error fetching URL", e);
            return ToolResult.error(use.id(), e);
        }
    }

    private String extractHtmlText(byte[] body, String baseUri) {
        try {
            Document doc = Jsoup.parse(new String(body), baseUri);

            // Remove script and style elements
            doc.select("script, style, noscript").remove();

            // Get text content
            String text = doc.body() != null ? doc.body().text() : doc.text();

            // Also extract title
            String title = doc.title();
            if (title != null && !title.isBlank()) {
                text = "Title: " + title + "\n\n" + text;
            }

            return text;
        } catch (Exception e) {
            log.warn("Failed to parse HTML, returning raw text", e);
            return new String(body);
        }
    }

    private String extractPdfText(byte[] body) throws IOException {
        try (PDDocument document = Loader.loadPDF(body)) {
            PDFTextStripper stripper = new PDFTextStripper();
            return stripper.getText(document);
        }
    }

    private boolean isDomainAllowed(String host) {
        if (allowedDomains.isEmpty()) {
            return true;
        }
        for (String allowed : allowedDomains) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) {
                return true;
            }
        }
        return false;
    }

    private boolean isDomainBlocked(String host) {
        for (String blocked : blockedDomains) {
            if (host.equals(blocked) || host.endsWith("." + blocked)) {
                return true;
            }
        }
        return false;
    }

    private String getStatusMessage(int statusCode) {
        return switch (statusCode) {
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 429 -> "Too Many Requests";
            case 500 -> "Internal Server Error";
            case 502 -> "Bad Gateway";
            case 503 -> "Service Unavailable";
            case 504 -> "Gateway Timeout";
            default -> "";
        };
    }

    private String escapeJsonString(String s) {
        if (s == null || s.isEmpty()) return "\"\"";
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append("\"");
        return sb.toString();
    }
}
