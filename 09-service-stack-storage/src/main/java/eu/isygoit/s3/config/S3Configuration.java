package eu.isygoit.s3.config;


import io.minio.MinioClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.s3.S3Client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


/**
 * The type S 3 configuration.
 */
@Configuration
public class S3Configuration {

    /**
     * S3 SDK client map.
     *
     * @return the S3 SDK client map
     */
    @Bean
    public Map<String, MinioClient> s3SdkClientMap() {
        return new ConcurrentHashMap<>();
    }

    /**
     * S 3 client map map.
     *
     * @return the map
     */
    @Bean
    public Map<String, S3Client> s3ClientMap() {
        return new ConcurrentHashMap<>();
    }
}
