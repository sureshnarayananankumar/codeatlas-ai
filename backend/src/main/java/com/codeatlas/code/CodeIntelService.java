package com.codeatlas.code;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.documents.DocumentService;
import com.codeatlas.documents.SourceDocument;
import com.codeatlas.documents.SourceDocumentRepository;
import com.codeatlas.engine.code.SourceAnalyzer;
import com.codeatlas.engine.guard.CodeScanner;
import com.codeatlas.engine.rag.Chunk;
import com.codeatlas.gateway.Caller;
import com.codeatlas.github.GitHubClient;
import com.codeatlas.github.GitHubService;
import com.codeatlas.rag.ChunkStore;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Codebase intelligence: import (GitHub zipball or uploaded zip), index, symbols, static findings, overview. */
@Service
public class CodeIntelService {

    static final int MAX_FILES = 150;

    private final CodeRepositoryRepository repos;
    private final SourceDocumentRepository docs;
    private final DocumentService documents;
    private final ChunkStore chunks;
    private final GitHubClient github;
    private final GitHubService githubService;
    private final AuditService audit;

    public CodeIntelService(CodeRepositoryRepository repos, SourceDocumentRepository docs, DocumentService documents, ChunkStore chunks,
                            GitHubClient github, GitHubService githubService, AuditService audit) {
        this.repos = repos;
        this.docs = docs;
        this.documents = documents;
        this.chunks = chunks;
        this.github = github;
        this.githubService = githubService;
        this.audit = audit;
    }

    public CodeRepository importGitHub(Caller caller, String fullName, String ref) {
        String name = GitHubClient.requireRepo(fullName);
        Map<String, String> files = github.sourceFiles(name, ref, githubService.token(caller.tenantId()).orElse(null), MAX_FILES);
        return importFiles(caller, name, "github", files);
    }

    public CodeRepository importFiles(Caller caller, String name, String source, Map<String, String> files) {
        if (files.isEmpty()) throw ApiException.badRequest("No indexable source files found");
        CodeRepository repo = repos.findByTenantIdAndFullName(caller.tenantId(), name)
                .orElseGet(() -> repos.save(CodeRepository.create().setTenantId(caller.tenantId()).setFullName(name).setSource(source)));
        for (SourceDocument d : docs.findByTenantIdAndRepositoryId(caller.tenantId(), repo.getId())) documents.delete(caller.tenantId(), d.getId());
        repo.setStatus("INDEXING");
        repos.save(repo);
        int ok = 0;
        for (Map.Entry<String, String> f : files.entrySet()) {
            SourceDocument d = documents.ingest(caller, f.getKey(), f.getValue().getBytes(StandardCharsets.UTF_8), name, "code", repo.getId(), f.getKey());
            if ("READY".equals(d.getStatus())) ok++;
        }
        repo.setFileCount(ok).setLanguages(Jsons.write(SourceAnalyzer.languageBreakdown(files))).setStatus("READY").setIndexedAt(Instant.now());
        audit.record("REPOSITORY_INDEXED", name, "files=" + ok + " source=" + source);
        return repos.save(repo);
    }

    public List<Map<String, Object>> files(UUID tenantId, UUID repoId) {
        repos.findByIdAndTenantId(repoId, tenantId).orElseThrow(() -> ApiException.notFound("Repository"));
        return docs.findByTenantIdAndRepositoryId(tenantId, repoId).stream().sorted(Comparator.comparing(SourceDocument::getTitle))
                .map(d -> Maps.of("id", d.getId(), "path", d.getTitle(), "language", SourceAnalyzer.language(d.getTitle()),
                        "chunks", d.getChunkCount(), "sizeBytes", d.getSizeBytes(), "status", d.getStatus())).toList();
    }

    public String content(UUID tenantId, UUID docId) {
        SourceDocument d = docs.findByIdAndTenantId(docId, tenantId).orElseThrow(() -> ApiException.notFound("File"));
        return chunks.all(tenantId, d.getKind(), d.getCollection()).stream().filter(c -> c.docId().equals(docId.toString()))
                .sorted(Comparator.comparingInt(Chunk::position)).map(Chunk::text).collect(Collectors.joining("\n\n"));
    }

    /** All file texts of a repository in one query: document id -> reconstructed content. */
    Map<String, String> contentsOf(UUID tenantId, CodeRepository repo) {
        Map<String, List<Chunk>> byDoc = chunks.all(tenantId, "code", repo.getFullName()).stream()
                .collect(Collectors.groupingBy(Chunk::docId, LinkedHashMap::new, Collectors.toList()));
        Map<String, String> out = new LinkedHashMap<>();
        byDoc.forEach((id, list) -> out.put(id, list.stream().sorted(Comparator.comparingInt(Chunk::position)).map(Chunk::text)
                .collect(Collectors.joining("\n\n"))));
        return out;
    }

    public Map<String, Object> file(UUID tenantId, UUID docId) {
        SourceDocument d = docs.findByIdAndTenantId(docId, tenantId).orElseThrow(() -> ApiException.notFound("File"));
        String text = content(tenantId, docId);
        return Maps.of("id", d.getId(), "path", d.getTitle(), "language", SourceAnalyzer.language(d.getTitle()), "content", text,
                "symbols", SourceAnalyzer.symbols(d.getTitle(), text), "findings", CodeScanner.scan(d.getTitle(), text));
    }

    /** Runs the deterministic scanner across every indexed file of a repository. */
    public Map<String, Object> scan(UUID tenantId, UUID repoId) {
        CodeRepository repo = repos.findByIdAndTenantId(repoId, tenantId).orElseThrow(() -> ApiException.notFound("Repository"));
        List<CodeScanner.Finding> all = new ArrayList<>();
        Map<String, String> texts = contentsOf(tenantId, repo);
        for (SourceDocument d : docs.findByTenantIdAndRepositoryId(tenantId, repoId)) {
            all.addAll(CodeScanner.scan(d.getTitle(), texts.getOrDefault(d.getId().toString(), "")));
        }
        Map<String, Long> bySeverity = new LinkedHashMap<>();
        for (CodeScanner.Severity s : CodeScanner.Severity.values()) bySeverity.put(s.name(), all.stream().filter(f -> f.severity() == s).count());
        all.sort(Comparator.comparing((CodeScanner.Finding f) -> f.severity()).reversed());
        return Maps.of("repository", repo.getFullName(), "findings", all, "bySeverity", bySeverity, "filesScanned", repo.getFileCount());
    }

    public Map<String, Object> overview(UUID tenantId, UUID repoId) {
        CodeRepository repo = repos.findByIdAndTenantId(repoId, tenantId).orElseThrow(() -> ApiException.notFound("Repository"));
        List<SourceDocument> files = docs.findByTenantIdAndRepositoryId(tenantId, repoId);
        int symbols = 0;
        List<String> entryPoints = new ArrayList<>();
        Map<String, Integer> topDirs = new LinkedHashMap<>();
        Map<String, String> texts = contentsOf(tenantId, repo);
        for (SourceDocument d : files) {
            String text = texts.getOrDefault(d.getId().toString(), "");
            symbols += SourceAnalyzer.symbols(d.getTitle(), text).size();
            if (text.contains("@SpringBootApplication") || text.contains("public static void main") || text.contains("bootstrapApplication")
                    || d.getTitle().endsWith("main.py") || d.getTitle().endsWith("main.go")) entryPoints.add(d.getTitle());
            String dir = d.getTitle().contains("/") ? d.getTitle().substring(0, d.getTitle().indexOf('/')) : "(root)";
            topDirs.merge(dir, 1, Integer::sum);
        }
        return Maps.of("repository", repo.getFullName(), "files", files.size(), "symbols", symbols, "languages", Jsons.read(repo.getLanguages()),
                "entryPoints", entryPoints, "topLevel", topDirs, "indexedAt", repo.getIndexedAt());
    }

    public void delete(UUID tenantId, UUID repoId) {
        CodeRepository repo = repos.findByIdAndTenantId(repoId, tenantId).orElseThrow(() -> ApiException.notFound("Repository"));
        for (SourceDocument d : docs.findByTenantIdAndRepositoryId(tenantId, repoId)) documents.delete(tenantId, d.getId());
        repos.delete(repo);
        audit.record("REPOSITORY_REMOVED", repo.getFullName(), null);
    }
}
