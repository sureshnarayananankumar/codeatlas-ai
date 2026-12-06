package com.codeatlas.tenant;

import com.codeatlas.auth.UserRepository;
import com.codeatlas.common.ApiException;
import com.codeatlas.common.Maps;
import com.codeatlas.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "Organisations")
@RestController
@RequestMapping("/api/organization")
public class OrganizationController {

    private final OrganizationRepository orgs;
    private final UserRepository users;

    public OrganizationController(OrganizationRepository orgs, UserRepository users) {
        this.orgs = orgs;
        this.users = users;
    }

    /** The caller's own organisation. Every query in the platform is scoped to this tenant id. */
    @GetMapping
    public Map<String, Object> mine() {
        Organization o = orgs.findById(CurrentUser.get().tenantId()).orElseThrow(() -> ApiException.notFound("Organization"));
        return Maps.of("id", o.getId(), "name", o.getName(), "slug", o.getSlug(), "plan", o.getPlan(), "demo", o.isDemo(),
                "members", users.countByTenantId(o.getId()), "monthlyTokenBudget", o.getMonthlyTokenBudget());
    }
}
