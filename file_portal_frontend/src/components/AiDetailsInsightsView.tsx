import type { AiInsightsSummary, AiInsightsTraceSummary } from '../API/types'
import ActivityTable, { type ActivityColumn, formatDate } from './ActivityTable'

const TIME_WINDOW_OPTIONS = [
  { value: 1, label: 'Last hour' },
  { value: 24, label: 'Last day' },
  { value: 72, label: 'Last 3 days' },
  { value: 168, label: 'Last 7 days' },
] as const

interface MetricCardProps {
  label: string
  value: string
  hint: string
  tone?: string
  icon: string
}

function formatNumber(value: number): string {
  return new Intl.NumberFormat('en-US').format(value)
}

function formatMs(value?: number): string {
  if (value === undefined || value === null || Number.isNaN(value)) return '-'
  return `${value.toFixed(0)} ms`
}

function formatPercent(value?: number): string {
  if (value === undefined || value === null || Number.isNaN(value)) return '-'
  return `${(value * 100).toFixed(1)}%`
}

function truncateForDisplay(value: string | null | undefined, maxChars: number): string {
  const text = value?.trim()
  if (!text) return ''
  if (text.length <= maxChars) return text
  return `${text.slice(0, maxChars)}\n\n...[truncated, showing first ${maxChars} characters]`
}

function statusBadgeClass(status: string): string {
  switch (status.toUpperCase()) {
    case 'COMPLETED':
      return 'bg-success-subtle text-success-emphasis'
    case 'FAILED':
      return 'bg-danger-subtle text-danger-emphasis'
    case 'REJECTED':
      return 'bg-warning-subtle text-warning-emphasis'
    case 'PENDING':
    case 'PROCESSING':
      return 'bg-warning-subtle text-warning-emphasis'
    default:
      return 'bg-secondary-subtle text-secondary-emphasis'
  }
}

function formatStatusLabel(status: string): string {
  return status
    .toLowerCase()
    .split('_')
    .map(token => token.charAt(0).toUpperCase() + token.slice(1))
    .join(' ')
}

const MetricCard = ({ label, value, hint, tone = 'light', icon }: MetricCardProps) => {
  const textTone = tone === 'light' ? 'secondary' : `${tone}-emphasis`

  return (
    <div className={`rounded-4 border h-100 p-3 bg-${tone}-subtle`}>
      <div className="d-flex justify-content-between align-items-start gap-3">
        <div>
          <div className={`small text-${textTone}`}>{label}</div>
          <div className="display-6 fw-semibold">{value}</div>
          <div className={`small text-${textTone}`}>{hint}</div>
        </div>
        <div className={`rounded-3 bg-white text-${tone === 'light' ? 'secondary' : tone} d-inline-flex align-items-center justify-content-center flex-shrink-0`} style={{ width: 40, height: 40 }}>
          <i className={`bi bi-${icon}`} aria-hidden="true"></i>
        </div>
      </div>
    </div>
  )
}

interface ActivitySectionProps {
  title: string
  description: string
  modelDistribution: Record<string, number>
  activity: AiInsightsTraceSummary[]
  userLabel?: string
  showFileColumn?: boolean
  showRagSources?: boolean
}

function ActivitySection({
  title,
  description,
  modelDistribution,
  activity,
  userLabel = 'Uploaded by',
  showFileColumn = false,
  showRagSources = false,
}: ActivitySectionProps): JSX.Element {
  const modelRows = (() => {
    const entries = Object.entries(modelDistribution || {})
    const total = entries.reduce((acc, [, count]) => acc + count, 0)
    return entries.sort((a, b) => b[1] - a[1]).map(([model, count]) => ({
      model,
      count,
      percentage: total > 0 ? (count / total) * 100 : 0,
    }))
  })()

  const ragSourceRows = (() => {
    if (!showRagSources) return []
    const perFile = new Map<string, number>()
    activity.forEach(item => {
      item.ragSources?.forEach(source => {
        const name = source.fileName || 'Unknown file'
        perFile.set(name, (perFile.get(name) || 0) + (source.chunkCount || 0))
      })
    })
    const total = Array.from(perFile.values()).reduce((acc, value) => acc + value, 0)
    return Array.from(perFile.entries()).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([fileName, chunkCount]) => ({
      fileName,
      chunkCount,
      percentage: total > 0 ? (chunkCount / total) * 100 : 0,
    }))
  })()

  // Define columns for the activity table
  const columns: Array<ActivityColumn<AiInsightsTraceSummary>> = []

  if (showFileColumn) {
    columns.push({
      header: 'File',
      render: (item) => (
        <div className="text-truncate" title={item.fileName || 'Unknown file'} style={{ maxWidth: 300 }}>
          {item.fileName || 'Unknown file'}
        </div>
      ),
      className: 'py-3',
      minWidth: 200,
    })
  }

  if (showRagSources) {
    columns.push({
      header: 'Source files/chunks',
      render: (item) => (
        item.ragSources && item.ragSources.length > 0 ? (
          <div className="small">
            {item.ragSources.map((source) => (
              <div key={`${item.traceId}-${source.fileName}`} className="text-truncate" title={`${source.fileName} (${source.chunkCount} chunks)`}>
                {source.fileName} ({source.chunkCount} chunks)
              </div>
            ))}
          </div>
        ) : (
          <span className="text-secondary">-</span>
        )
      ),
      className: 'py-3',
      minWidth: 200,
    })
  }

  columns.push(
    {
      header: userLabel,
      render: (item) => <span className="text-secondary">{item.uploadedByUserId || '-'}</span>,
      className: 'py-3 small',
      minWidth: 120,
    },
    {
      header: 'Status',
      render: (item) => (
        <span className={`badge fw-bold ${statusBadgeClass(item.status)}`}>
          {formatStatusLabel(item.status)}
        </span>
      ),
      className: 'py-3',
    }
  )

  columns.push({
    header: 'Timestamp',
    render: (item) => <span className="text-secondary">{formatDate(item.timestamp)}</span>,
    className: 'py-3 small',
    minWidth: 150,
  })

  return (
    <div className="card border bg-body-tertiary">
      <div className="card-body d-flex flex-column gap-4">
        <div className="d-flex flex-column flex-lg-row justify-content-between align-items-lg-start gap-3">
          <div>
            <h4 className="h6 mb-1">{title}</h4>
            <p className="text-secondary mb-0 small">{description}</p>
          </div>
          <div className="small text-secondary rounded-pill bg-white px-3 py-2 border">
            {activity.length} event{activity.length === 1 ? '' : 's'} in the selected window
          </div>
        </div>

        <div className="row g-3">
          <div className="col-12">
            <div className="card border-0 bg-white">
              <div className="card-body">
                <h5 className="h6 mb-3">AI model usage distribution</h5>
                {modelRows.length === 0 ? (
                  <p className="text-secondary mb-0">No model usage data yet.</p>
                ) : (
                  <div className="d-flex flex-column gap-3">
                    {modelRows.map(row => (
                      <div key={row.model}>
                        <div className="d-flex justify-content-between small mb-1">
                          <span className="fw-semibold">{row.model}</span>
                          <span className="text-secondary">{row.count} ({row.percentage.toFixed(1)}%)</span>
                        </div>
                        <div className="progress" role="progressbar" aria-label={row.model} aria-valuenow={row.percentage} aria-valuemin={0} aria-valuemax={100}>
                          <div className="progress-bar bg-primary" style={{ width: `${row.percentage}%` }}></div>
                        </div>
                      </div>
                    ))}
                  </div>
                )}

                {showRagSources && (
                  <div className="mt-4">
                    <h5 className="h6 mb-3">Top source files by chunks</h5>
                    {ragSourceRows.length === 0 ? (
                      <p className="text-secondary mb-0">No source file data in the selected window.</p>
                    ) : (
                      <div className="d-flex flex-column gap-3">
                        {ragSourceRows.map(row => (
                          <div key={row.fileName}>
                            <div className="d-flex justify-content-between small mb-1 gap-2">
                              <span className="fw-semibold text-truncate" style={{ maxWidth: 230 }}>{row.fileName}</span>
                              <span className="text-secondary">{row.chunkCount} chunks</span>
                            </div>
                            <div className="progress" role="progressbar" aria-label={row.fileName} aria-valuenow={row.percentage} aria-valuemin={0} aria-valuemax={100}>
                              <div className="progress-bar bg-info" style={{ width: `${row.percentage}%` }}></div>
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </div>
            </div>
          </div>

          <div className="col-12">
            <div className="card border-0 bg-white">
              <div className="card-body">
                <ActivityTable
                  data={activity}
                  columns={columns}
                  getKey={(item) => item.traceId}
                  emptyMessage="No recent activity found in the selected window."
                  title="Recent activity"
                  initialPageSize={5}
                  renderExpandedRow={(item) => (
                    <div className="p-3 d-flex flex-column gap-3">
                      <div>
                        <div className="text-secondary small text-uppercase fw-semibold mb-1">Prompt</div>
                        <pre className="bg-white border rounded-3 p-3 mb-0" style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
                          {truncateForDisplay(item.prompt, 3000) || 'No prompt available.'}
                        </pre>
                      </div>
                      <div>
                        <div className="text-secondary small text-uppercase fw-semibold mb-1">AI response</div>
                        <pre className="bg-white border rounded-3 p-3 mb-0" style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
                          {truncateForDisplay(item.aiResponse, 3000) || 'No response available.'}
                        </pre>
                      </div>
                    </div>
                  )}
                />
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}

interface AiInsightsSliceViewProps {
  data: AiInsightsSummary
  selectedWindow: number
  onWindowChange: (value: number) => void
}

function TimeWindowHeader({
  title,
  description,
  selectId,
  selectedWindow,
  onWindowChange,
}: {
  title: string
  description: string
  selectId: string
  selectedWindow: number
  onWindowChange: (value: number) => void
}): JSX.Element {
  return (
    <div className="d-flex flex-column flex-lg-row justify-content-between align-items-lg-end gap-3">
      <div>
        <h3 className="h5 mb-1">{title}</h3>
        <p className="text-secondary mb-0">{description}</p>
      </div>
      <div className="rounded-3 bg-body-tertiary p-2">
        <label className="form-label small text-secondary mb-1" htmlFor={selectId}>Time window</label>
        <select id={selectId} className="form-select" value={selectedWindow} onChange={event => onWindowChange(Number(event.target.value))}>
          {TIME_WINDOW_OPTIONS.map(option => (
            <option key={option.value} value={option.value}>{option.label}</option>
          ))}
        </select>
      </div>
    </div>
  )
}

export function AiQualityInsightsView({
  data,
  selectedWindow,
  onWindowChange,
}: AiInsightsSliceViewProps): JSX.Element {
  return (
    <div className="d-flex flex-column gap-4">
      <TimeWindowHeader
        title="AI Quality"
        description="Review the quality of automatic file metadata extraction and user validation feedback."
        selectId="aiQualityWindow"
        selectedWindow={selectedWindow}
        onWindowChange={onWindowChange}
      />

      <div className="row g-3">
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard
            label="Analyzed documents"
            value={formatNumber(data.totalProcessedFiles)}
            hint="Documents processed with AI"
            icon="files"
          />
        </div>
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard
            label="Acceptance of AI metadata"
            value={formatPercent(data.averageUserRating)}
            hint="Metadata accepted by users"
            tone="success"
            icon="star"
          />
        </div>
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard
            label="Completed analyses"
            value={formatNumber(data.fileProcessingRecentActivity.filter(item => item.status.toUpperCase() === 'COMPLETED').length)}
            hint="Recent successful file activities"
            tone="primary"
            icon="check2-circle"
          />
        </div>
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard
            label="Rejected or failed"
            value={formatNumber(data.fileProcessingRecentActivity.filter(item => ['REJECTED', 'FAILED'].includes(item.status.toUpperCase())).length)}
            hint="Recent quality issues"
            tone="warning"
            icon="exclamation-triangle"
          />
        </div>
      </div>

      <ActivitySection
        title="File Processing Insights"
        description="Monitor the AI models used for document analysis and inspect the latest processing outcomes."
        modelDistribution={data.fileProcessingModelDistribution}
        activity={data.fileProcessingRecentActivity}
        userLabel="Uploaded by"
        showFileColumn
      />
    </div>
  )
}

export function RagMonitoringView({
  data,
  selectedWindow,
  onWindowChange,
}: AiInsightsSliceViewProps): JSX.Element {
  return (
    <div className="d-flex flex-column gap-4">
      <TimeWindowHeader
        title="RAG Monitoring"
        description="Inspect retrieval-assisted chat latency, failures, retrieved sources, and recent questions."
        selectId="ragMonitoringWindow"
        selectedWindow={selectedWindow}
        onWindowChange={onWindowChange}
      />
      <div className="row g-3">
        <div className="col-12 col-md-6 col-xl-3"><div className="card h-100 border bg-body-tertiary"><div className="card-body"><div className="d-flex align-items-center gap-2 text-secondary small mb-2"><i className="bi bi-arrow-down-up"></i><span>RAG retrieval latency</span></div><div className="h3 mb-0">{formatMs(data.ragAverageRetrievalLatencyMs)}</div></div></div></div>
        <div className="col-12 col-md-6 col-xl-3"><div className="card h-100 border bg-body-tertiary"><div className="card-body"><div className="d-flex align-items-center gap-2 text-secondary small mb-2"><i className="bi bi-chat-square-text"></i><span>RAG LLM latency</span></div><div className="h3 mb-0">{formatMs(data.ragAverageLlmLatencyMs)}</div></div></div></div>
        <div className="col-12 col-md-6 col-xl-3"><div className="card h-100 border bg-body-tertiary"><div className="card-body"><div className="d-flex align-items-center gap-2 text-secondary small mb-2"><i className="bi bi-stopwatch"></i><span>RAG total latency</span></div><div className="h3 mb-0">{formatMs(data.ragAverageTotalLatencyMs)}</div></div></div></div>
        <div className="col-12 col-md-6 col-xl-3"><div className="card h-100 border bg-body-tertiary"><div className="card-body"><div className="d-flex align-items-center gap-2 text-secondary small mb-2"><i className="bi bi-shield-exclamation"></i><span>RAG failure rate</span></div><div className="h3 mb-0">{formatPercent(data.ragFailureRate)}</div></div></div></div>
      </div>

      <ActivitySection
        title="RAG Chat Insights"
        description="Inspect retrieval-assisted chat requests, model usage, and the most frequently retrieved source files."
        modelDistribution={data.ragChatModelDistribution}
        activity={data.ragChatRecentActivity}
        userLabel="Requested by"
        showRagSources
      />
    </div>
  )
}

export default AiQualityInsightsView
