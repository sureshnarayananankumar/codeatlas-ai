package com.codeatlas.documents;

import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.gateway.Caller;
import com.codeatlas.rag.ChunkStore;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Document intelligence")
@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService service;
    private final SourceDocumentRepository docs;
    private final ChunkStore chunks;

    public DocumentController(DocumentService service, SourceDocumentRepository docs, ChunkStore chunks) {
        this.service = service;
        this.docs = docs;
        this.chunks = chunks;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return docs.findByTenantIdAndKindOrderByCreatedAtDesc(CurrentUser.get().tenantId(), "doc").stream().map(DocumentController::view).toList();
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return chunks.stats(CurrentUser.get().tenantId());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(@RequestPart("file") MultipartFile file, @RequestParam(required = false) String collection) throws IOException {
        CurrentUser.require(Role.DEVELOPER);
        if (file.getSize() > 10L * 1024 * 1024) throw ApiException.badRequest("File exceeds 10 MB");
        SourceDocument d = service.ingest(Caller.current("ingest"), file.getOriginalFilename(), file.getBytes(), collection, "doc", null, null);
        return view(d);
    }

    @GetMapping("/{id}/chunks")
    public List<Map<String, Object>> chunks(@PathVariable UUID id) {
        UUID tenant = CurrentUser.get().tenantId();
        docs.findByIdAndTenantId(id, tenant).orElseThrow(() -> ApiException.notFound("Document"));
        return chunks.chunksOf(tenant, id);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable UUID id) {
        CurrentUser.require(Role.DEVELOPER);
        service.delete(CurrentUser.get().tenantId(), id);
        return Map.of("deleted", id.toString());
    }

    @PostMapping("/reembed")
    public Map<String, Object> reembed() {
        CurrentUser.require(Role.ADMIN);
        return service.reembed(Caller.current("reindex"));
    }

    static Map<String, Object> view(SourceDocument d) {
        return Maps.of("id", d.getId(), "title", d.getTitle(), "sourceName", d.getSourceName(), "contentType", d.getContentType(),
                "collection", d.getCollection(), "sizeBytes", d.getSizeBytes(), "chunkCount", d.getChunkCount(), "status", d.getStatus(),
                "error", d.getError(), "createdAt", d.getCreatedAt());
    }
}
