package eu.isygoit.s3.object;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Provider-neutral options for generating an S3-compatible presigned URL.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class S3PresignedUrlOptions {

    public enum Method {
        GET,
        PUT,
        DELETE,
        HEAD
    }

    private Method method;
    private long expirationSeconds;
    private String versionId;
    private String contentType;
    private String responseContentType;
    private String responseContentDisposition;
}
