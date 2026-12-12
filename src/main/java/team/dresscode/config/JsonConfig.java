package team.dresscode.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;

/** 요청 JSON의 값 타입이 명세와 다르면 알아서 바꾸지 않고 거절하게 한다. */
@Configuration
class JsonConfig {
    /** 글자 자리에 숫자나 참·거짓이 오면 거절한다. 나머지 타입은 application.properties의 설정이 막는다. */
    @Bean
    JsonMapperBuilderCustomizer rejectScalarsForText() {
        return builder -> builder.withCoercionConfig(LogicalType.Textual, config -> config
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
    }
}
