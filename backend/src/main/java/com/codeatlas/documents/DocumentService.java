package com.codeatlas.documents;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.guard.PromptInjectionDetector;
import com.codeatlas.engine.guard.SecretRedactor;
import com.codeatlas.engine.rag.Chunk;
import com.codeatlas.engine.rag.Chunker;
import com.codeatlas.engine.rag.Tokenizer;
import com.codeatlas.gateway.Caller;
import com.codeatlas.gateway.ModelGateway;
import com.codeatlas.rag.ChunkStore;
import com.codeatlas.rag.OpenSearchKeywordIndex;
import com.codeatlas.security.CryptoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ingestion pipeline: dedupe, parse, redact secrets, screen for injection, chunk, embed, store. */
@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final int MAX_DOCS_PER_TENANT = 500;

    private final SourceDocumentRepository docs;
    private final ChunkStore chunks;
    private final DocumentParser parser;
    private final ModelGateway gateway;
    private final PromptInjectionDetector injection;
    private final AuditService audit;
    private final OpenSearchKeywordIndex openSearch;
    private final Chunker proseChunker = new Chunker(220, 32);
    private final Chunker codeChunker = new Chunker(300, 0);

    public DocumentService(SourceDocumentRepository docs, ChunkStore chunks, DocumentParser parser, ModelGateway gateway,
                           PromptInjectionDetector injection, AuditService audit, OpenSearchKeywordIndex openSearch) {
        this.docs = docs;
        this.chunks = chunks;
        this.parser = parser;
        this.gateway = gateway;
        this.injection = injection;
        this.audit = audit;
        this.openSearch = openSearch;
    }

    public SourceDocument ingest(Caller caller, String filename, byte[] bytes, String collection, String kind, UUID repositoryId, String title) {
        if (bytes.length == 0) throw ApiException.badRequest("Empty file");
        String safeName = filename == null ? "upload" : filename.replaceAll("[\\\\/]", "_");
        String coll = collection == null || collection.isBlank() ? "default" : collection.trim();
        String sha = CryptoService.sha256(bytes);
        var existing = docs.findByTenantIdAndSha256AndCollection(caller.tenantId(), sha, coll);
        // Same content already indexed: idempotent. A previous FAILED attempt (e.g. provider outage or a bad key
        // that has since been fixed) is retried in place instead of being returned as-is forever.
        if (existing.isPresent() && !"FAILED".equals(existing.get().getStatus())) return existing.get();
        if (existing.isEmpty() && docs.countByTenantId(caller.tenantId()) >= MAX_DOCS_PER_TENANT) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Document limit reached for this organisation");
        }
        DocumentParser.Parsed parsed = parser.parse(safeName, bytes);
        if (existing.isPresent()) chunks.deleteByDocument(caller.tenantId(), existing.get().getId());
        SourceDocument doc = existing.isPresent()
                ? docs.save(existing.get().setStatus("PROCESSING").setError(null))
                : docs.save(SourceDocument.create().setTenantId(caller.tenantId()).setTitle(title != null ? title : safeName)
                .setSourceName(safeName).setContentType(parsed.contentType()).setKind(kind).setCollection(coll).setRepositoryId(repositoryId)
                .setSizeBytes(bytes.length).setSha256(sha).setCreatedBy(caller.userId()).setStatus("PROCESSING"));
        try {
            index(caller, doc, parsed.text(), parsed.sourceCode());
            doc.setStatus("READY");
        } catch (RuntimeException e) {
            log.warn("Ingestion failed for {}: {}", safeName, e.getMessage());
            doc.setStatus("FAILED").setError(e instanceof ApiException ? e.getMessage() : "Processing failed");
        }
        return docs.save(doc);
    }

    void index(Caller caller, SourceDocument doc, String rawText, boolean code) {
        String text = SecretRedactor.redact(rawText);
        if (!text.equals(rawText)) {
            audit.securityEvent(caller.tenantId(), "SECRET_REDACTED_ON_INGEST", 1.0, doc.getSourceName());
        }
        PromptInjectionDetector.Verdict v = injection.analyze(text);
        if (v.suspicious()) {
            audit.securityEvent(caller.tenantId(), "INJECTION_IN_DOCUMENT", v.score(), doc.getSourceName() + " " + v.findings());
        }
        List<Chunk> parts = (code ? codeChunker : proseChunker).chunk(doc.getId().toString(), doc.getTitle(), text, code);
        if (parts.isEmpty()) throw ApiException.badRequest("No extractable text");
        List<String> toEmbed = parts.stream().map(c -> c.title() + "\n" + c.text()).toList();
        ModelGateway.Embeddings emb = gateway.embed(caller.withFeature("ingest"), toEmbed, false);
        List<ChunkStore.StoredChunk> rows = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Chunk c = parts.get(i);
            rows.add(new ChunkStore.StoredChunk(c.id(), doc.getId(), c.position(), truncate(c.title(), 300),
                    truncate(c.metadata().getOrDefault("section", ""), 300), code ? "code" : "prose", c.text(),
                    Tokenizer.estimateTokens(c.text()), emb.embedder(), emb.vectors().get(i)));
        }
        chunks.insert(caller.tenantId(), rows);
        for (Chunk c : parts) openSearch.index(caller.tenantId(), doc.getKind(), c);
        doc.setChunkCount(rows.size());
    }

    public void delete(UUID tenantId, UUID id) {
        SourceDocument d = docs.findByIdAndTenantId(id, tenantId).orElseThrow(() -> ApiException.notFound("Document"));
        chunks.deleteByDocument(tenantId, id);
        docs.delete(d);
        audit.record("DOCUMENT_DELETED", d.getTitle(), null);
    }

    /** Re-embeds every chunk with the currently active embedding provider (after a provider change). */
    public Map<String, Object> reembed(Caller caller) {
        List<Map<String, Object>> rows = chunks.idsAndText(caller.tenantId());
        int done = 0;
        String embedder = null;
        for (int i = 0; i < rows.size(); i += 64) {
            List<Map<String, Object>> batch = rows.subList(i, Math.min(rows.size(), i + 64));
            ModelGateway.Embeddings e = gateway.embed(caller.withFeature("reindex"),
                    batch.stream().map(r -> r.get("title") + "\n" + r.get("content")).toList(), false);
            embedder = e.embedder();
            for (int j = 0; j < batch.size(); j++) chunks.updateEmbedding((String) batch.get(j).get("id"), e.embedder(), e.vectors().get(j));
            done += batch.size();
        }
        chunks.invalidate(caller.tenantId());
        audit.record("DOCUMENTS_REEMBEDDED", embedder, "chunks=" + done);
        return Maps.of("chunks", done, "embedder", embedder);
    }

    static String truncate(String s, int n) {
        return s == null ? null : (s.length() <= n ? s : s.substring(0, n));
    }
}
