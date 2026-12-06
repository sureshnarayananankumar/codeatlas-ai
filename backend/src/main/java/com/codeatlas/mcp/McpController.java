package com.codeatlas.mcp;

import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.gateway.Caller;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "MCP registry")
@RestController
@RequestMapping("/api/mcp")
public class McpController {

    private final McpService service;
    private final McpServerRepository repo;
    private final McpToolService tools;

    public McpController(McpService service, McpServerRepository repo, McpToolService tools) {
        this.service = service;
        this.repo = repo;
        this.tools = tools;
    }

    public record Register(@NotBlank @Size(max = 40) String name, @NotBlank @Size(max = 300) String endpoint, @Size(max = 300) String description) {
    }

    @GetMapping("/servers")
    public List<Map<String, Object>> list() {
        return repo.findByTenantIdOrderByNameAsc(CurrentUser.get().tenantId()).stream().map(McpController::view).toList();
    }

    @PostMapping("/servers")
    public Map<String, Object> register(@Valid @RequestBody Register req) {
        CurrentUser.require(Role.MAINTAINER);
        return view(service.register(CurrentUser.get().tenantId(), req.name(), req.endpoint(), req.description()));
    }

    @PostMapping("/servers/{id}/probe")
    public Map<String, Object> probe(@PathVariable UUID id) {
        CurrentUser.require(Role.MAINTAINER);
        return view(service.probe(CurrentUser.get().tenantId(), id));
    }

    @DeleteMapping("/servers/{id}")
    public Map<String, Object> delete(@PathVariable UUID id) {
        CurrentUser.require(Role.MAINTAINER);
        service.delete(CurrentUser.get().tenantId(), id);
        return Map.of("deleted", id.toString());
    }

    /** Invokes a built-in CodeAtlas tool. Used by the MCP server module and by the "try it" panel in the UI. */
    @PostMapping("/tools/{tool}")
    public Map<String, Object> call(@PathVariable String tool, @RequestBody(required = false) Map<String, Object> args) {
        return tools.call(Caller.current("mcp:" + tool), tool, args == null ? Map.of() : args);
    }

    static Map<String, Object> view(McpServer s) {
        return Maps.of("id", s.getId(), "name", s.getName(), "description", s.getDescription(), "transport", s.getTransport(),
                "endpoint", s.getEndpoint(), "command", s.getCommand(), "tools", Jsons.read(s.getTools()), "status", s.getStatus(),
                "builtin", s.isBuiltin(), "lastCheckedAt", s.getLastCheckedAt());
    }
}
