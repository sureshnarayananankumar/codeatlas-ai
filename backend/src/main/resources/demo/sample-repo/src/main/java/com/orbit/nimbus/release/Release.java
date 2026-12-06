package com.orbit.nimbus.release;

import java.time.Instant;

public class Release {

    private long id;
    private String service;
    private String tag;
    private String image;
    private boolean promoted;
    private Instant createdAt;

    public long getId() {
        return id;
    }

    public String getService() {
        return service;
    }

    public String getTag() {
        return tag;
    }

    public String getImage() {
        return image;
    }

    public boolean isPromoted() {
        return promoted;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
