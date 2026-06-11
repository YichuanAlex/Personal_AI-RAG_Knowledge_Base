package com.winning.ihs.agentrt.base.convert;

import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * JPA：Long 毫秒 ↔ CHAR(19) {@code yyyy-MM-dd HH:mm:ss}。
 */
@Converter(autoApply = false)
public class Char19TimestampConverter implements AttributeConverter<Long, String> {

    @Override
    public String convertToDatabaseColumn(Long attribute) {
        return AgentRtTime.format(attribute);
    }

    @Override
    public Long convertToEntityAttribute(String dbData) {
        return AgentRtTime.parse(dbData);
    }
}
