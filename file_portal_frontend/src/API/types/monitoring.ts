export type EventType =
  | 'PROCESSING_STARTED'
  | 'PROCESSING_COMPLETED'
  | 'RETRY_ATTEMPTED'
  | 'RETRY_EXHAUSTED'
  | 'DOWNLOAD_FAILED'
  | 'UNSUPPORTED_TYPE'

export interface ProcessingEvent {
  id: string
  fileId: string
  fileVersionId: string
  ownerUserId: string
  eventType: EventType
  attemptNumber: number
  durationMs: number | null
  errorMessage: string | null
  createdAt: string
  traceId?: string | null
}

export interface ProcessingEventsPage {
  content: ProcessingEvent[]
  totalElements: number
  totalPages: number
  page: number
  size: number
}

export interface PipelineStats {
  totalEvents: number
  successfulCount: number
  totalFailedCount: number
  aiProcessingFailedCount: number
  unsupportedTypeCount: number
  downloadFailedCount: number
  retryAttemptedCount: number
  avgProcessingTimeMs: number | null
  successRate: number
  aiSuccessRate: number
  periodStart: string
  periodEnd: string
}

export interface EventFilters {
  fileId?: string
  ownerUserId?: string
  eventType?: EventType
  since?: number
  page?: number
  size?: number
}

export type SystemHealthStatus = 'UP' | 'DEGRADED' | 'DOWN'

export interface SystemHealthSummary {
  up: number
  degraded: number
  down: number
}

export interface SystemHealthComponent {
  name: string
  type: string
  critical: boolean
  status: SystemHealthStatus
  cause: string | null
  latencyMs: number
  checkedAt: string
}

export interface SystemHealthResponse {
  status: SystemHealthStatus
  timestamp: string
  stale: boolean
  summary: SystemHealthSummary
  components: SystemHealthComponent[]
}

export interface TokenBudgetUsage {
  name: string
  team?: string | null
  budgetTokens: number
  usedTokens: number
  remainingTokens: number
  usagePercentage: number
  throttledRequestCount: number
}

export interface TokenGovernanceSummary {
  periodStart: string
  periodEnd: string
  totalBudgetTokens: number
  totalUsedTokens: number
  totalRemainingTokens: number
  totalUsagePercentage: number
  estimatedBurnRateTokensPerHour: number
  throttledRequestCount: number
  http429Count: number
  throttledRequestRate: number
  users: TokenBudgetUsage[]
  teams: TokenBudgetUsage[]
}
