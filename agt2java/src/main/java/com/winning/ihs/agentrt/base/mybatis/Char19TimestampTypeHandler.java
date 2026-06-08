package com.winning.ihs.agentrt.base.mybatis;

import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
    * MyBatis：Long 毫秒 ↔ 库表 CHAR(19) {@code yyyy-MM-dd HH:mm:ss}
 */
@MappedTypes(Long.class)
@MappedJdbcTypes(JdbcType.CHAR)
public class Char19TimestampTypeHandler extends BaseTypeHandler<Long> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Long parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, AgentRtTime.format(parameter));
    }

    @Override
    public Long getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return AgentRtTime.parse(rs.getString(columnName));
    }

    @Override
    public Long getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return AgentRtTime.parse(rs.getString(columnIndex));
    }

    @Override
    public Long getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return AgentRtTime.parse(cs.getString(columnIndex));
    }
}
