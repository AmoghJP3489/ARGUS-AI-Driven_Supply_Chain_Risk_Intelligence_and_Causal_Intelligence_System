package com.supplychainai.riskai.document.internal;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import com.supplychainai.riskai.document.DocumentMetadata;
import com.supplychainai.riskai.document.DocumentUploadedEvent;
import com.supplychainai.riskai.document.DocumentVerificationLookup;
import com.supplychainai.riskai.document.ExtractedDocumentFields;
import com.supplychainai.riskai.document.ExtractionStatus;

@Service
public class DocsUploadService implements DocumentVerificationLookup {

    private static final Logger log = LoggerFactory.getLogger(DocsUploadService.class);
    private static final DataSize DEFAULT_MAX_FILE_SIZE = DataSize.ofMegabytes(8);

    private final DocsStorageService docsStorageService;
    private final DocumentRepository documentRepository;
    private final DocumentStorageProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final long maxFileSizeBytes;

    public DocsUploadService(
            DocsStorageService docsStorageService,
            DocumentRepository documentRepository,
            DocumentStorageProperties properties,
            ApplicationEventPublisher eventPublisher) {
        this(docsStorageService, documentRepository, properties, eventPublisher, DEFAULT_MAX_FILE_SIZE);
    }

    @Autowired
    public DocsUploadService(
            DocsStorageService docsStorageService,
            DocumentRepository documentRepository,
            DocumentStorageProperties properties,
            ApplicationEventPublisher eventPublisher,
            @Value("${spring.servlet.multipart.max-file-size:8MB}") DataSize maxFileSize) {
        this.docsStorageService = docsStorageService;
        this.documentRepository = documentRepository;
        this.properties = properties;
        this.eventPublisher = eventPublisher;
        this.maxFileSizeBytes = (maxFileSize != null && maxFileSize.toBytes() > 0)
                ? maxFileSize.toBytes()
                : DEFAULT_MAX_FILE_SIZE.toBytes();
    }

    public DocumentMetadata uploadDocs(MultipartFile file, String ownerId, String ownerName) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file is empty");
        }
        if (file.getSize() > maxFileSizeBytes) {
            throw new IllegalArgumentException("Uploaded file exceeds maximum allowed size");
        }
        if (!properties.allowedMimeTypes().contains(file.getContentType())) {
            throw new IllegalArgumentException("Invalid file type");
        }

        String storagePath;
        try (InputStream stream = file.getInputStream()) {
            storagePath = docsStorageService.storeDocs(stream, file.getOriginalFilename());
        }

        DocumentMetadata metadata = new DocumentMetadata(
                ObjectId.get(),
                file.getOriginalFilename(),
                storagePath,
                file.getContentType(),
                ownerId,
                ownerName,
                file.getSize(),
                Instant.now()
        );
        DocumentMetadata savedMetadata = documentRepository.save(metadata);

        Path storedFilePath = docsStorageService.resolvePath(storagePath);

        // Publish domain event to trigger asynchronous extraction in decoupled architecture
        log.info("Publishing DocumentUploadedEvent for docId: {}", savedMetadata.idd());
        eventPublisher.publishEvent(new DocumentUploadedEvent(
                savedMetadata.idd().toHexString(),
                savedMetadata.supplierId(),
                savedMetadata.supplierName(),
                savedMetadata.ogName(),
                storedFilePath
        ));

        return savedMetadata;
    }

    public void updateStatus(ObjectId docId, ExtractionStatus status) {
        documentRepository.findById(docId).ifPresent(existing -> {
            DocumentMetadata updated = existing.withStatus(status);
            documentRepository.save(updated);
        });
    }

    public void updateExtractedText(ObjectId docId, String extractedText, ExtractionStatus status) {
        documentRepository.findById(docId).ifPresent(existing -> {
            DocumentMetadata updated = existing.withExtractedText(extractedText, status);
            documentRepository.save(updated);
        });
    }

    public void updateExtractedContent(
            ObjectId docId,
            String extractedText,
            ExtractedDocumentFields extractedFields,
            ExtractionStatus status) {
        documentRepository.findById(docId).ifPresent(existing -> {
            DocumentMetadata updated = existing.withExtractedContent(extractedText, extractedFields, status);
            documentRepository.save(updated);
        });
    }

    public Page<DocumentMetadata> listSupplierDocuments(String supplierId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        Pageable pageable = PageRequest.of(safePage, safeSize);
        return documentRepository.findBySupplierIdOrderBySentAtDesc(supplierId, pageable);
    }

    public Resource downloadDocs(ObjectId objectId) throws FileNotFoundException {
        DocumentMetadata metadata = documentRepository.findById(objectId)
                .orElseThrow(() -> new FileNotFoundException("Document metadata not found"));
        return docsStorageService.loadAsResource(metadata.uuid());
    }

    public DocumentMetadata getDocumentMetadata(ObjectId objectId) throws FileNotFoundException {
        return documentRepository.findById(objectId)
                .orElseThrow(() -> new FileNotFoundException("Requested file not found"));
    }

    public DocumentMetadata deleteSupplierDocument(ObjectId objectId, String supplierId) throws IOException {
        DocumentMetadata metadata = getDocumentMetadata(objectId);
        if (!Objects.equals(supplierId, metadata.supplierId())) {
            throw new SecurityException("You do not have access to this document");
        }
        docsStorageService.deleteDoc(metadata.uuid());
        documentRepository.deleteById(objectId);
        return metadata;
    }

    @Override
    public Optional<DocumentMetadata> findDocumentById(String documentId) {
        if (documentId == null || !ObjectId.isValid(documentId)) {
            return Optional.empty();
        }
        return documentRepository.findById(new ObjectId(documentId));
    }
}
