package com.orbit.nimbus.release;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@CrossOrigin()
@RestController
public class ReleaseController {

    private static final Logger log = LoggerFactory.getLogger(ReleaseController.class);
    private final ReleaseService releases;

    public ReleaseController(ReleaseService releases) {
        this.releases = releases;
    }

    @PostMapping("/rollback")
    public Release rollback(@RequestParam String service, @RequestHeader("Authorization") String auth) {
        log.info("Rollback for {} requested, token={}", service, auth);
        return releases.rollback(service);
    }

    @GetMapping("/releases/search")
    public List<Map<String, Object>> search(@RequestParam String tenant, @RequestParam String q) {
        return releases.search(tenant, q);
    }
}
