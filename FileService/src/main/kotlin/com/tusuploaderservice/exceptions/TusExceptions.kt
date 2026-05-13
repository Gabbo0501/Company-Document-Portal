package com.tusuploaderservice.exceptions


/*  UPLOADS EXCEPTIONS  */

// 412 Precondition Failed
class TusVersionNotSupportedException(message: String = "Tus version not supported") : RuntimeException(message)

// 400 Bad Request
class UploadLengthMissingException(message: String = "Upload-Length header missing or invalid") :RuntimeException(message)

// 413 Request Entity Too Large
class UploadTooLargeException(message: String = "Upload exceeds maximum allowed size") : RuntimeException(message)

// 400 Bad Request
class InvalidUploadMetadataException(message: String = "Upload-Metadata header is invalid") : RuntimeException(message)

// 404 Not Found
class UploadNotFoundException(message: String = "Upload not found") : RuntimeException(message)

// 409 Conflict
class InvalidUploadOffset(message: String = "Invalid upload offset") : RuntimeException(message)

// 412 Precondition Failed
class TusExtensionNotSupportedException(message: String = "Tus extension not supported") : RuntimeException(message)

// 500 Internal Server Error
class UploadChecksumMismatchException(message: String = "Upload checksum mismatch") : RuntimeException(message)

// 500 Internal Server Error
class PersistenceException(message: String = "Failed to communicate with the persistence layer", cause: Throwable? = null) : RuntimeException(message, cause)


/*  STORAGE EXCEPTIONS  */

// Generic storage error (wraps MinIO/IO errors)
open class StorageException(message: String = "Storage error", cause: Throwable? = null) : RuntimeException(message, cause)

// Specific when an object is not found on storage
class StorageNotFoundException(message: String = "Object not found on storage", cause: Throwable? = null) : StorageException(message, cause)

// Read / download errors
class StorageReadException(message: String = "Failed to read from storage", cause: Throwable? = null) : StorageException(message, cause)

// Write / upload errors
class StorageWriteException(message: String = "Failed to write to storage", cause: Throwable? = null) : StorageException(message, cause)

// Delete / cleanup errors
class StorageCleanupException(message: String = "Failed to clean up storage resources", cause: Throwable? = null) : StorageException(message, cause)

/* FILE EXCEPTIONS */

//404 NOT FOUND
class FileNotFoundException(message: String = "File not found") : RuntimeException(message)

// 400 BAD REQUEST
class InvalidFileNameException(message: String = "FileName is invalid") : RuntimeException(message)


/* FILE SHARE EXCEPTIONS */

//404 NOT FOUND
class UserNotFoundException(message: String = "User not found") : RuntimeException(message)

// 409 CONFLICT
class ShareAlreadyExistsException(message: String = "Share already exists") : RuntimeException(message)

// 400 BAD REQUEST
class InvalidUserIdException(message: String = "Invalid user ID") : RuntimeException(message)

// 400 BAD REQUEST
class InvalidUserRoleException(message: String = "Invalid user role") : RuntimeException(message)

// 403 FORBIDDEN
class AccessDeniedException(message: String = "Access denied: User lacks permission for this resource.") : RuntimeException(message)

// 400 BAD REQUEST
class InvalidAiAnalysisStateException(message: String = "Invalid AI analysis state for requested operation") : RuntimeException(message)
