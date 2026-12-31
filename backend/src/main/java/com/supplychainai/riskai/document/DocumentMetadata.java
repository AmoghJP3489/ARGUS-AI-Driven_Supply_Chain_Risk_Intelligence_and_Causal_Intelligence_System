package com.supplychainai.riskai.document;

import java.time.Instant;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "docs_metadata")
public record DocumentMetadata(
    @Id ObjectId idd, // primary key
    String ogName,     // original name of the file
    String uuid,       // relative storage path
    String mimeType,   // file type (png, pdf)
    String supplierId,
    String supplierName,
    long size,
    Instant sentAt,
    String extractedText,
    ExtractedDocumentFields extractedFields,
    ExtractionStatus extractionStatus,
    String errorMessage
) {
    @PersistenceCreator
    public DocumentMetadata {
    }
    public DocumentMetadata(ObjectId idd, String ogName, String uuid, String mimeType,
                            String supplierId, String supplierName, long size, Instant sentAt) {
        this(idd, ogName, uuid, mimeType, supplierId, supplierName, size, sentAt,
                null, ExtractedDocumentFields.empty(), ExtractionStatus.PENDING, null);
    }

    public DocumentMetadata(ObjectId idd, String ogName, String uuid, String mimeType,
                            String supplierId, String supplierName, long size, Instant sentAt,
                            String extractedText, ExtractionStatus extractionStatus) {
        this(idd, ogName, uuid, mimeType, supplierId, supplierName, size, sentAt,
                extractedText, DocumentFieldExtractor.extract(extractedText), extractionStatus, null);
    }

    public DocumentMetadata(ObjectId idd, String ogName, String uuid, String mimeType,
                            String supplierId, String supplierName, long size, Instant sentAt,
                            String extractedText, ExtractedDocumentFields extractedFields,
                            ExtractionStatus extractionStatus) {
        this(idd, ogName, uuid, mimeType, supplierId, supplierName, size, sentAt,
                extractedText, extractedFields, extractionStatus, null);
    }

    public DocumentMetadata withExtractedText(String extractedText, ExtractionStatus status) {
        return withExtractedContent(extractedText, DocumentFieldExtractor.extract(extractedText), status);
    }

    public DocumentMetadata withExtractedContent(
            String extractedText,
            ExtractedDocumentFields extractedFields,
            ExtractionStatus status) {
        return new DocumentMetadata(
                idd, ogName, uuid, mimeType, supplierId, supplierName, size, sentAt,
                extractedText, extractedFields, status, status == ExtractionStatus.FAILED ? errorMessage : null);
    }

    public DocumentMetadata withFailure(String safeErrorMessage) {
        return new DocumentMetadata(
                idd, ogName, uuid, mimeType, supplierId, supplierName, size, sentAt,
                null, ExtractedDocumentFields.empty(), ExtractionStatus.FAILED, safeErrorMessage);
    }

    public DocumentMetadata withStatus(ExtractionStatus status) {
        return new DocumentMetadata(
                idd, ogName, uuid, mimeType, supplierId, supplierName, size, sentAt,
                extractedText, extractedFields, status, status == ExtractionStatus.FAILED ? errorMessage : null);
    }
}
