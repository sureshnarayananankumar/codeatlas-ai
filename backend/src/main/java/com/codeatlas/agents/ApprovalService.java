package com.codeatlas.agents;

import com.codeatlas.audit.AuditService;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.config.AppProperties;
import com.codeatlas.engine.agent.ApprovalGate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Human-in-the-loop approvals: persists the request, blocks the agent thread until decided or timed out. */
@Service
public class ApprovalService {

    private final ApprovalRepository repo;
    private final AuditService audit;
    private final AppProperties props;
    private final RunEventHub hub;
    private final Map<UUID, CompletableFuture<ApprovalGate.Decision>> waiting = new ConcurrentHashMap<>();

    public ApprovalService(ApprovalRepository repo, AuditService audit, AppProperties props, RunEventHub hub) {
        this.repo = repo;
        this.audit = audit;
        this.props = props;
        this.hub = hub;
    }

    public ApprovalGate gateFor(UUID tenantId) {
        return (runId, agent, action, details) -> {
            Approval a = repo.save(Approval.create().setTenantId(tenantId).setRunId(UUID.fromString(runId)).setAgent(agent).setAction(action)
                    .setDetails(Jsons.write(details)));
            CompletableFuture<ApprovalGate.Decision> f = new CompletableFuture<>();
            waiting.put(a.getId(), f);
            hub.publish(UUID.fromString(runId), "approval", com.codeatlas.common.Maps.of("approvalId", a.getId().toString(), "agent", agent, "action", action,
                    "details", details));
            try {
                return f.get(props.agents().approvalTimeoutSeconds(), TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                repo.save(a.setStatus("EXPIRED").setDecidedAt(Instant.now()).setComment("No decision within timeout"));
                return ApprovalGate.Decision.rejected("Approval timed out");
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                return ApprovalGate.Decision.rejected("Approval wait interrupted");
            } finally {
                waiting.remove(a.getId());
            }
        };
    }

    public Approval decide(UUID tenantId, UUID approvalId, boolean approve, String decidedBy, String comment) {
        Approval a = repo.findByIdAndTenantId(approvalId, tenantId).orElseThrow(() -> ApiException.notFound("Approval"));
        if (!"PENDING".equals(a.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "Approval already " + a.getStatus());
        repo.save(a.setStatus(approve ? "APPROVED" : "REJECTED").setDecidedBy(decidedBy).setComment(comment).setDecidedAt(Instant.now()));
        audit.record(approve ? "APPROVAL_GRANTED" : "APPROVAL_REJECTED", a.getAction(), "run=" + a.getRunId() + " agent=" + a.getAgent());
        CompletableFuture<ApprovalGate.Decision> f = waiting.get(approvalId);
        if (f != null) f.complete(new ApprovalGate.Decision(approve, decidedBy, comment == null ? "" : comment));
        return a;
    }

    /** Rejects outstanding approvals of a run (used on cancel). */
    public void rejectAll(UUID runId) {
        for (Approval a : repo.findByRunIdOrderByCreatedAtAsc(runId)) {
            if ("PENDING".equals(a.getStatus())) {
                repo.save(a.setStatus("REJECTED").setComment("Run cancelled").setDecidedAt(Instant.now()));
                CompletableFuture<ApprovalGate.Decision> f = waiting.get(a.getId());
                if (f != null) f.complete(ApprovalGate.Decision.rejected("Run cancelled"));
            }
        }
    }
}
