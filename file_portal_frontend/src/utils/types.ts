export enum EventType {
    UPLOAD_STARTED = 'UPLOAD_STARTED',
    UPLOAD_COMPLETED = 'UPLOAD_COMPLETED',
    PROCESSING_STARTED = 'PROCESSING_STARTED',
    AI_ANALYSIS_COMPLETED = 'AI_ANALYSIS_COMPLETED',
    RETRY_ATTEMPTED = 'RETRY_ATTEMPTED',
    ERROR = 'ERROR',
    DOWNLOADED = 'DOWNLOADED',
    PROCESSING_COMPLETED = 'PROCESSING_COMPLETED',
    RETRY_EXHAUSTED = 'RETRY_EXHAUSTED',
    UNSUPPORTED_TYPE =  'UNSUPPORTED_TYPE',
    DOWNLOAD_FAILED = 'DOWNLOAD_FAILED'
}

export interface DocumentTimelineEvent {
    id: string;
    fileId: string;
    eventType: EventType;
    message?: string;
    traceId?: string;
    createdAt: string; // ISO string dal backend
}