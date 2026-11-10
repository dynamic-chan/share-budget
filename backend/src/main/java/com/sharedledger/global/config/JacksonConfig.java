package com.sharedledger.global.config;

import java.io.IOException;
import java.math.BigDecimal;

import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

/**
 * 금액·비율(BigDecimal)을 항상 같은 표기로 내보낸다.
 * DB 에서 읽은 값(5001.00)과 방금 계산한 값(5001)의 scale 차이로 응답 형태가 달라지지 않도록
 * 끝자리 0 을 제거한 일반 표기(지수 표기 없음)로 직렬화한다. 예: 5001, 33.3333, 1500000
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer bigDecimalPlainSerializer() {
        return builder -> builder.serializerByType(BigDecimal.class, new JsonSerializer<BigDecimal>() {
            @Override
            public void serialize(BigDecimal value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
                gen.writeNumber(value.signum() == 0 ? "0" : value.stripTrailingZeros().toPlainString());
            }
        });
    }
}
