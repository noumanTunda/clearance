package com.tundalabs.clearance.integration;

import com.tundalabs.clearance.config.MinioProperties;
import com.tundalabs.clearance.exception.ComponentIntegrationException;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class ObjectStorageAdapter {

    public static final String COMPONENT_NAME = "MINIO_STORAGE";

    private static final Logger log = LoggerFactory.getLogger(ObjectStorageAdapter.class);

    private final MinioClient minioClient;
    private final MinioProperties properties;
    private volatile boolean bucketReady;

    public ObjectStorageAdapter(MinioClient minioClient, MinioProperties properties) {
        this.minioClient = minioClient;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initializeBucket() {
        try {
            ensureBucketExists();
            log.info("MinIO bucket '{}' is ready", properties.bucketName());
        } catch (ComponentIntegrationException exception) {
            log.warn(
                    "MinIO is not available at startup. Approval uploads will retry the connection: {}",
                    exception.getMessage());
        }
    }

    public void upload(String objectKey, byte[] content) {
        ensureBucketExists();
        try (ByteArrayInputStream inputStream = new ByteArrayInputStream(content)) {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(properties.bucketName())
                            .object(objectKey)
                            .stream(inputStream, (long) content.length, -1L)
                            .contentType("application/pdf")
                            .build());
        } catch (Exception exception) {
            bucketReady = false;
            throw new ComponentIntegrationException(
                    COMPONENT_NAME, "Unable to upload certificate to object storage.", exception);
        }
    }

    public InputStream download(String objectKey) {
        try {
            return minioClient.getObject(
                    GetObjectArgs.builder()
                            .bucket(properties.bucketName())
                            .object(objectKey)
                            .build());
        } catch (Exception exception) {
            throw new ComponentIntegrationException(
                    COMPONENT_NAME, "Unable to download certificate from object storage.", exception);
        }
    }

    private synchronized void ensureBucketExists() {
        if (bucketReady) {
            return;
        }
        try {
            boolean exists = minioClient.bucketExists(
                    BucketExistsArgs.builder().bucket(properties.bucketName()).build());
            if (!exists) {
                minioClient.makeBucket(
                        MakeBucketArgs.builder().bucket(properties.bucketName()).build());
            }
            bucketReady = true;
        } catch (Exception exception) {
            throw new ComponentIntegrationException(
                    COMPONENT_NAME, "Unable to connect to object storage.", exception);
        }
    }
}
