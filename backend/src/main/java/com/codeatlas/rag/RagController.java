package com.codeatlas.rag;

import com.codeatlas.common.Maps;
import com.codeatlas.engine.rag.RetrievalStrategy;
import com.codeatlas.gateway.Caller;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Tag(name = "RAG search")
@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final RetrievalService retrieval;
    private final RagService rag;

    public RagController(RetrievalService retrieval, RagService rag) {
        this.retrieval = retrieval;
        this.rag = rag;
    }

    public record SearchRequest(@NotBlank @Size(max = 2000) String query, String strategy, @Min(1) @Max(20) Integer k, String kind, String collection) {
        int topK() {
            return k == null ? 5 : k;
        }

        String kindOrDoc() {
            return kind == null || kind.isBlank() ? "doc" : kind;
        }
    }

    @PostMapping("/search")
    public Map<String, Object> search(@Valid @RequestBody SearchRequest req) {
        Caller caller = Caller.current("search");
        rag.screen(caller, req.query());
        return RetrievalService.view(retrieval.search(caller, req.query(), RetrievalStrategy.parse(req.strategy()), req.topK(), req.kindOrDoc(), req.collection()));
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@Valid @RequestBody SearchRequest req) {
        return rag.ask(Caller.current("rag"), req.query(), RetrievalStrategy.parse(req.strategy()), req.topK(), req.kindOrDoc());
    }

    /** Runs all four strategies on the same query for side-by-side comparison. */
    @PostMapping("/compare")
    public Map<String, Object> compare(@Valid @RequestBody SearchRequest req) {
        Caller caller = Caller.current("search-compare");
        rag.screen(caller, req.query());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RetrievalStrategy s : RetrievalStrategy.values()) {
            rows.add(RetrievalService.view(retrieval.search(caller, req.query(), s, req.topK(), req.kindOrDoc(), req.collection())));
        }
        return Maps.of("query", req.query(), "strategies", rows);
    }
}
