package eu.isygoit.s3.api;

import eu.isygoit.enums.IEnumLogicalOperator;
import eu.isygoit.s3.config.S3Config;
import eu.isygoit.s3.object.FileStorage;
import eu.isygoit.s3.object.MetaData;
import eu.isygoit.s3.object.S3PresignedUrlOptions;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Bucket;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.CompletedPart;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/**
 * The interface Iawss 3 api service.
 */
public interface IAWSS3ApiService {

    /**
     * Gets connection.
     *
     * @param config the config
     * @return the connection
     */
    S3Client getConnection(S3Config config);

    /**
     * Update connection.
     *
     * @param config the config
     */
    void updateConnection(S3Config config);

    /**
     * Bucket exists boolean.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @return the boolean
     */
    boolean bucketExists(S3Config config, String bucketName);

    /**
     * Sets versioning bucket.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @param status     the status
     */
    void setVersioningBucket(S3Config config, String bucketName, boolean status);

    /**
     * Make bucket.
     *
     * @param config     the config
     * @param bucketName the bucket name
     */
    void makeBucket(S3Config config, String bucketName);

    /**
     * Upload file.
     *
     * @param config   the config
     * @param metaData the metaData
     * @param file     the multipart file
     */
    MetaData uploadFile(S3Config config, MetaData metaData, MultipartFile file);

    MetaData getMetaData(S3Config config, String bucketName, String objectName, String versionID);

    /**
     * Get object byte [ ].
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @param objectName the object name
     * @param versionID  the version id
     * @return the byte [ ]
     */
    byte[] getObject(S3Config config, String bucketName, String objectName, String versionID);

    default InputStream getObjectStream(S3Config config, String bucketName, String objectName, String versionID) {
        return new ByteArrayInputStream(getObject(config, bucketName, objectName, versionID));
    }

    /**
     * Gets presigned object url.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @param objectName the object name
     * @return the presigned object url
     */
    String getPresignedObjectUrl(S3Config config, String bucketName, String objectName);

    /**
     * Gets an S3-compatible presigned object URL with explicit method and expiry options.
     *
     * @param config     the storage configuration
     * @param bucketName the bucket name
     * @param objectName the object name
     * @param options    the presigned URL options
     * @return the presigned object URL
     */
    String getPresignedObjectUrl(S3Config config, String bucketName, String objectName,
                                 S3PresignedUrlOptions options);

    String initiateMultipartUpload(S3Config config, String bucketName, String objectName);

    String getPresignedUploadPartUrl(S3Config config, String bucketName, String objectName,
                                     String uploadId, int partNumber, long expirationSeconds);

    void completeMultipartUpload(S3Config config, String bucketName, String objectName,
                                 String uploadId, List<CompletedPart> parts);

    void abortMultipartUpload(S3Config config, String bucketName, String objectName, String uploadId);

    /**
     * Delete object.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @param objectName the object name
     */
    void deleteObject(S3Config config, String bucketName, String objectName);

    /**
     * Gets object by tags.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @param tags       the tags
     * @param condition  the condition
     * @return the object by tags
     */
    List<FileStorage> getObjectByTags(S3Config config, String bucketName,
                                      Map<String, String> tags, IEnumLogicalOperator.Types condition);

    /**
     * Gets objects.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @return the objects
     */
    List<FileStorage> getObjects(S3Config config, String bucketName);

    /**
     * Update tags.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @param objectName the object name
     * @param tags       the tags
     */
    void updateTags(S3Config config, String bucketName, String objectName, Map<String, String> tags);

    /**
     * Delete objects.
     *
     * @param config     the config
     * @param bucketName the bucket name
     * @param objects    the objects
     */
    public void deleteObjects(S3Config config, String bucketName, List<DeleteObjectRequest> objects);

    /**
     * Delete bucket.
     *
     * @param config     the config
     * @param bucketName the bucket name
     */
    void deleteBucket(S3Config config, String bucketName);

    /**
     * Gets buckets.
     *
     * @param config the config
     * @return the buckets
     */
    List<Bucket> getBuckets(S3Config config);
}