package com.orbit.nimbus.release;

import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;

class ReleaseRowMapper implements RowMapper<Release> {

    @Override
    public Release mapRow(ResultSet rs, int rowNum) throws SQLException {
        // mapping omitted in the sample
        return new Release();
    }
}
