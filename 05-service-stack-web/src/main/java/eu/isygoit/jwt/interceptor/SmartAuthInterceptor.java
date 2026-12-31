package eu.isygoit.jwt.interceptor;

import eu.isygoit.jwt.JwtService;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Forwards the token of the caller. Calls made without a user token are handled by {@link InternalApiKeyInterceptor}.
 */
@Slf4j
public class SmartAuthInterceptor implements RequestInterceptor {

    @Override
    public void apply(RequestTemplate requestTemplate) {
        ServletRequestAttributes requestAttributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

        // No HTTP context (startup, scheduler): nothing to forward
        if (requestAttributes == null || requestAttributes.getRequest() == null) {
            return;
        }

        HttpServletRequest request = requestAttributes.getRequest();
        String jwtToken = request.getHeader(JwtService.AUTHORIZATION);
        if (jwtToken != null && jwtToken.startsWith("Bearer ")) {
            log.debug("JWT found - forwarding...");
            requestTemplate.header(JwtService.AUTHORIZATION, jwtToken);
            return;
        }

        requestTemplate.header(JwtService.X_AUTH_WARNING, "No authentication provided");
    }
}
