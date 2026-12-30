package eu.isygoit.s3.api.impl;

import eu.isygoit.enums.IEnumLogicalOperator;
import eu.isygoit.exception.AIStorS3BucketException;
import eu.isygoit.s3.api.IAIStorApiService;
import eu.isygoit.s3.config.S3Config;
import eu.isygoit.s3.object.FileStorage;
import eu.isygoit.s3.object.MetaData;
import eu.isygoit.s3.object.S3PresignedUrlOptions;
import io.minio.*;
import io.minio.http.Method;
import io.minio.messages.*;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * The AIStor S3 API service implementation.
 */
@Slf4j
public class AIStorApiService implements IAIStorApiService {

    private static final int MAX_RETRIES = 3;
    private static final int RETRY_DELAY_MS = 1000;
    private static final int DEFAULT_PRESIGNED_URL_EXPIRY_HOURS = 2;

    private final Map<String, MinioClient> s3SdkClientMap;

    /**
     * Instantiates a new AIStor API service.
     *
     * @param s3SdkClientMap the S3 SDK client map
     */
    public AIStorApiService(Map<String, MinioClient> s3SdkClientMap) {
        this.s3SdkClientMap = s3SdkClientMap;
    }

    @Override
    public MinioClient getConnection(S3Config config) {
        validateConfig(config);
        return s3SdkClientMap.computeIfAbsent(config.getTenant(), k -> {
            try {
                return MinioClient.builder()
                        .endpoint(config.getUrl())
                        .credentials(config.getUserName(), config.getPassword())
                        .build();
            } catch (Exception e) {
                log.error("Failed to create AIStor client for tenant: {}", config.getTenant(), e);
                throw new AIStorS3BucketException("Failed to initialize AIStor client", e);
            }
        });
    }

    @Override
    public void updateConnection(S3Config config) {
        validateConfig(config);
        try {
            MinioClient client = MinioClient.builder()
                    .endpoint(config.getUrl())
                    .credentials(config.getUserName(), config.getPassword())
                    .build();
            s3SdkClientMap.put(config.getTenant(), client);
            log.info("Updated AIStor connection for tenant: {}", config.getTenant());
        } catch (Exception e) {
            log.error("Failed to update AIStor connection for tenant: {}", config.getTenant(), e);
            throw new AIStorS3BucketException("Failed to update AIStor connection", e);
        }
    }

    @Override
    public boolean bucketExists(S3Config config, String bucketName) {
        validateBucketName(bucketName);
        return executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                return client.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error checking bucket existence", e);
            }
        });
    }

    @Override
    public void setVersioningBucket(S3Config config, String bucketName, boolean status) {
        validateBucketName(bucketName);
        executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                VersioningConfiguration versionConfig = new VersioningConfiguration(
                        status ? VersioningConfiguration.Status.ENABLED : VersioningConfiguration.Status.SUSPENDED, true);
                client.setBucketVersioning(
                        SetBucketVersioningArgs.builder().bucket(bucketName).config(versionConfig).build());
                log.info("Set versioning {} for bucket: {}", status ? "enabled" : "suspended", bucketName);
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error setting bucket versioning", e);
            }
            return null;
        });
    }

    @Override
    public void makeBucket(S3Config config, String bucketName) {
        validateBucketName(bucketName);
        executeWithRetry(() -> {
            try {
                if (!bucketExists(config, bucketName)) {
                    MinioClient client = getConnection(config);
                    client.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
                    log.info("Created bucket: {}", bucketName);
                }
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error creating bucket: " + bucketName, e);
            }
            return null;
        });
    }

    /**
     * Upload un fichier et retourne ses métadonnées réelles après upload (statObject).
     */
    @Override
    public MetaData uploadFile(S3Config config, MetaData metaData, MultipartFile file) {
        validateUploadParams(metaData.getBucketName(), metaData.getPath(), metaData.getObjectName(), file);
        return executeWithRetry(() -> {
            try {
                makeBucket(config, metaData.getBucketName());
                MinioClient client = getConnection(config);
                String fullPath = metaData.getPath() != null && !metaData.getPath().isEmpty() ? metaData.getPath() + "/" + metaData.getObjectName() : metaData.getObjectName();
                client.putObject(PutObjectArgs.builder()
                        .bucket(metaData.getBucketName())
                        .object(fullPath)
                        .tags(metaData.getTags())
                        .contentType(metaData.getContentType() != null ? metaData.getContentType() : file.getContentType())
                        .stream(file.getInputStream(), file.getSize(), -1)
                        .build());
                log.info("Uploaded file: {} to bucket: {}", fullPath, metaData.getBucketName());
                // Get all real meta-data upload
                StatObjectResponse stat = client.statObject(StatObjectArgs.builder().bucket(metaData.getBucketName()).object(fullPath).build());
                Tags tags = client.getObjectTags(GetObjectTagsArgs.builder().bucket(metaData.getBucketName()).object(fullPath).build());
                return MetaData.builder()
                        .objectName(metaData.getObjectName())
                        .bucketName(metaData.getBucketName())
                        .path(metaData.getPath())
                        .size(stat.size())
                        .contentType(stat.contentType())
                        .etag(stat.etag())
                        .versionID(stat.versionId())
                        .lastModified(stat.lastModified() != null ? stat.lastModified().toString() : null)
                        .tags(tags.get())
                        .build();
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error uploading file: " + metaData.getObjectName(), e);
            }
        });
    }

    @Override
    public byte[] getObject(S3Config config, String bucketName, String objectName, String versionID) {
        validateObjectParams(bucketName, objectName);
        return executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                GetObjectArgs.Builder args = GetObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectName);
                if (StringUtils.hasText(versionID)) {
                    args.versionId(versionID);
                }
                try (InputStream stream = client.getObject(args.build())) {
                    return IOUtils.toByteArray(stream);
                }
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error retrieving object: " + objectName, e);
            }
        });
    }

    @Override
    public InputStream getObjectStream(S3Config config, String bucketName, String objectName, String versionID) {
        validateObjectParams(bucketName, objectName);
        return executeWithRetry(() -> {
            try {
                GetObjectArgs.Builder args = GetObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectName);
                if (StringUtils.hasText(versionID)) {
                    args.versionId(versionID);
                }
                return getConnection(config).getObject(args.build());
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error retrieving object: " + objectName, e);
            }
        });
    }

    @Override
    public String getPresignedObjectUrl(S3Config config, String bucketName, String objectName) {
        return getPresignedObjectUrl(config, bucketName, objectName, S3PresignedUrlOptions.builder()
                .method(S3PresignedUrlOptions.Method.GET)
                .expirationSeconds(TimeUnit.HOURS.toSeconds(DEFAULT_PRESIGNED_URL_EXPIRY_HOURS))
                .build());
    }

    @Override
    public String getPresignedObjectUrl(S3Config config, String bucketName, String objectName,
                                        S3PresignedUrlOptions options) {
        validateObjectParams(bucketName, objectName);
        validatePresignedUrlOptions(options);
        return executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                GetPresignedObjectUrlArgs.Builder request = GetPresignedObjectUrlArgs.builder()
                        .method(Method.valueOf(options.getMethod().name()))
                        .bucket(bucketName)
                        .object(objectName)
                        .expiry(Math.toIntExact(options.getExpirationSeconds()), TimeUnit.SECONDS);
                if (StringUtils.hasText(options.getVersionId())) {
                    request.versionId(options.getVersionId());
                }
                Map<String, String> headers = new java.util.LinkedHashMap<>();
                if (StringUtils.hasText(options.getContentType())) {
                    headers.put("Content-Type", options.getContentType());
                }
                if (!headers.isEmpty()) {
                    request.extraHeaders(headers);
                }
                Map<String, String> query = new java.util.LinkedHashMap<>();
                if (StringUtils.hasText(options.getResponseContentType())) {
                    query.put("response-content-type", options.getResponseContentType());
                }
                if (StringUtils.hasText(options.getResponseContentDisposition())) {
                    query.put("response-content-disposition", options.getResponseContentDisposition());
                }
                if (!query.isEmpty()) {
                    request.extraQueryParams(query);
                }
                return client.getPresignedObjectUrl(request.build());
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error generating presigned URL for: " + objectName, e);
            }
        });
    }

    private void validatePresignedUrlOptions(S3PresignedUrlOptions options) {
        if (options == null || options.getMethod() == null) {
            throw new IllegalArgumentException("AIStor presigned URL options and method are required");
        }
        if (options.getExpirationSeconds() < 1 || options.getExpirationSeconds() > 604_800L) {
            throw new IllegalArgumentException("AIStor presigned URL expiration must be between 1 and 604800 seconds");
        }
        if (options.getMethod() != S3PresignedUrlOptions.Method.PUT
                && StringUtils.hasText(options.getContentType())) {
            throw new IllegalArgumentException("Content type is only valid for presigned PUT URLs");
        }
        if (options.getMethod() != S3PresignedUrlOptions.Method.GET
                && (StringUtils.hasText(options.getResponseContentType())
                || StringUtils.hasText(options.getResponseContentDisposition()))) {
            throw new IllegalArgumentException("Response overrides are only valid for presigned GET URLs");
        }
        if (options.getMethod() == S3PresignedUrlOptions.Method.PUT
                && StringUtils.hasText(options.getVersionId())) {
            throw new IllegalArgumentException("A version ID cannot be specified for presigned PUT URLs");
        }
    }

    @Override
    public void deleteObject(S3Config config, String bucketName, String objectName) {
        validateObjectParams(bucketName, objectName);
        executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                client.removeObject(RemoveObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectName)
                        .build());
                log.info("Deleted object: {} from bucket: {}", objectName, bucketName);
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error deleting object: " + objectName, e);
            }
            return null;
        });
    }

    @Override
    public List<FileStorage> getObjectByTags(S3Config config, String bucketName,
                                             Map<String, String> tags, IEnumLogicalOperator.Types condition) {
        validateBucketName(bucketName);
        if (tags == null || tags.isEmpty()) {
            throw new IllegalArgumentException("Tags cannot be null or empty");
        }
        return executeWithRetry(() -> {
            try {
                List<FileStorage> listFileStorage = new ArrayList<>();
                List<FileStorage> allObjects = getObjects(config, bucketName);
                MinioClient client = getConnection(config);

                for (FileStorage object : allObjects) {
                    Tags tagsList = client.getObjectTags(GetObjectTagsArgs.builder()
                            .bucket(bucketName)
                            .object(object.objectName)
                            .build());

                    boolean accepted = condition == IEnumLogicalOperator.Types.AND
                            ? tagsList.get().entrySet().containsAll(tags.entrySet())
                            : !Collections.disjoint(tagsList.get().values(), tags.values());

                    if (accepted) {
                        object.tags = tagsList.get().values().stream()
                                .filter(tags.values()::contains)
                                .distinct()
                                .collect(Collectors.toList());
                        listFileStorage.add(object);
                    }
                }
                return listFileStorage;
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error retrieving objects by tags", e);
            }
        });
    }

    @Override
    public List<FileStorage> getObjects(S3Config config, String bucketName) {
        validateBucketName(bucketName);
        return executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                Iterable<Result<Item>> results = client.listObjects(ListObjectsArgs.builder()
                        .bucket(bucketName)
                        .includeVersions(true)
                        .recursive(true)
                        .build());
                List<FileStorage> listFileStorage = new ArrayList<>();
                for (Result<Item> result : results) {
                    Item item = result.get();
                    FileStorage fileObject = new FileStorage();
                    fileObject.objectName = item.objectName();
                    fileObject.size = item.size();
                    fileObject.etag = item.etag();
                    fileObject.lastModified = item.lastModified();
                    fileObject.versionID = item.versionId();
                    fileObject.currentVersion = item.isLatest();
                    listFileStorage.add(fileObject);
                }
                return listFileStorage;
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error listing objects in bucket: " + bucketName, e);
            }
        });
    }

    @Override
    public void updateTags(S3Config config, String bucketName, String objectName, Map<String, String> tags) {
        validateObjectParams(bucketName, objectName);
        if (tags == null) {
            throw new IllegalArgumentException("Tags cannot be null");
        }
        executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                client.setObjectTags(SetObjectTagsArgs.builder()
                        .bucket(bucketName)
                        .object(objectName)
                        .tags(tags)
                        .build());
                log.info("Updated tags for object: {} in bucket: {}", objectName, bucketName);
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error updating tags for object: " + objectName, e);
            }
            return null;
        });
    }

    @Override
    public void deleteObjects(S3Config config, String bucketName, List<DeleteObject> objects) {
        validateBucketName(bucketName);
        if (objects == null || objects.isEmpty()) {
            throw new IllegalArgumentException("Objects list cannot be null or empty");
        }
        executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                Iterable<Result<DeleteError>> results = client.removeObjects(
                        RemoveObjectsArgs.builder().bucket(bucketName).objects(objects).build());
                List<DeleteError> errors = new ArrayList<>();
                for (Result<DeleteError> result : results) {
                    errors.add(result.get());
                }
                if (!errors.isEmpty()) {
                    log.error("Errors occurred while deleting objects: {}", errors);
                    throw new AIStorS3BucketException("Failed to delete some objects");
                }
                log.info("Deleted {} objects from bucket: {}", objects.size(), bucketName);
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error deleting objects from bucket: " + bucketName, e);
            }
            return null;
        });
    }

    @Override
    public void deleteBucket(S3Config config, String bucketName) {
        validateBucketName(bucketName);
        executeWithRetry(() -> {
            try {
                if (bucketExists(config, bucketName)) {
                    MinioClient client = getConnection(config);
                    client.removeBucket(RemoveBucketArgs.builder().bucket(bucketName).build());
                    log.info("Deleted bucket: {}", bucketName);
                }
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error deleting bucket: " + bucketName, e);
            }
            return null;
        });
    }

    @Override
    public List<Bucket> getBuckets(S3Config config) {
        validateConfig(config);
        return executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                List<Bucket> buckets = client.listBuckets();
                log.info("Retrieved {} buckets for tenant: {}", buckets.size(), config.getTenant());
                return buckets;
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error listing buckets", e);
            }
        });
    }

    @Override
    public MetaData getMetaData(S3Config config, String bucketName, String objectName, String versionID) {
        validateObjectParams(bucketName, objectName);
        return executeWithRetry(() -> {
            try {
                MinioClient client = getConnection(config);
                StatObjectArgs.Builder args = StatObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectName);
                if (StringUtils.hasText(versionID)) {
                    args.versionId(versionID);
                }
                StatObjectResponse stat = client.statObject(args.build());
                Tags tags = client.getObjectTags(GetObjectTagsArgs.builder().bucket(bucketName).object(objectName).build());
                return MetaData.builder()
                        .objectName(objectName)
                        .bucketName(bucketName)
                        .size(stat.size())
                        .contentType(stat.contentType())
                        .etag(stat.etag())
                        .versionID(stat.versionId())
                        .lastModified(stat.lastModified() != null ? stat.lastModified().toString() : null)
                        .tags(tags.get())
                        .build();
            } catch (Exception e) {
                throw new AIStorS3BucketException("Error retrieving metadata for object: " + objectName, e);
            }
        });
    }

    private <T> T executeWithRetry(Supplier<T> operation) {
        int attempt = 0;
        while (attempt < MAX_RETRIES) {
            try {
                return operation.get();
            } catch (AIStorS3BucketException e) {
                attempt++;
                if (attempt == MAX_RETRIES) {
                    throw e;
                }
                try {
                    Thread.sleep((long) RETRY_DELAY_MS * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new AIStorS3BucketException("Retry interrupted", ie);
                }
                log.warn("Retrying operation, attempt {}/{}", attempt, MAX_RETRIES);
            }
        }
        throw new AIStorS3BucketException("Operation failed after maximum retries");
    }

    private void validateConfig(S3Config config) {
        if (config == null || !StringUtils.hasText(config.getTenant()) ||
                !StringUtils.hasText(config.getUrl()) ||
                !StringUtils.hasText(config.getUserName()) ||
                !StringUtils.hasText(config.getPassword())) {
            throw new IllegalArgumentException("Invalid storage configuration");
        }
    }

    private void validateBucketName(String bucketName) {
        if (!StringUtils.hasText(bucketName)) {
            throw new IllegalArgumentException("Bucket name cannot be empty");
        }
    }

    private void validateObjectParams(String bucketName, String objectName) {
        validateBucketName(bucketName);
        if (!StringUtils.hasText(objectName)) {
            throw new IllegalArgumentException("Object name cannot be empty");
        }
    }

    private void validateUploadParams(String bucketName, String path, String objectName, MultipartFile file) {
        validateObjectParams(bucketName, objectName);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Multipart file cannot be null or empty");
        }
    }

    @FunctionalInterface
    private interface Supplier<T> {
        /**
         * Get t.
         *
         * @return the t
         * @throws AIStorS3BucketException the AIStor S3 bucket exception
         */
        T get() throws AIStorS3BucketException;
    }
}