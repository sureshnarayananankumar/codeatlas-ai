package com.codeatlas.admin;

import com.codeatlas.common.Maps;
import com.codeatlas.config.AppProperties;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Unauthenticated metadata for the login page. Contains no secrets and no credentials. */
@Tag(name = "Public")
@RestController
@RequestMapping("/api/public")
public class PublicController {

    private final AppProperties props;

    public PublicController(AppProperties props) {
        this.props = props;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Maps.of("name", "CodeAtlas AI", "version", "1.0.0", "demo", props.demo().enabled(),
                "modules", List.of("auth", "tenants", "workspace", "gateway", "documents", "rag", "code", "github", "agents", "mcp", "cli",
                        "evaluation", "monitoring", "analytics", "governance", "admin"));
    }
}
