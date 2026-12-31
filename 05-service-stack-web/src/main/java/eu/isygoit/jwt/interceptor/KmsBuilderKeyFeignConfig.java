package eu.isygoit.jwt.interceptor;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

/**
 * Feign configuration of the KMS token client only. Deliberately not annotated with {@code @Configuration}, so that
 * the key is never added to the other Feign clients.
 */
public class KmsBuilderKeyFeignConfig {

    @Bean
    public RequestInterceptor kmsBuilderKeyInterceptor(@Value("${app.security.internal.token-builder-key:}") String serviceKey) {
        return new KmsBuilderKeyInterceptor(serviceKey);
    }
}
