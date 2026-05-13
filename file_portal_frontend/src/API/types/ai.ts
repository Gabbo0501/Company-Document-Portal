export type AiProcessingStatus = 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED' | 'UNSUPPORTED'
export type SensitivityLevel = 'PUBLIC' | 'INTERNAL' | 'CONFIDENTIAL' | 'HIGHLY_CONFIDENTIAL'

export interface AiMetadata {
  status: AiProcessingStatus
  summary?: string | null
  tags?: string[] | null
  sensitivity?: SensitivityLevel | null
  processedAt?: string | null
  errorMessage?: string | null
  validationAccepted?: boolean | null
  validationFeedback?: string | null
  validatedAt?: string | null
  validatedBy?: string | null
}

export interface AiAnalysisValidateRequest {
  accepted: boolean
  feedback?: string
}

export interface AiAnalysisReprocessRequest {
  feedback?: string
}

export interface AiQueryRequest {
  question: string
  scope?: string
  fileId?: string
}

export interface AiQuerySource {
  fileVersionId: string
  fileName: string | null
  chunkIndex: number
  preview: string
}

export interface AiQueryResponse {
  answer: string
  sources: AiQuerySource[]
  totalChunksFound: number
}

export interface AiInsightsTraceSummary {
  traceId: string
  fileName: string
  status: string
  timestamp: string
  score?: number | null
  uploadedByUserId?: string | null
  ragSources?: AiInsightsRagSource[] | null
  prompt?: string | null
  aiResponse?: string | null
}

export interface AiInsightsRagSource {
  fileName: string
  chunkCount: number
}

export interface AiInsightsSummary {
  totalProcessedFiles: number
  averageUserRating: number
  totalTokensUsed: number
  estimatedCostUsd: number
  ragAverageRetrievalLatencyMs?: number
  ragAverageLlmLatencyMs?: number
  ragAverageTotalLatencyMs?: number
  ragFailureRate?: number
  fileProcessingModelDistribution: Record<string, number>
  ragChatModelDistribution: Record<string, number>
  fileProcessingRecentActivity: AiInsightsTraceSummary[]
  ragChatRecentActivity: AiInsightsTraceSummary[]
}
