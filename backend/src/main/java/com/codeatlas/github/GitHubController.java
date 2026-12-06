package com.codeatlas.github;

import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CurrentUser;
import com.codeatlas.security.Role;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Tag(name = "GitHub integration")
@RestController
@RequestMapping("/api/github")
public class GitHubController {

    private final GitHubService github;

    public GitHubController(GitHubService github) {
        this.github = github;
    }

    public record ConnectRequest(@NotBlank String token, boolean writeEnabled) {
    }

    @GetMapping("/connection")
    public Map<String, Object> status() {
        return github.status(CurrentUser.get().tenantId());
    }

    @PutMapping("/connection")
    public Map<String, Object> connect(@Valid @RequestBody ConnectRequest req) {
        CurrentUser.require(Role.ADMIN);
        AuthUser u = CurrentUser.get();
        return github.connect(u.tenantId(), u.userId(), req.token(), req.writeEnabled());
    }

    @DeleteMapping("/connection")
    public Map<String, Object> disconnect() {
        CurrentUser.require(Role.ADMIN);
        github.disconnect(CurrentUser.get().tenantId());
        return Map.of("connected", false);
    }

    @GetMapping("/issues")
    public List<GitHubService.Issue> issues(@RequestParam(defaultValue = GitHubService.SAMPLE_REPO) String repo) {
        AuthUser u = CurrentUser.get();
        return github.issues(u.tenantId(), u.isDemo() ? GitHubService.SAMPLE_REPO : GitHubClient.requireRepo(repo), u.isDemo());
    }

    @GetMapping("/issues/{number}")
    public GitHubService.Issue issue(@PathVariable int number, @RequestParam(defaultValue = GitHubService.SAMPLE_REPO) String repo) {
        AuthUser u = CurrentUser.get();
        return github.issue(u.tenantId(), u.isDemo() ? GitHubService.SAMPLE_REPO : GitHubClient.requireRepo(repo), number, u.isDemo());
    }

    @GetMapping("/pulls/{number}/files")
    public List<Map<String, Object>> pullFiles(@PathVariable int number, @RequestParam String repo) {
        CurrentUser.denyDemo("Reading live pull requests");
        return github.pullFiles(CurrentUser.get().tenantId(), GitHubClient.requireRepo(repo), number);
    }
}
