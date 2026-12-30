package eu.isygoit.s3.service;

import eu.isygoit.s3.api.impl.AIStorApiService;
import io.minio.MinioClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * The type AIStor service.
 */
@Slf4j
@Profile("MinIO")
@Service
public class AIStorService extends AIStorApiService {

    /**
     * Instantiates a new AIStor service.
     *
     * @param s3SdkClientMap the S3 SDK client map
     */
    @Autowired
    public AIStorService(Map<String, MinioClient> s3SdkClientMap) {
        super(s3SdkClientMap);
    }
}
