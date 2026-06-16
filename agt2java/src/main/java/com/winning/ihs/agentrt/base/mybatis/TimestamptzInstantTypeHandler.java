package com.winning.ihs.agentrt.base.mybatis;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** MyBatis：Instant ↔ PostgreSQL TIMESTAMPTZ
 *  <p>
 *  PG JDBC 驱动不支持 setObject(Instant, Types.TIMESTAMP_WITH_TIMEZONE)，
 *  需先转为 OffsetDateTime（UTC）再写入。读取时 getObject(Instant.class) 可直接工作。 */
@MappedTypes(Instant.class)
public class TimestamptzInstantTypeHandler extends BaseTypeHandler<Instant> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Instant parameter, JdbcType jdbcType)
            throws SQLException {
        // PG JDBC 要求 OffsetDateTime，不能直接传 Instant + TIMESTAMP_WITH_TIMEZONE
        ps.setObject(i, parameter.atOffset(ZoneOffset.UTC));
    }

    @Override
    public Instant getNullableResult(ResultSet rs, String columnName) throws SQLException {
        OffsetDateTime odt = rs.getObject(columnName, OffsetDateTime.class);
        return odt != null ? odt.toInstant() : null;
    }

    @Override
    public Instant getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        OffsetDateTime odt = rs.getObject(columnIndex, OffsetDateTime.class);
        return odt != null ? odt.toInstant() : null;
    }

    @Override
    public Instant getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        OffsetDateTime odt = cs.getObject(columnIndex, OffsetDateTime.class);
        return odt != null ? odt.toInstant() : null;
    }
}
