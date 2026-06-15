package com.winning.ihs.agentrt.base.mybatis;

import org.apache.ibatis.type.TypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * MyBatis TypeHandler — String ↔ PostgreSQL jsonb。
 * 用于 agentrt_memory.metadata 列的写入。
 *
 * PostgreSQL 不接受 VARCHAR → jsonb 的隐式转换，
 * 必须通过 setObject(i, value, Types.OTHER) 让 PG 驱动做显式 cast。
 */
@MappedTypes(String.class)
@MappedJdbcTypes(JdbcType.OTHER)
public class JsonbTypeHandler implements TypeHandler<String> {

    @Override
    public void setParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType) throws SQLException {
        if (parameter == null) {
            ps.setNull(i, java.sql.Types.OTHER);
        } else {
            ps.setObject(i, parameter, java.sql.Types.OTHER);
        }
    }

    @Override
    public String getResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getResult(java.sql.CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
