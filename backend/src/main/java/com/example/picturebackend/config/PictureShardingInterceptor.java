package com.example.picturebackend.config;

import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.example.picturebackend.mapper.PictureMapper;
import com.example.picturebackend.model.entity.Picture;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.stereotype.Component;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Route generated PictureMapper SQL before JDBC prepares it, including pagination counts. */
@Component
@Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
        args = {Connection.class, Integer.class}))
public class PictureShardingInterceptor implements Interceptor {
    private static final String MAPPER = PictureMapper.class.getName() + ".";
    private static final Pattern TABLE = Pattern.compile("(?i)\\b(from|update|into)\\s+picture\\b");
    private static final Pattern WHERE = Pattern.compile("(?i)\\bwhere\\b");
    private static final Pattern ID = Pattern.compile("(?i)\\bid\\s*=\\s*\\?");
    private static final Pattern SPACE = Pattern.compile("(?i)\\bspaceId\\s*=\\s*\\?");
    private static final Pattern PUBLIC = Pattern.compile("(?i)\\bspaceId\\s+is\\s+null\\b");
    private final boolean enabled;
    private final int level;
    private final DataSourceProperties db;
    private volatile Boolean registered;

    public PictureShardingInterceptor(DataSourceProperties db, Environment env) {
        this.db = db;
        enabled = env.getProperty("APP_PICTURE_SHARDING", Boolean.class, false);
        level = env.getProperty("APP_SHARD_MIN_LEVEL", Integer.class, 2);
        if (level < 0 || level > 2) throw new IllegalArgumentException("APP_SHARD_MIN_LEVEL must be 0..2");
    }

    // MySQL DDL implicitly commits. Keep this connection independent of the upload transaction.
    private void ddl(String sql) throws SQLException {
        SimpleDriverDataSource separate = db.initializeDataSourceBuilder().type(SimpleDriverDataSource.class).build();
        try (Connection c = separate.getConnection(); Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    // Create the registry before any upload opens a REPEATABLE READ snapshot.
    @javax.annotation.PostConstruct
    public void initialize() throws SQLException {
        if (!enabled) return;
        ddl("CREATE TABLE IF NOT EXISTS picture_shard_route (pictureId BIGINT PRIMARY KEY, " +
                "spaceId BIGINT NOT NULL, INDEX idx_shard_space(spaceId)) ENGINE=InnoDB");
        registered = true;
    }

    private boolean hasRoutes(Connection c) throws SQLException {
        if (registered != null) return registered;
        // Disabling new writes to shards must not hide earlier pictures.
        if (!"MySQL".equalsIgnoreCase(c.getMetaData().getDatabaseProductName())) {
            registered = false;
        } else {
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() " +
                    "AND table_name='picture_shard_route'")) {
                registered = rs.next();
            }
        }
        return registered;
    }

    private static String physical(long id) throws SQLException {
        if (id <= 0) throw new SQLException("Invalid picture shard");
        return "picture_" + id;
    }

    private static Long find(Connection c, String sql, long value) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    private String insertTable(Connection c, Picture picture) throws SQLException {
        Long space = picture.getSpaceId();
        if (!enabled || space == null) return "picture";
        Long actual = find(c, "SELECT spaceLevel FROM space WHERE id=? AND spaceType=1 AND isDelete=0", space);
        if (actual == null || actual < level) return "picture";
        if (c.getAutoCommit() || picture.getId() == null) throw new SQLException("Sharded insert requires a transaction and id");
        String name = physical(space);
        if (find(c, "SELECT 1 FROM picture_shard_route WHERE spaceId=? LIMIT 1", space) == null) {
            ddl("CREATE TABLE IF NOT EXISTS " + name + " LIKE picture");
        }
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO picture_shard_route(pictureId,spaceId) VALUES (?,?)")) {
            ps.setLong(1, picture.getId());
            ps.setLong(2, space);
            ps.executeUpdate();
        }
        return name;
    }

    private static Long parameter(BoundSql bound, Pattern field) {
        String sql = bound.getSql();
        Matcher where = WHERE.matcher(sql);
        Matcher m = field.matcher(sql);
        if (!where.find() || !m.find(where.end())) return null;
        int index = 0;
        for (int i = 0; i < m.start(); i++) if (sql.charAt(i) == '?') index++;
        String property = bound.getParameterMappings().get(index).getProperty();
        Object bean = bound.getParameterObject();
        Object value = bound.hasAdditionalParameter(property) ? bound.getAdditionalParameter(property)
                : bean instanceof Number || bean instanceof String ? bean
                : SystemMetaObject.forObject(bean).getValue(property);
        return value == null ? null : Long.valueOf(value.toString());
    }

    private String resolve(Connection c, BoundSql bound, SqlCommandType command) throws SQLException {
        if (command == SqlCommandType.INSERT) return insertTable(c, (Picture) bound.getParameterObject());
        Long id = parameter(bound, ID);
        if (id != null) {
            Long space = find(c, "SELECT spaceId FROM picture_shard_route WHERE pictureId=?", id);
            return space == null ? "picture" : physical(space);
        }
        if (command != SqlCommandType.SELECT) throw new SQLException("Picture update requires an id");
        if (PUBLIC.matcher(bound.getSql()).find()) return "picture";
        Long space = parameter(bound, SPACE);
        List<String> sources = new ArrayList<>();
        sources.add("SELECT * FROM picture");
        String filter = space == null ? "" : " WHERE spaceId=?";
        try (PreparedStatement ps = c.prepareStatement("SELECT DISTINCT spaceId FROM picture_shard_route" + filter)) {
            if (space != null) ps.setLong(1, space);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) sources.add("SELECT * FROM " + physical(rs.getLong(1)));
            }
        }
        // Keep filters, grouping, ordering and LIMIT outside the union.
        return sources.size() == 1 ? "picture" : "(" + String.join(" UNION ALL ", sources) + ") picture";
    }

    @Override
    public Object intercept(Invocation call) throws Throwable {
        StatementHandler handler = PluginUtils.realTarget(call.getTarget());
        MappedStatement ms = (MappedStatement) SystemMetaObject.forObject(handler).getValue("delegate.mappedStatement");
        if (ms.getId().startsWith(MAPPER)) {
            Connection c = (Connection) call.getArgs()[0];
            BoundSql bound = handler.getBoundSql();
            Matcher match = TABLE.matcher(bound.getSql());
            if (match.find() && hasRoutes(c)) {
                String table = resolve(c, bound, ms.getSqlCommandType());
                String replacement = Matcher.quoteReplacement(match.group(1) + " " + table);
                PluginUtils.mpBoundSql(bound).sql(match.replaceFirst(replacement));
            }
        }
        return call.proceed();
    }
}
