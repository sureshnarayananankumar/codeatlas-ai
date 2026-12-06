package com.codeatlas.eval;

import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.gateway.Caller;
import com.codeatlas.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "RAG evaluation")
@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final EvalService service;
    private final EvalRunRepository runs;

    public EvalController(EvalService service, EvalRunRepository runs) {
        this.service = service;
        this.runs = runs;
    }

    public record LiveRequest(@Min(4) @Max(46) Integer maxQueries, Boolean judge) {
    }

    /** Offline benchmark produced by CI (sentence-transformers embeddings + cross-encoder reranker). */
    @GetMapping("/benchmarks/retrieval")
    public Map<String, Object> published() {
        return service.publishedBenchmark();
    }

    @GetMapping("/dataset")
    public Map<String, Object> dataset() {
        List<EvalService.Query> q = EvalService.queries();
        return Maps.of("queries", q.size(), "byType", q.stream().collect(java.util.stream.Collectors.groupingBy(EvalService.Query::type,
                java.util.stream.Collectors.counting())), "sample", q.stream().limit(8).toList());
    }

    @PostMapping("/runs")
    public Map<String, Object> start(@RequestBody(required = false) LiveRequest req) {
        Caller caller = Caller.current("evaluation");
        int max = req == null || req.maxQueries() == null ? 12 : req.maxQueries();
        boolean judge = req != null && Boolean.TRUE.equals(req.judge());
        if (caller.demo()) {
            max = Math.min(max, 12);
        }
        return view(service.startLive(caller, max, judge));
    }

    @GetMapping("/runs")
    public List<Map<String, Object>> list() {
        return runs.findTop20ByTenantIdOrderByStartedAtDesc(CurrentUser.get().tenantId()).stream().map(EvalController::view).toList();
    }

    @GetMapping("/runs/{id}")
    public Map<String, Object> get(@PathVariable UUID id) {
        return view(runs.findByIdAndTenantId(id, CurrentUser.get().tenantId()).orElseThrow(() -> ApiException.notFound("Evaluation run")));
    }

    static Map<String, Object> view(EvalRun r) {
        return Maps.of("id", r.getId(), "kind", r.getKind(), "status", r.getStatus(), "config", Jsons.read(r.getConfig()),
                "results", Jsons.read(r.getResults()), "error", r.getError(), "startedAt", r.getStartedAt(), "finishedAt", r.getFinishedAt());
    }
}
