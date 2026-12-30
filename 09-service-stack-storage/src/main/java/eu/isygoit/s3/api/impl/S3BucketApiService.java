package eu.isygoit.s3.api.impl;

import eu.isygoit.enums.IEnumLogicalOperator;
import eu.isygoit.exception.S3BuketException;
import eu.isygoit.s3.api.IAWSS3ApiService;
import eu.isygoit.s3.config.S3Config;
import eu.isygoit.s3.object.FileStorage;
import eu.isygoit.s3.object.MetaData;
import eu.isygoit.s3.object.S3PresignedUrlOptions;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.*;

import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The type S 3 bucket api service.
 */
@Slf4j
public class S3BucketApiService implements IAWSS3ApiService {

    private static final int MAX_RETRIES = 3;
    private static final int RETRY_DELAY_MS = 1000;
    private static final int DEFAULT_PRESIGNED_URL_EXPIRY_HOURS = 2;

    private final Map<String, S3Client> s3ClientMap;

    /**
     * Instantiates a new S 3 bucket api service.
     *
     * @param s3ClientMap the s 3 client map
     */
    public S3BucketApiService(Map<String, S3Client> s3ClientMap) {
        this.s3ClientMap = s3ClientMap;
    }

    @Override
    public S3Client getConnection(S3Config config) {
        validateConfig(config);
        String clientKey = clientKey(config);
        return s3ClientMap.computeIfAbsent(clientKey, k -> {
            try {
                S3ClientBuilder builder = S3Client.builder()
                        .credentialsProvider(StaticCredentialsProvider.create(
                                AwsBasicCredentials.create(config.getUserName(), config.getPassword())))
                        .region(Region.of(StringUtils.hasText(config.getRegion())
                                ? config.getRegion()
                                : StringUtils.hasText(config.getDefaultRegion())
                                ? config.getDefaultRegion() : "us-east-1"))
                        .forcePathStyle(config.getForcePathStyle() == null || config.getForcePathStyle());
                if (StringUtils.hasText(config.getUrl())) {
                    builder.endpointOverride(URI.create(config.getUrl()));
                }
                return builder.build();
            } catch (IllegalArgumentException e) {
                log.error("Invalid endpoint URL: {} for tenant: {}", config.getUrl(), config.getTenant(), e);
                throw new S3BuketException("Invalid S3 endpoint URL: " + config.getUrl(), e);
            } catch (Exception e) {
                if (e.getCause() instanceof UnknownHostException) {
                    log.error("DNS resolution failed for endpoint: {} for tenant: {}", config.getUrl(), config.getTenant(), e);
                    throw new S3BuketException("Cannot resolve S3 endpoint: " + config.getUrl(), e);
                }
                log.error("Failed to create S3 client for tenant: {}, endpoint: {}", config.getTenant(), config.getUrl(), e);
                throw new S3BuketException("Failed to initialize S3 client", e);
            }
        });
    }

    @Override
    public void updateConnection(S3Config config) {
        validateConfig(config);
        String clientKey = clientKey(config);
        try {
            S3ClientBuilder builder = S3Client.builder()
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(config.getUserName(), config.getPassword())))
                    .region(Region.of(StringUtils.hasText(config.getRegion())
                            ? config.getRegion()
                            : StringUtils.hasText(config.getDefaultRegion())
                            ? config.getDefaultRegion() : "us-east-1"))
                    .httpClient(ApacheHttpClient.builder().build())
                    .forcePathStyle(config.getForcePathStyle() == null || config.getForcePathStyle());
            if (StringUtils.hasText(config.getUrl())) {
                builder.endpointOverride(URI.create(config.getUrl()));
            }
            S3Client client = builder.build();
            S3Client previousClient = s3ClientMap.put(clientKey, client);
            if (previousClient != null && previousClient != client) {
                previousClient.close();
            }
            log.info("Updated S3 connection for tenant: {}", config.getTenant());
        } catch (Exception e) {
            log.error("Failed to update S3 connection for tenant: {}", config.getTenant(), e);
            throw new S3BuketException("Failed to update S3 connection", e);
        }
    }

    /**
     * Removes all cached S3 clients for a tenant across provider types.
     *
     * @param tenant the tenant whose cached clients should be closed
     */
    public void removeConnectionsForTenant(String tenant) {
        if (!StringUtils.hasText(tenant)) {
            throw new IllegalArgumentException("S3 tenant cannot be empty");
        }
        String tenantSuffix = ":" + tenant;
        s3ClientMap.keySet().stream()
                .filter(key -> key.endsWith(tenantSuffix))
                .toList()
                .forEach(key -> {
                    S3Client client = s3ClientMap.remove(key);
                    if (client != null) {
                        client.close();
                    }
                });
    }

    @Override
    public boolean bucketExists(S3Config config, String bucketName) {
        validateBucketName(bucketName);
        return executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                client.headBucket(HeadBucketRequest.builder().bucket(bucketName).build());
                return true;
            } catch (NoSuchBucketException e) {
                return false;
            } catch (Exception e) {
                throw new S3BuketException("Error checking bucket existence", e);
            }
        });
    }

    @Override
    public void setVersioningBucket(S3Config config, String bucketName, boolean status) {
        validateBucketName(bucketName);
        executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                BucketVersioningStatus versioningStatus = status ? BucketVersioningStatus.ENABLED : BucketVersioningStatus.SUSPENDED;
                client.putBucketVersioning(PutBucketVersioningRequest.builder()
                        .bucket(bucketName)
                        .versioningConfiguration(VersioningConfiguration.builder().status(versioningStatus).build())
                        .build());
                log.info("Set versioning {} for bucket: {}", status ? "enabled" : "suspended", bucketName);
            } catch (Exception e) {
                throw new S3BuketException("Error setting bucket versioning", e);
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
                    S3Client client = getConnection(config);
                    client.createBucket(CreateBucketRequest.builder().bucket(bucketName).build());
                    log.info("Created bucket: {}", bucketName);
                }
            } catch (Exception e) {
                throw new S3BuketException("Error creating bucket: " + bucketName, e);
            }
            return null;
        });
    }

    @Override
    public byte[] getObject(S3Config config, String bucketName, String objectName, String versionID) {
        validateObjectParams(bucketName, objectName);
        return executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                GetObjectRequest.Builder requestBuilder = GetObjectRequest.builder()
                        .bucket(bucketName)
                        .key(objectName);
                if (StringUtils.hasText(versionID)) {
                    requestBuilder.versionId(versionID);
                }
                try (var response = client.getObject(requestBuilder.build())) {
                    return IOUtils.toByteArray(response);
                }
            } catch (Exception e) {
                throw new S3BuketException("Error retrieving object: " + objectName, e);
            }
        });
    }

    @Override
    public InputStream getObjectStream(S3Config config, String bucketName, String objectName, String versionID) {
        validateObjectParams(bucketName, objectName);
        return executeWithRetry(() -> {
            try {
                GetObjectRequest.Builder requestBuilder = GetObjectRequest.builder()
                        .bucket(bucketName)
                        .key(objectName);
                if (StringUtils.hasText(versionID)) {
                    requestBuilder.versionId(versionID);
                }
                return getConnection(config).getObject(requestBuilder.build());
            } catch (Exception e) {
                throw new S3BuketException("Error retrieving object: " + objectName, e);
            }
        });
    }

    @Override
    public String getPresignedObjectUrl(S3Config config, String bucketName, String objectName) {
        return getPresignedObjectUrl(config, bucketName, objectName, S3PresignedUrlOptions.builder()
                .method(S3PresignedUrlOptions.Method.GET)
                .expirationSeconds(Duration.ofHours(DEFAULT_PRESIGNED_URL_EXPIRY_HOURS).getSeconds())
                .build());
    }

    @Override
    public String getPresignedObjectUrl(S3Config config, String bucketName, String objectName,
                                        S3PresignedUrlOptions options) {
        validateObjectParams(bucketName, objectName);
        validatePresignedUrlOptions(options);
        return executeWithRetry(() -> {
            try {
                S3Presigner.Builder presignerBuilder = S3Presigner.builder()
                        .credentialsProvider(StaticCredentialsProvider.create(
                                AwsBasicCredentials.create(config.getUserName(), config.getPassword())))
                        .region(Region.of(StringUtils.hasText(config.getRegion())
                                ? config.getRegion()
                                : StringUtils.hasText(config.getDefaultRegion())
                                ? config.getDefaultRegion() : "us-east-1"))
                        .serviceConfiguration(S3Configuration.builder()
                                .pathStyleAccessEnabled(config.getForcePathStyle() == null
                                        || config.getForcePathStyle()).build());
                if (StringUtils.hasText(config.getUrl())) {
                    presignerBuilder.endpointOverride(URI.create(config.getUrl()));
                }
                try (S3Presigner presigner = presignerBuilder.build()) {
                    Duration signatureDuration = Duration.ofSeconds(options.getExpirationSeconds());
                    switch (options.getMethod()) {
                        case GET: {
                            GetObjectRequest.Builder request = GetObjectRequest.builder()
                                    .bucket(bucketName)
                                    .key(objectName);
                            if (StringUtils.hasText(options.getVersionId())) {
                                request.versionId(options.getVersionId());
                            }
                            if (StringUtils.hasText(options.getResponseContentType())) {
                                request.responseContentType(options.getResponseContentType());
                            }
                            if (StringUtils.hasText(options.getResponseContentDisposition())) {
                                request.responseContentDisposition(options.getResponseContentDisposition());
                            }
                            return presigner.presignGetObject(GetObjectPresignRequest.builder()
                                    .signatureDuration(signatureDuration)
                                    .getObjectRequest(request.build())
                                    .build()).url().toString();
                        }
                        case PUT: {
                            PutObjectRequest.Builder request = PutObjectRequest.builder()
                                    .bucket(bucketName)
                                    .key(objectName);
                            if (StringUtils.hasText(options.getContentType())) {
                                request.contentType(options.getContentType());
                            }
                            return presigner.presignPutObject(PutObjectPresignRequest.builder()
                                    .signatureDuration(signatureDuration)
                                    .putObjectRequest(request.build())
                                    .build()).url().toString();
                        }
                        case DELETE: {
                            DeleteObjectRequest.Builder request = DeleteObjectRequest.builder()
                                    .bucket(bucketName)
                                    .key(objectName);
                            if (StringUtils.hasText(options.getVersionId())) {
                                request.versionId(options.getVersionId());
                            }
                            return presigner.presignDeleteObject(DeleteObjectPresignRequest.builder()
                                    .signatureDuration(signatureDuration)
                                    .deleteObjectRequest(request.build())
                                    .build()).url().toString();
                        }
                        case HEAD: {
                            HeadObjectRequest.Builder request = HeadObjectRequest.builder()
                                    .bucket(bucketName)
                                    .key(objectName);
                            if (StringUtils.hasText(options.getVersionId())) {
                                request.versionId(options.getVersionId());
                            }
                            return presigner.presignHeadObject(HeadObjectPresignRequest.builder()
                                    .signatureDuration(signatureDuration)
                                    .headObjectRequest(request.build())
                                    .build()).url().toString();
                        }
                        default:
                            throw new IllegalArgumentException("Unsupported S3 presigned URL method: "
                                    + options.getMethod());
                    }
                }
            } catch (Exception e) {
                throw new S3BuketException("Error generating presigned URL for: " + objectName, e);
            }
        });
    }

    private void validatePresignedUrlOptions(S3PresignedUrlOptions options) {
        if (options == null || options.getMethod() == null) {
            throw new IllegalArgumentException("S3 presigned URL options and method are required");
        }
        if (options.getExpirationSeconds() < 1 || options.getExpirationSeconds() > 604_800L) {
            throw new IllegalArgumentException("S3 presigned URL expiration must be between 1 and 604800 seconds");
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
    public String initiateMultipartUpload(S3Config config, String bucketName, String objectName) {
        validateObjectParams(bucketName, objectName);
        return executeWithRetry(() -> {
            try {
                return getConnection(config).createMultipartUpload(CreateMultipartUploadRequest.builder()
                        .bucket(bucketName)
                        .key(objectName)
                        .build()).uploadId();
            } catch (Exception e) {
                throw new S3BuketException("Error initiating multipart upload for: " + objectName, e);
            }
        });
    }

    @Override
    public String getPresignedUploadPartUrl(S3Config config, String bucketName, String objectName,
                                            String uploadId, int partNumber, long expirationSeconds) {
        validateObjectParams(bucketName, objectName);
        if (!StringUtils.hasText(uploadId)) {
            throw new IllegalArgumentException("Multipart upload ID is required");
        }
        if (partNumber < 1 || partNumber > 10000) {
            throw new IllegalArgumentException("Multipart part number must be between 1 and 10000");
        }
        if (expirationSeconds < 1 || expirationSeconds > 604800L) {
            throw new IllegalArgumentException("Presigned URL expiration must be between 1 and 604800 seconds");
        }
        try {
            S3Presigner.Builder builder = S3Presigner.builder()
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(config.getUserName(), config.getPassword())))
                    .region(Region.of(StringUtils.hasText(config.getRegion())
                            ? config.getRegion()
                            : StringUtils.hasText(config.getDefaultRegion())
                            ? config.getDefaultRegion() : "us-east-1"))
                    .serviceConfiguration(S3Configuration.builder()
                            .pathStyleAccessEnabled(config.getForcePathStyle() == null || config.getForcePathStyle())
                            .build());
            if (StringUtils.hasText(config.getUrl())) {
                builder.endpointOverride(URI.create(config.getUrl()));
            }
            try (S3Presigner presigner = builder.build()) {
                UploadPartRequest uploadPartRequest = UploadPartRequest.builder()
                        .bucket(bucketName)
                        .key(objectName)
                        .uploadId(uploadId)
                        .partNumber(partNumber)
                        .build();
                return presigner.presignUploadPart(UploadPartPresignRequest.builder()
                        .signatureDuration(Duration.ofSeconds(expirationSeconds))
                        .uploadPartRequest(uploadPartRequest)
                        .build()).url().toString();
            }
        } catch (Exception e) {
            throw new S3BuketException("Error generating multipart upload URL for: " + objectName, e);
        }
    }

    @Override
    public void completeMultipartUpload(S3Config config, String bucketName, String objectName,
                                        String uploadId, List<CompletedPart> parts) {
        validateObjectParams(bucketName, objectName);
        if (!StringUtils.hasText(uploadId) || parts == null || parts.isEmpty()) {
            throw new IllegalArgumentException("Multipart upload ID and at least one completed part are required");
        }
        executeWithRetry(() -> {
            try {
                getConnection(config).completeMultipartUpload(CompleteMultipartUploadRequest.builder()
                        .bucket(bucketName)
                        .key(objectName)
                        .uploadId(uploadId)
                        .multipartUpload(CompletedMultipartUpload.builder().parts(parts).build())
                        .build());
            } catch (Exception e) {
                throw new S3BuketException("Error completing multipart upload for: " + objectName, e);
            }
            return null;
        });
    }

    @Override
    public void abortMultipartUpload(S3Config config, String bucketName, String objectName, String uploadId) {
        validateObjectParams(bucketName, objectName);
        if (!StringUtils.hasText(uploadId)) {
            throw new IllegalArgumentException("Multipart upload ID is required");
        }
        executeWithRetry(() -> {
            try {
                getConnection(config).abortMultipartUpload(AbortMultipartUploadRequest.builder()
                        .bucket(bucketName)
                        .key(objectName)
                        .uploadId(uploadId)
                        .build());
            } catch (Exception e) {
                throw new S3BuketException("Error aborting multipart upload for: " + objectName, e);
            }
            return null;
        });
    }

    @Override
    public void deleteObject(S3Config config, String bucketName, String objectName) {
        validateObjectParams(bucketName, objectName);
        executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                client.deleteObject(DeleteObjectRequest.builder()
                        .bucket(bucketName)
                        .key(objectName)
                        .build());
                log.info("Deleted object: {} from bucket: {}", objectName, bucketName);
            } catch (Exception e) {
                throw new S3BuketException("Error deleting object: " + objectName, e);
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
                S3Client client = getConnection(config);

                for (FileStorage object : allObjects) {
                    GetObjectTaggingResponse tagsResponse = client.getObjectTagging(GetObjectTaggingRequest.builder()
                            .bucket(bucketName)
                            .key(object.objectName)
                            .build());
                    Map<String, String> objectTags = tagsResponse.tagSet().stream()
                            .collect(Collectors.toMap(Tag::key, Tag::value));

                    boolean accepted = condition == IEnumLogicalOperator.Types.AND
                            ? objectTags.entrySet().containsAll(tags.entrySet())
                            : tags.entrySet().stream()
                            .anyMatch(tag -> tag.getValue().equals(objectTags.get(tag.getKey())));

                    if (accepted) {
                        object.tags = objectTags.values().stream()
                                .filter(tags.values()::contains)
                                .distinct()
                                .collect(Collectors.toList());
                        listFileStorage.add(object);
                    }
                }
                return listFileStorage;
            } catch (Exception e) {
                throw new S3BuketException("Error retrieving objects by tags", e);
            }
        });
    }

    @Override
    public List<FileStorage> getObjects(S3Config config, String bucketName) {
        validateBucketName(bucketName);
        return executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                ListObjectsV2Request.Builder requestBuilder = ListObjectsV2Request.builder()
                        .bucket(bucketName)
                        .maxKeys(1000);
                List<FileStorage> listFileStorage = new ArrayList<>();
                String continuationToken = null;
                do {
                    if (continuationToken != null) {
                        requestBuilder.continuationToken(continuationToken);
                    }
                    ListObjectsV2Response response = client.listObjectsV2(requestBuilder.build());
                    for (S3Object object : response.contents()) {
                        FileStorage fileObject = new FileStorage();
                        fileObject.objectName = object.key();
                        fileObject.size = object.size();
                        fileObject.etag = object.eTag();
                        fileObject.lastModified = object.lastModified().atZone(ZoneId.systemDefault());
                        fileObject.versionID = null;
                        fileObject.currentVersion = true;
                        listFileStorage.add(fileObject);
                    }
                    if (response.isTruncated() && !StringUtils.hasText(response.nextContinuationToken())) {
                        throw new S3BuketException("S3 listing response was truncated without a continuation token");
                    }
                    continuationToken = response.isTruncated() ? response.nextContinuationToken() : null;
                } while (continuationToken != null);
                return listFileStorage;
            } catch (Exception e) {
                throw new S3BuketException("Error listing objects in bucket: " + bucketName, e);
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
                S3Client client = getConnection(config);
                List<Tag> s3Tags = tags.entrySet().stream()
                        .map(entry -> Tag.builder().key(entry.getKey()).value(entry.getValue()).build())
                        .collect(Collectors.toList());
                client.putObjectTagging(PutObjectTaggingRequest.builder()
                        .bucket(bucketName)
                        .key(objectName)
                        .tagging(Tagging.builder().tagSet(s3Tags).build())
                        .build());
                log.info("Updated tags for object: {} in bucket: {}", objectName, bucketName);
            } catch (Exception e) {
                throw new S3BuketException("Error updating tags for object: " + objectName, e);
            }
            return null;
        });
    }

    @Override
    public void deleteObjects(S3Config config, String bucketName, List<DeleteObjectRequest> objects) {
        validateBucketName(bucketName);
        if (objects == null || objects.isEmpty()) {
            throw new IllegalArgumentException("Objects list cannot be null or empty");
        }
        executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                for (int offset = 0; offset < objects.size(); offset += 1000) {
                    List<ObjectIdentifier> objectIdentifiers = objects.subList(offset, Math.min(offset + 1000, objects.size()))
                            .stream()
                            .map(req -> ObjectIdentifier.builder().key(req.key()).versionId(req.versionId()).build())
                            .collect(Collectors.toList());
                    DeleteObjectsResponse response = client.deleteObjects(DeleteObjectsRequest.builder()
                            .bucket(bucketName)
                            .delete(Delete.builder().objects(objectIdentifiers).build())
                            .build());
                    if (!response.errors().isEmpty()) {
                        log.error("Errors occurred while deleting objects: {}", response.errors());
                        throw new S3BuketException("Failed to delete some objects: " + response.errors());
                    }
                }
                log.info("Deleted {} objects from bucket: {}", objects.size(), bucketName);
            } catch (Exception e) {
                throw new S3BuketException("Error deleting objects from bucket: " + bucketName, e);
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
                    S3Client client = getConnection(config);
                    client.deleteBucket(DeleteBucketRequest.builder().bucket(bucketName).build());
                    log.info("Deleted bucket: {}", bucketName);
                }
            } catch (Exception e) {
                throw new S3BuketException("Error deleting bucket: " + bucketName, e);
            }
            return null;
        });
    }

    @Override
    public List<Bucket> getBuckets(S3Config config) {
        validateConfig(config);
        return executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                ListBucketsResponse response = client.listBuckets();
                log.info("Retrieved {} buckets for tenant: {}", response.buckets().size(), config.getTenant());
                return response.buckets();
            } catch (Exception e) {
                throw new S3BuketException("Error listing buckets", e);
            }
        });
    }

    /**
     * Upload a file using MetaData object and return its metadata.
     *
     * @param config   the S3 configuration
     * @param metaData the metadata object containing upload details
     * @param file     the multipart file to upload
     * @return the updated metadata with actual values from the S3 response
     */
    @Override
    public MetaData uploadFile(S3Config config, MetaData metaData, MultipartFile file) {
        validateUploadParams(metaData.getBucketName(), metaData.getPath(), metaData.getObjectName(), file);
        return executeWithRetry(() -> {
            try {
                makeBucket(config, metaData.getBucketName());
                S3Client client = getConnection(config);
                String fullPath = metaData.getPath() != null && !metaData.getPath().isEmpty()
                        ? metaData.getPath() + "/" + metaData.getObjectName()
                        : metaData.getObjectName();

                String taggingHeader = CollectionUtils.isEmpty(metaData.getTags()) ? null : metaData.getTags()
                        .entrySet()
                        .stream()
                        .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
                                + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                        .collect(Collectors.joining("&"));

                try (InputStream inputStream = file.getInputStream()) {
                    client.putObject(PutObjectRequest.builder()
                            .bucket(metaData.getBucketName())
                            .key(fullPath)
                            .contentType(metaData.getContentType() != null ? metaData.getContentType() : file.getContentType())
                            .tagging(taggingHeader)
                            .build(), RequestBody.fromInputStream(inputStream, file.getSize()));
                }

                log.info("Uploaded file: {} to bucket: {}", fullPath, metaData.getBucketName());

                // Get object metadata to return complete information
                HeadObjectResponse headResponse = client.headObject(HeadObjectRequest.builder()
                        .bucket(metaData.getBucketName())
                        .key(fullPath)
                        .build());

                return MetaData.builder()
                        .objectName(metaData.getObjectName())
                        .bucketName(metaData.getBucketName())
                        .path(metaData.getPath())
                        .size(headResponse.contentLength())
                        .contentType(headResponse.contentType())
                        .etag(headResponse.eTag())
                        .versionID(headResponse.versionId())
                        .lastModified(headResponse.lastModified() != null ? headResponse.lastModified().toString() : null)
                        .tags(metaData.getTags())
                        .build();
            } catch (Exception e) {
                throw new S3BuketException("Error uploading file: " + metaData.getObjectName(), e);
            }
        });
    }

    /**
     * Get metadata for an object in S3.
     *
     * @param config     the S3 configuration
     * @param bucketName the bucket name
     * @param objectName the object name
     * @param versionID  the version ID (optional)
     * @return the metadata object with complete information
     */
    @Override
    public MetaData getMetaData(S3Config config, String bucketName, String objectName, String versionID) {
        validateObjectParams(bucketName, objectName);
        return executeWithRetry(() -> {
            try {
                S3Client client = getConnection(config);
                HeadObjectRequest.Builder requestBuilder = HeadObjectRequest.builder()
                        .bucket(bucketName)
                        .key(objectName);

                if (StringUtils.hasText(versionID)) {
                    requestBuilder.versionId(versionID);
                }

                HeadObjectResponse headResponse = client.headObject(requestBuilder.build());

                // Try to get tags if available
                Map<String, String> tagsMap = Collections.emptyMap();
                try {
                    GetObjectTaggingResponse taggingResponse = client.getObjectTagging(GetObjectTaggingRequest.builder()
                            .bucket(bucketName)
                            .key(objectName)
                            .build());
                    tagsMap = taggingResponse.tagSet().stream()
                            .collect(Collectors.toMap(Tag::key, Tag::value));
                } catch (Exception e) {
                    log.debug("No tags found for object: {}", objectName);
                }

                return MetaData.builder()
                        .objectName(objectName)
                        .bucketName(bucketName)
                        .size(headResponse.contentLength())
                        .contentType(headResponse.contentType())
                        .etag(headResponse.eTag())
                        .versionID(headResponse.versionId())
                        .lastModified(headResponse.lastModified() != null ? headResponse.lastModified().toString() : null)
                        .tags(tagsMap)
                        .build();
            } catch (Exception e) {
                throw new S3BuketException("Error retrieving metadata for object: " + objectName, e);
            }
        });
    }

    private <T> T executeWithRetry(Supplier<T> operation) {
        int attempt = 0;
        while (attempt < MAX_RETRIES) {
            try {
                return operation.get();
            } catch (S3BuketException e) {
                attempt++;
                if (attempt == MAX_RETRIES) {
                    throw e;
                }
                try {
                    Thread.sleep((long) RETRY_DELAY_MS * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new S3BuketException("Retry interrupted", ie);
                }
                log.warn("Retrying operation, attempt {}/{}", attempt, MAX_RETRIES);
            }
        }
        throw new S3BuketException("Operation failed after maximum retries");
    }

    private void validateConfig(S3Config config) {
        if (config == null || !StringUtils.hasText(config.getTenant()) ||
                (!StringUtils.hasText(config.getUrl())
                        && config.getType() != eu.isygoit.enums.IEnumStorage.Types.AMAZON_S3) ||
                !StringUtils.hasText(config.getUserName()) ||
                !StringUtils.hasText(config.getPassword())) {
            throw new IllegalArgumentException("Invalid storage configuration");
        }
    }

    private String clientKey(S3Config config) {
        return (config.getType() == null ? "UNKNOWN" : config.getType().name()) + ":" + config.getTenant();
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
         * @throws S3BuketException the s 3 buket exception
         */
        T get() throws S3BuketException;
    }
}