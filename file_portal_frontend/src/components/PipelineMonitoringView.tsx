import type { PipelineStats, ProcessingEvent } from '../API/types'
import ProcessingEventsTable from './ProcessingEventsTable'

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

interface DetailMetricCardProps {
  label: string
  value: string
  hint: string
  icon: string
}

function formatNumber(value: number): string {
  return new Intl.NumberFormat('en-US').format(value)
}

function formatMs(value?: number): string {
  if (value === undefined || value === null || Number.isNaN(value)) return '-'
  return `${value.toFixed(0)} ms`
}

function formatPercentValue(value?: number): string {
  if (value === undefined || value === null || Number.isNaN(value)) return '-'
  return `${value.toFixed(1)}%`
}

function formatDate(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString()
}

function MetricCard({ label, value, hint, tone = 'light', icon }: MetricCardProps): JSX.Element {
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

function DetailMetricCard({ label, value, hint, icon }: DetailMetricCardProps): JSX.Element {
  return (
    <div className="card h-100 border bg-body-tertiary">
      <div className="card-body d-flex flex-column gap-2">
        <div className="d-flex align-items-center gap-2 text-secondary small">
          <i className={`bi bi-${icon}`} aria-hidden="true"></i>
          <span>{label}</span>
        </div>
        <div className="h3 mb-0">{value}</div>
        <div className="small text-secondary">{hint}</div>
      </div>
    </div>
  )
}

interface PipelineMonitoringViewProps {
  pipelineStats: PipelineStats | null
  activeEvents: ProcessingEvent[]
  selectedWindow: number
  onWindowChange: (value: number) => void
}

export default function PipelineMonitoringView({
  pipelineStats,
  activeEvents,
  selectedWindow,
  onWindowChange,
}: PipelineMonitoringViewProps): JSX.Element {
  return (
    <div className="d-flex flex-column gap-4">
      <div className="d-flex flex-column flex-lg-row justify-content-between align-items-lg-end gap-3">
        <div>
          <h3 className="h5 mb-1">Pipeline Insights</h3>
          <p className="text-secondary mb-0">Track AI processing throughput, failures, retries, and recent events from the ingestion pipeline.</p>
        </div>
        <div className="rounded-3 bg-body-tertiary p-2">
          <label className="form-label small text-secondary mb-1" htmlFor="pipelineWindow">Time window</label>
          <select id="pipelineWindow" className="form-select" value={selectedWindow} onChange={event => onWindowChange(Number(event.target.value))}>
            {TIME_WINDOW_OPTIONS.map(option => (
              <option key={option.value} value={option.value}>{option.label}</option>
            ))}
          </select>
        </div>
      </div>

      {pipelineStats ? (
        <>
          <div className="row g-3">
            <div className="col-12 col-md-6 col-xl-3">
              <MetricCard
                label="Total events"
                value={formatNumber(pipelineStats.totalEvents)}
                hint={`From ${formatDate(pipelineStats.periodStart)}`}
                icon="collection"
              />
            </div>
            <div className="col-12 col-md-6 col-xl-3">
              <MetricCard
                label="AI success rate"
                value={formatPercentValue(pipelineStats.aiSuccessRate)}
                hint="Only AI failures"
                tone="success"
                icon="check2-circle"
              />
            </div>
            <div className="col-12 col-md-6 col-xl-3">
              <MetricCard
                label="Retry attempts"
                value={formatNumber(pipelineStats.retryAttemptedCount)}
                hint={`AI success ${formatPercentValue(pipelineStats.aiSuccessRate)}`}
                tone="warning"
                icon="arrow-repeat"
              />
            </div>
            <div className="col-12 col-md-6 col-xl-3">
              <MetricCard
                label="Failed outcomes"
                value={formatNumber(pipelineStats.totalFailedCount)}
                hint={`Download ${pipelineStats.downloadFailedCount} | Unsupported ${pipelineStats.unsupportedTypeCount}`}
                tone="danger"
                icon="exclamation-octagon"
              />
            </div>
          </div>

          <div className="row g-3">
            <div className="col-12 col-md-6 col-xl-4">
              <DetailMetricCard
                label="Average processing time"
                value={formatMs(pipelineStats.avgProcessingTimeMs ?? undefined)}
                hint="Average latency from file ingestion to final pipeline outcome"
                icon="stopwatch"
              />
            </div>
            <div className="col-12 col-md-6 col-xl-4">
              <DetailMetricCard
                label="Overall success rate"
                value={formatPercentValue(pipelineStats.successRate)}
                hint="Includes unsupported and download outcomes"
                icon="percent"
              />
            </div>
            <div className="col-12 col-md-6 col-xl-4">
              <DetailMetricCard
                label="AI processing failures"
                value={formatNumber(pipelineStats.aiProcessingFailedCount)}
                hint="Excludes download and unsupported file types"
                icon="x-circle"
              />
            </div>
          </div>

          <div className="card border bg-body-tertiary">
            <div className="card-body">
              <ProcessingEventsTable
                events={activeEvents}
                emptyMessage="No pipeline events match the selected filters."
                showFileColumn
                initialPageSize={5}
                title="Recent pipeline events"
              />
            </div>
          </div>
        </>
      ) : (
        <div className="alert alert-warning mb-0" role="alert">Pipeline monitoring data is currently unavailable.</div>
      )}
    </div>
  )
}
