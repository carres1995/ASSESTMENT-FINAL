package com.riwi.messaging.infrastructure.user;

import com.riwi.messaging.domain.user.UserDirectoryRepository;
import com.riwi.messaging.domain.user.UserSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.CallableStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcUserDirectoryRepository implements UserDirectoryRepository {

    private final JdbcTemplate jdbcTemplate;
    private final JdbcClient jdbcClient;

    public JdbcUserDirectoryRepository(JdbcTemplate jdbcTemplate, JdbcClient jdbcClient) {
        this.jdbcTemplate = jdbcTemplate;
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<UserSummary> list(Instant cursorCreatedAt, UUID cursorId, int limit) {
        return jdbcTemplate.execute((java.sql.Connection conn) -> {
            try (CallableStatement cs = conn.prepareCall("{call rw_sp_get_users(?, ?, ?, ?)}")) {
                cs.setInt(1, limit);
                if (cursorCreatedAt == null) {
                    cs.setNull(2, Types.TIMESTAMP_WITH_TIMEZONE);
                } else {
                    cs.setTimestamp(2, Timestamp.from(cursorCreatedAt));
                }
                if (cursorId == null) {
                    cs.setNull(3, Types.OTHER);
                } else {
                    cs.setObject(3, cursorId);
                }
                cs.registerOutParameter(4, Types.OTHER);
                cs.execute();
                List<UserSummary> results = new ArrayList<>();
                try (ResultSet rs = (ResultSet) cs.getObject(4)) {
                    while (rs.next()) {
                        results.add(mapRow(rs));
                    }
                }
                return results;
            }
        });
    }

    @Override
    public Optional<UserSummary> findById(UUID id) {
        return jdbcClient.sql("SELECT * FROM rw_fn_find_user_by_id(:id)")
                .param("id", id)
                .query((rs, rowNum) -> mapRow(rs))
                .optional();
    }

    private UserSummary mapRow(ResultSet rs) throws SQLException {
        return new UserSummary(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("full_name"),
                rs.getString("position"),
                rs.getTimestamp("created_at").toInstant());
    }
}
