package com.codeatlas.rag;

import com.codeatlas.engine.rag.Bm25Index;
import com.codeatlas.engine.rag.Chunk;
import com.codeatlas.engine.rag.ScoredChunk;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chunk persistence on PostgreSQL + pgvector. Vector search uses the HNSW cosine index; BM25 runs on a per-tenant
 * in-memory index (ai-engine) built lazily from the same rows and invalidated on every write.
 */
@Repository
public class ChunkStore {

    public record StoredChunk(String id, UUID documentId, int position, String title, String section, String kind, String content,
                              int tokenCount, String embedder, float[] embedding) {
    }

    private final JdbcTemplate jdbc;
    private final Map<String, Bm25Index> bm25Cache = new ConcurrentHashMap<>();

    public ChunkStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Chunk> CHUNK = (rs, i) -> {
        Map<String, String> md = new HashMap<>();
        md.put("section", rs.getString("section") == null ? "" : rs.getString("section"));
        md.put("kind", rs.getString("kind"));
        md.put("documentId", rs.getString("document_id"));
        md.put("collection", rs.getString("collection"));
        return new Chunk(rs.getString("id"), rs.getString("document_id"), rs.getString("title"), rs.getString("content"), rs.getInt("position"), md);
    };

    public void insert(UUID tenantId, List<StoredChunk> chunks) {
        jdbc.batchUpdate("INSERT INTO document_chunks (id, document_id, tenant_id, position, title, section, kind, content, token_count, embedder, embedding) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,CAST(? AS vector))",
                chunks.stream().map(c -> new Object[]{c.id(), c.documentId(), tenantId, c.position(), c.title(), c.section(), c.kind(),
                        c.content(), c.tokenCount(), c.embedder(), toVectorLiteral(c.embedding())}).toList());
        invalidate(tenantId);
    }

    public void deleteByDocument(UUID tenantId, UUID documentId) {
        jdbc.update("DELETE FROM document_chunks WHERE tenant_id = ? AND document_id = ?", tenantId, documentId);
        invalidate(tenantId);
    }

    public void updateEmbedding(String chunkId, String embedder, float[] v) {
        jdbc.update("UPDATE document_chunks SET embedder = ?, embedding = CAST(? AS vector) WHERE id = ?", embedder, toVectorLiteral(v), chunkId);
    }

    public void invalidate(UUID tenantId) {
        bm25Cache.keySet().removeIf(k -> k.startsWith(tenantId.toString()));
    }

    /** The embedder used by most of the tenant's chunks; queries must be embedded with the same one. */
    public String activeEmbedder(UUID tenantId, String kind) {
        List<String> r = jdbc.queryForList("SELECT embedder FROM document_chunks c JOIN documents d ON d.id = c.document_id "
                + "WHERE c.tenant_id = ? AND d.kind = ? GROUP BY embedder ORDER BY count(*) DESC LIMIT 1", String.class, tenantId, kind);
        return r.isEmpty() ? null : r.get(0);
    }

    public List<ScoredChunk> vectorSearch(UUID tenantId, String kind, String embedder, float[] query, int k, String collection) {
        String sql = "SELECT c.id, c.document_id, c.position, c.title, c.section, c.kind, c.content, d.collection, "
                + "1 - (c.embedding <=> CAST(? AS vector)) AS score FROM document_chunks c JOIN documents d ON d.id = c.document_id "
                + "WHERE c.tenant_id = ? AND d.kind = ? AND c.embedder = ? AND d.status = 'READY' "
                + (collection == null ? "" : "AND d.collection = ? ")
                + "ORDER BY c.embedding <=> CAST(? AS vector) LIMIT ?";
        String lit = toVectorLiteral(query);
        Object[] args = collection == null ? new Object[]{lit, tenantId, kind, embedder, lit, k}
                : new Object[]{lit, tenantId, kind, embedder, collection, lit, k};
        List<ScoredChunk> out = new ArrayList<>();
        int[] rank = {0};
        jdbc.query(sql, rs -> {
            Chunk c = CHUNK.mapRow(rs, rank[0]);
            out.add(new ScoredChunk(c, rs.getDouble("score"), ++rank[0]));
        }, args);
        return out;
    }

    public List<ScoredChunk> bm25Search(UUID tenantId, String kind, String query, int k, String collection) {
        String key = tenantId + ":" + kind + ":" + (collection == null ? "*" : collection);
        Bm25Index idx = bm25Cache.computeIfAbsent(key, x -> {
            Bm25Index b = new Bm25Index();
            b.addAll(all(tenantId, kind, collection));
            return b;
        });
        return idx.search(query, k);
    }

    public List<Chunk> all(UUID tenantId, String kind, String collection) {
        String sql = "SELECT c.id, c.document_id, c.position, c.title, c.section, c.kind, c.content, d.collection FROM document_chunks c "
                + "JOIN documents d ON d.id = c.document_id WHERE c.tenant_id = ? AND d.kind = ? AND d.status = 'READY' "
                + (collection == null ? "" : "AND d.collection = ? ") + "ORDER BY c.document_id, c.position";
        return collection == null ? jdbc.query(sql, CHUNK, tenantId, kind) : jdbc.query(sql, CHUNK, tenantId, kind, collection);
    }

    public List<Map<String, Object>> chunksOf(UUID tenantId, UUID documentId) {
        return jdbc.queryForList("SELECT id, position, section, kind, token_count, embedder, left(content, 400) AS preview "
                + "FROM document_chunks WHERE tenant_id = ? AND document_id = ? ORDER BY position", tenantId, documentId);
    }

    public List<Map<String, Object>> idsAndText(UUID tenantId) {
        return jdbc.queryForList("SELECT id, title, content FROM document_chunks WHERE tenant_id = ?", tenantId);
    }

    public Map<String, Object> stats(UUID tenantId) {
        return jdbc.queryForMap("SELECT count(*) AS chunks, coalesce(sum(token_count),0) AS tokens, count(DISTINCT embedder) AS embedders "
                + "FROM document_chunks WHERE tenant_id = ?", tenantId);
    }

    static String toVectorLiteral(float[] v) {
        if (v == null) return null;
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
