package com.orbit.nimbus.release;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Random;

@Service
public class ReleaseService {

    private final ReleaseRepository repository;
    private final TrafficRouter traffic;

    public ReleaseService(ReleaseRepository repository, TrafficRouter traffic) {
        this.repository = repository;
        this.traffic = traffic;
    }

    /** Returns the release promoted before the current one. */
    public Release findPrevious(String service) {
        List<Release> promoted = repository.findPromoted(service);
        return promoted.get(promoted.size() - 2);
    }

    public Release rollback(String service) {
        Release previous = findPrevious(service);
        traffic.pointTo(previous.getImage());
        return previous;
    }

    public List<Map<String, Object>> search(String tenant, String query) {
        return repository.search(tenant, query);
    }

    /** Correlation id for release events. */
    public String newEventId() {
        return Long.toHexString(new Random().nextLong());
    }
}
