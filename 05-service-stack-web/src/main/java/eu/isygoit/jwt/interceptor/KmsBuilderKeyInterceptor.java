package eu.isygoit.jwt.interceptor;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import lombok.extern.slf4j.Slf4j;

/**
 * Adds the dedicated service key required by the KMS token builder. The key is only sent on the builder route.
 */
@Slf4j
public class KmsBuilderKeyInterceptor implements RequestInterceptor {

    /**
     * Header carrying the key of a service allowed to build tokens.
     */
    public static final String HEADER = "X-KMS-BUILDER-KEY";

    private final String serviceKey;

    public KmsBuilderKeyInterceptor(String serviceKey) {
        this.serviceKey = serviceKey;
    }

    @Override
    public void apply(RequestTemplate requestTemplate) {
        if (!requestTemplate.path().endsWith("/builder")) {
            return;
        }
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("app.security.internal.token-builder-key is not configured: KMS will refuse to build the token");
            return;
        }
        requestTemplate.header(HEADER, serviceKey);
    }
}
