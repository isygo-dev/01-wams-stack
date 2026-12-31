package eu.isygoit.jwt.interceptor;

import eu.isygoit.jwt.JwtService;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Adds to a Feign call the key of the API it targets, and no other one.
 */
@Component
public class InternalApiKeyInterceptor implements RequestInterceptor {

    private final InternalApiKeys internalApiKeys;
    private final String serviceId;

    public InternalApiKeyInterceptor(InternalApiKeys internalApiKeys,
                                     @Value("${spring.application.name:}") String serviceId) {
        this.internalApiKeys = internalApiKeys;
        this.serviceId = serviceId;
    }

    @Override
    public void apply(RequestTemplate requestTemplate) {
        if (requestTemplate.feignTarget() == null) {
            return;
        }
        internalApiKeys.keyFor(requestTemplate.feignTarget().url() + requestTemplate.path()).ifPresent(key -> {
            requestTemplate.header(InternalApiKeys.HEADER, key);
            requestTemplate.header(JwtService.X_SERVICE_ID, serviceId);
        });
    }
}
