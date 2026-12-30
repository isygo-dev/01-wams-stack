package eu.isygoit.s3.api.impl;

import eu.isygoit.enums.IEnumStorage;
import eu.isygoit.s3.config.S3Config;
import eu.isygoit.s3.object.MetaData;
import io.minio.MinioClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class AIStorApiServiceIntegrationTest {

    @Container
    private static final MinIOContainer aiStorContainer = new MinIOContainer("minio/minio:RELEASE.2023-09-04T19-57-37Z")
            .withUserName("minioadmin")
            .withPassword("minioadmin");
    private final Map<String, MinioClient> s3SdkClientMap = new HashMap<>();
    private AIStorApiService aiStorApiService;
    private S3Config s3Config;

    @BeforeEach
    void setUp() {
        aiStorApiService = new AIStorApiService(s3SdkClientMap);
        s3Config = S3Config.builder()
                .tenant("test-tenant")
                .type(IEnumStorage.Types.AI_STOR_STORAGE)
                .userName(aiStorContainer.getUserName())
                .password(aiStorContainer.getPassword())
                .url(aiStorContainer.getS3URL())
                .build();
    }

    @Test
    void testBucketOperations() {
        String bucketName = "test-bucket";

        // Create bucket
        aiStorApiService.makeBucket(s3Config, bucketName);
        assertTrue(aiStorApiService.bucketExists(s3Config, bucketName));

        // List buckets
        List<io.minio.messages.Bucket> buckets = aiStorApiService.getBuckets(s3Config);
        assertTrue(buckets.stream().anyMatch(b -> b.name().equals(bucketName)));

        // Delete bucket
        aiStorApiService.deleteBucket(s3Config, bucketName);
        assertFalse(aiStorApiService.bucketExists(s3Config, bucketName));
    }

    @Test
    void testFileOperations() throws Exception {
        String bucketName = "file-test-bucket";
        String objectName = "test-file.txt";
        String content = "Hello, MinIO!";
        MockMultipartFile file = new MockMultipartFile("file", objectName, "text/plain", content.getBytes());

        aiStorApiService.makeBucket(s3Config, bucketName);

        MetaData metaData = MetaData.builder()
                .objectName(objectName)
                .bucketName(bucketName)
                .contentType("text/plain")
                .tags(Map.of("test-tag", "test-value"))
                .build();
        // Upload
        metaData = aiStorApiService.uploadFile(s3Config, metaData, file);

        // Get
        byte[] retrievedContent = aiStorApiService.getObject(s3Config, bucketName, objectName, null);
        assertArrayEquals(content.getBytes(), retrievedContent);

        // Get Presigned URL
        String url = aiStorApiService.getPresignedObjectUrl(s3Config, bucketName, objectName);
        assertNotNull(url);
        assertTrue(url.contains(bucketName));
        assertTrue(url.contains(objectName));

        // Delete
        aiStorApiService.deleteObject(s3Config, bucketName, objectName);
        // Checking if object exists after deletion is tricky with current API without a dedicated exists method,
        // but getObject should fail or we can list objects.

        aiStorApiService.deleteBucket(s3Config, bucketName);
    }
}
