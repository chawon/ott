package com.watchlog.api.repo;

import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.StoryTicketDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class StoryTicketRepository {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SELECT_TICKET = """
            select code, source_log_id, source_updated_at, disclosure_flags, snapshot
            from story_tickets
            """;
    private final JdbcTemplate jdbc;

    public StoryTicketRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<StoredTicket> findByCode(String code) {
        return jdbc.query(SELECT_TICKET + "where code = ?", StoryTicketRepository::readTicket, code)
                .stream().findFirst();
    }

    public Optional<StoredTicket> findByRequest(UUID ownerId, UUID requestKey) {
        return jdbc.query(SELECT_TICKET + "where owner_user_id = ? and request_key = ?",
                StoryTicketRepository::readTicket, ownerId, requestKey).stream().findFirst();
    }

    public long countIssuedSince(UUID ownerId, OffsetDateTime since) {
        return jdbc.queryForObject("select count(*) from story_tickets where owner_user_id = ? and issued_at > ?",
                Long.class, ownerId, since);
    }

    public void insert(UUID ownerId, UUID requestKey, StoredTicket ticket, OffsetDateTime issuedAt) {
        jdbc.update("""
                insert into story_tickets
                    (code, owner_user_id, request_key, source_log_id, source_updated_at,
                     disclosure_flags, issued_at, snapshot)
                values (?, ?, ?, ?, ?, ?, ?, cast(? as jsonb))
                """, ticket.code(), ownerId, requestKey, ticket.sourceLogId(), ticket.sourceUpdatedAt(),
                ticket.disclosureFlags(), issuedAt, JSON.writeValueAsString(ticket.snapshot()));
    }

    public boolean close(UUID ownerId, String code, OffsetDateTime now) {
        return jdbc.update("""
                update story_tickets set closed_at = coalesce(closed_at, ?), snapshot = null
                where owner_user_id = ? and code = ?
                """, now, ownerId, code) == 1;
    }

    public List<OwnedTicket> listOpen(UUID ownerId, UUID logId, String cursor, int limit) {
        return jdbc.query("""
                select code, issued_at, snapshot->'title'->>'name' as name, snapshot->'title'->>'type' as type
                from story_tickets
                where owner_user_id = ? and closed_at is null
                  and (cast(? as uuid) is null or source_log_id = ?)
                  and (cast(? as varchar) is null or (issued_at, code) < (
                      select issued_at, code from story_tickets where owner_user_id = ? and code = ?
                  ))
                order by issued_at desc, code desc
                limit ?
                """, (rs, row) -> new OwnedTicket(rs.getString("code"), rs.getObject("issued_at", OffsetDateTime.class),
                        new OwnedTitle(rs.getString("name"), TitleType.valueOf(rs.getString("type")))),
                ownerId, logId, logId, cursor, ownerId, cursor, limit);
    }

    private static StoredTicket readTicket(ResultSet rs, int row) throws SQLException {
        String snapshot = rs.getString("snapshot");
        return new StoredTicket(rs.getString("code"), rs.getObject("source_log_id", UUID.class),
                rs.getObject("source_updated_at", OffsetDateTime.class), rs.getInt("disclosure_flags"),
                snapshot == null ? null : JSON.readValue(snapshot, StoryTicketDto.class));
    }

    public record StoredTicket(String code, UUID sourceLogId, OffsetDateTime sourceUpdatedAt,
                               int disclosureFlags, StoryTicketDto snapshot) {}

    public record OwnedTicket(String code, OffsetDateTime issuedAt, OwnedTitle title) {}

    public record OwnedTitle(String name, TitleType type) {}
}
