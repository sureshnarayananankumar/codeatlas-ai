package com.codeatlas.audit;

import com.codeatlas.engine.guard.SecretRedactor;
import com.codeatlas.security.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

/** Append-only audit trail. Details are secret-redacted before storage. Writes in their own transaction. */
@Service
public class AuditService {

    private final AuditLogRepository repo;
    private final SecurityEventRepository securityEvents;

    public AuditService(AuditLogRepository repo, SecurityEventRepository securityEvents) {
        this.repo = repo;
        this.securityEvents = securityEvents;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String target, String details) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthUser u) {
            record(u.tenantId(), u.email(), action, target, details, "SUCCESS");
        } else {
            record(null, "anonymous", action, target, details, "SUCCESS");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID tenantId, String actor, String action, String target, String details, String outcome) {
        repo.save(AuditLog.create().setTenantId(tenantId).setActor(actor).setAction(action)
                .setTarget(target).setDetails(SecretRedactor.redact(details)).setIp(clientIp()).setOutcome(outcome));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void securityEvent(UUID tenantId, String kind, double score, String details) {
        securityEvents.save(SecurityEvent.create().setTenantId(tenantId).setKind(kind).setScore(score)
                .setDetails(SecretRedactor.redact(details)));
    }

    static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest r = attrs.getRequest();
            return r.getRemoteAddr();
        }
        return null;
    }
}
