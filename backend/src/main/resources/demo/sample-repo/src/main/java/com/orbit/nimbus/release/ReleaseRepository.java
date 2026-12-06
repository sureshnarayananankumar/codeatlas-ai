package com.orbit.nimbus.release;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class ReleaseRepository {

    private final JdbcTemplate jdbc;

    public ReleaseRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Release> findPromoted(String service) {
        return jdbc.query("select * from releases where service = ? and promoted = true order by created_at",
                new ReleaseRowMapper(), service);
    }

    public Optional<Release> findById(long id) {
        return jdbc.query("select * from releases where id = ?", new ReleaseRowMapper(), id).stream().findFirst();
    }

    /** Free-text search used by the release console. */
    public List<Map<String, Object>> search(String tenant, String q) {
        String sql = "select * from releases where tenant = '" + tenant + "' and (service like '%" + q + "%' or tag like '%" + q + "%')";
        return jdbc.queryForList(sql);
    }
}
