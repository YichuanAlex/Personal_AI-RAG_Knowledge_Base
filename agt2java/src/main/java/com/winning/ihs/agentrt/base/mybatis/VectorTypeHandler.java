package com.winning.ihs.agentrt.base.mybatis;

import org.apache.ibatis.type.TypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * MyBatis TypeHandler — float[] ↔ pgvector 格式字符串 '[0.1,0.2,...]'。
 * 用于 agentrt_memory.embedding 列的读写。
 */
@MappedTypes(float[].class)
@MappedJdbcTypes(JdbcType.VARCHAR)
public class VectorTypeHandler implements TypeHandler<float[]> {

    @Override
    public void setParameter(PreparedStatement ps, int i, float[] parameter, JdbcType jdbcType) throws SQLException {
        if (parameter == null || parameter.length == 0) {
            ps.setNull(i, java.sql.Types.OTHER); // pgvector 类型用 OTHER 避免 VARCHAR 类型冲突
        } else {
            StringBuilder sb = new StringBuilder("[");
            for (int j = 0; j < parameter.length; j++) {
                if (j > 0) sb.append(",");
                sb.append(parameter[j]);
            }
            sb.append("]");
            ps.setObject(i, sb.toString(), java.sql.Types.OTHER);
        }
    }

    @Override
    public float[] getResult(ResultSet rs, String columnName) throws SQLException {
        String value = rs.getString(columnName);
        return parseVector(value);
    }

    @Override
    public float[] getResult(ResultSet rs, int columnIndex) throws SQLException {
        String value = rs.getString(columnIndex);
        return parseVector(value);
    }

    @Override
    public float[] getResult(java.sql.CallableStatement cs, int columnIndex) throws SQLException {
        String value = cs.getString(columnIndex);
        return parseVector(value);
    }

    private float[] parseVector(String value) {
        if (value == null || value.isEmpty()) return null;
        // pgvector 格式: [0.1,0.2,0.3,...]
        String stripped = value.substring(1, value.length() - 1); // 去掉 [ ]
        String[] parts = stripped.split(",");
        float[] result = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            result[i] = Float.parseFloat(parts[i].trim());
        }
        return result;
    }
}