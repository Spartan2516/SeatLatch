package io.github.spartan2516.seatrush;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** A throwaway PostgreSQL server on a random port. Its temporary data directory is deleted on close. */
final class LabDatabase implements AutoCloseable {

    private final EmbeddedPostgres server;
    private final Connection connection;

    private LabDatabase(EmbeddedPostgres server, Connection connection) {
        this.server = server;
        this.connection = connection;
    }

    static LabDatabase start() throws IOException, SQLException {
        // The embedded server disables durable commits by default. Restore PostgreSQL's own defaults
        // so that measured latency includes flushing each commit to disk.
        EmbeddedPostgres server = EmbeddedPostgres.builder()
                .setServerConfig("fsync", "on")
                .setServerConfig("synchronous_commit", "on")
                .start();
        LabDatabase database = new LabDatabase(server, server.getPostgresDatabase().getConnection());
        try (InputStream script = LabDatabase.class.getResourceAsStream("/unsafe-lab.sql");
             Statement statement = database.connection.createStatement()) {
            statement.execute(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        return database;
    }

    String url() {
        return server.getJdbcUrl("postgres", "postgres");
    }

    List<Long> createStudents(int count) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO students (student_number, full_name)
                SELECT 'S' || n, 'Student ' || n FROM generate_series(1, ?) AS n
                RETURNING id
                """)) {
            statement.setInt(1, count);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    ids.add(rows.getLong(1));
                }
            }
        }
        return ids;
    }

    long createCourse(String code, int capacity) throws SQLException {
        return queryLong("INSERT INTO courses (code, title, capacity) VALUES ('" + code
                + "', 'Database Systems', " + capacity + ") RETURNING id");
    }

    void createUnsafeCourse(long id, int capacity) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO unsafe_lab.courses VALUES (" + id + ", " + capacity + ")");
        }
    }

    long count(String table, long courseId) throws SQLException {
        return queryLong("SELECT count(*) FROM " + table + " WHERE course_id = " + courseId);
    }

    long seatsTaken(long courseId) throws SQLException {
        return queryLong("SELECT seats_taken FROM courses WHERE id = " + courseId);
    }

    String show(String setting) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet row = statement.executeQuery("SHOW " + setting)) {
            row.next();
            return row.getString(1);
        }
    }

    private long queryLong(String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet row = statement.executeQuery(sql)) {
            row.next();
            return row.getLong(1);
        }
    }

    @Override
    public void close() throws SQLException, IOException {
        try (server) {
            connection.close();
        }
    }
}
