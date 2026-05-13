import { useEffect, useMemo, useState } from 'react'
import { getTokenGovernanceSummary } from '../API/api'
import type { AiInsightsSummary, TokenBudgetUsage, TokenGovernanceSummary } from '../API/types'

const TIME_WINDOW_OPTIONS = [
  { value: 1, label: 'Last hour' },
  { value: 24, label: 'Last day' },
  { value: 72, label: 'Last 3 days' },
  { value: 168, label: 'Last 7 days' },
] as const

interface AiUsageCostViewProps {
  data: AiInsightsSummary
  selectedWindow: number
  onWindowChange: (value: number) => void
}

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

function formatUsd(value: number): string {
  return new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 4 }).format(value)
}

function formatPercentValue(value?: number): string {
  if (value === undefined || value === null || Number.isNaN(value)) return '-'
  return `${value.toFixed(1)}%`
}

function formatRate(value?: number): string {
  if (value === undefined || value === null || Number.isNaN(value)) return '-'
  return `${(value * 100).toFixed(2)}%`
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

function BudgetTable({ rows, kind }: { rows: TokenBudgetUsage[]; kind: 'user' | 'team' }): JSX.Element {
  if (!rows.length) return <p className="text-secondary mb-0">No usage available in the selected window.</p>

  return (
    <div className="table-responsive">
      <table className="table table-sm align-middle mb-0">
        <thead>
          <tr>
            <th>{kind === 'user' ? 'User' : 'Department'}</th>
            {kind === 'user' ? <th>Department</th> : null}
            <th>Used</th>
            <th>Remaining</th>
            <th>Usage</th>
            <th>Throttled</th>
          </tr>
        </thead>
        <tbody>
          {rows.map(row => (
            <tr key={`${kind}-${row.name}`}>
              <td className="fw-semibold">{row.name}</td>
              {kind === 'user' ? <td>{row.team || '-'}</td> : null}
              <td>{formatNumber(row.usedTokens)}</td>
              <td>{formatNumber(row.remainingTokens)}</td>
              <td>{formatPercentValue(row.usagePercentage)}</td>
              <td>{formatNumber(row.throttledRequestCount)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export default function AiUsageCostView({ data, selectedWindow, onWindowChange }: AiUsageCostViewProps): JSX.Element {
  const [tokenGovernance, setTokenGovernance] = useState<TokenGovernanceSummary | null>(null)
  const [loadingGovernance, setLoadingGovernance] = useState(false)

  useEffect(() => {
    let active = true
    setLoadingGovernance(true)
    getTokenGovernanceSummary(selectedWindow)
      .then(summary => {
        if (active) setTokenGovernance(summary)
      })
      .catch(() => {
        if (active) setTokenGovernance(null)
      })
      .finally(() => {
        if (active) setLoadingGovernance(false)
      })

    return () => {
      active = false
    }
  }, [selectedWindow])

  const combinedModelDistribution = useMemo(() => {
    const combined = new Map<string, number>()
    Object.entries(data.fileProcessingModelDistribution || {}).forEach(([model, count]) => {
      combined.set(model, (combined.get(model) || 0) + count)
    })
    Object.entries(data.ragChatModelDistribution || {}).forEach(([model, count]) => {
      combined.set(model, (combined.get(model) || 0) + count)
    })
    const total = Array.from(combined.values()).reduce((sum, value) => sum + value, 0)
    return Array.from(combined.entries())
      .sort((a, b) => b[1] - a[1])
      .map(([model, count]) => ({ model, count, percentage: total > 0 ? (count / total) * 100 : 0 }))
  }, [data.fileProcessingModelDistribution, data.ragChatModelDistribution])

  return (
    <div className="d-flex flex-column gap-4">
      <div className="d-flex flex-column flex-lg-row justify-content-between align-items-lg-end gap-3">
        <div>
          <h3 className="h5 mb-1">AI Usage & Cost</h3>
          <p className="text-secondary mb-0">Track token consumption, estimated spend, model usage, quotas, and rate-limit pressure.</p>
        </div>
        <div className="rounded-3 bg-body-tertiary p-2">
          <label className="form-label small text-secondary mb-1" htmlFor="aiUsageWindow">Time window</label>
          <select id="aiUsageWindow" className="form-select" value={selectedWindow} onChange={event => onWindowChange(Number(event.target.value))}>
            {TIME_WINDOW_OPTIONS.map(option => (
              <option key={option.value} value={option.value}>{option.label}</option>
            ))}
          </select>
        </div>
      </div>

      <div className="row g-3">
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard label="Total tokens used" value={formatNumber(data.totalTokensUsed)} hint="Across file processing and RAG" tone="primary" icon="cpu" />
        </div>
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard label="Estimated AI cost" value={formatUsd(data.estimatedCostUsd)} hint="Approximate USD spend" tone="warning" icon="cash-coin" />
        </div>
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard label="Remaining quota" value={tokenGovernance ? formatNumber(tokenGovernance.totalRemainingTokens) : '-'} hint={tokenGovernance ? `Budget ${formatNumber(tokenGovernance.totalBudgetTokens)} tokens` : 'Governance unavailable'} tone="success" icon="fuel-pump" />
        </div>
        <div className="col-12 col-md-6 col-xl-3">
          <MetricCard label="Throttled requests" value={tokenGovernance ? formatNumber(tokenGovernance.throttledRequestCount) : '-'} hint={tokenGovernance ? `HTTP 429: ${formatNumber(tokenGovernance.http429Count)}` : 'Governance unavailable'} tone="danger" icon="exclamation-triangle" />
        </div>
      </div>

      <div className="row g-3">
        <div className="col-12 col-xl-5">
          <div className="card border bg-body-tertiary h-100">
            <div className="card-body">
              <h4 className="h6 mb-3">AI model usage distribution</h4>
              {combinedModelDistribution.length === 0 ? (
                <p className="text-secondary mb-0">No model usage data yet.</p>
              ) : (
                <div className="d-flex flex-column gap-3">
                  {combinedModelDistribution.map(row => (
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
            </div>
          </div>
        </div>

        <div className="col-12 col-xl-7">
          <div className="card border bg-body-tertiary h-100">
            <div className="card-body d-flex flex-column gap-3">
              <div>
                <h4 className="h6 mb-1">Token quota and rate-limit governance</h4>
                <p className="small text-secondary mb-0">Budget residuals and throttling metrics computed from Langfuse generations.</p>
              </div>
              {loadingGovernance ? (
                <div className="text-secondary">Loading governance metrics...</div>
              ) : tokenGovernance ? (
                <div className="row g-3">
                  <div className="col-12 col-md-4">
                    <MetricCard label="Budget used" value={formatPercentValue(tokenGovernance.totalUsagePercentage)} hint={`${formatNumber(tokenGovernance.totalUsedTokens)} tokens`} icon="bank" />
                  </div>
                  <div className="col-12 col-md-4">
                    <MetricCard label="Throttle rate" value={formatRate(tokenGovernance.throttledRequestRate)} hint="Throttled observations" icon="speedometer2" />
                  </div>
                  <div className="col-12 col-md-4">
                    <MetricCard label="Burn rate" value={`${formatNumber(tokenGovernance.estimatedBurnRateTokensPerHour)} tok/h`} hint="Estimated consumption speed" icon="graph-up-arrow" />
                  </div>
                </div>
              ) : (
                <div className="alert alert-warning mb-0" role="alert">Token governance metrics are currently unavailable.</div>
              )}
            </div>
          </div>
        </div>
      </div>

      {tokenGovernance ? (
        <div className="row g-3">
          <div className="col-12 col-xl-6">
            <div className="card border bg-body-tertiary">
              <div className="card-body">
                <h4 className="h6 mb-3">Top users by token usage</h4>
                <BudgetTable rows={tokenGovernance.users} kind="user" />
              </div>
            </div>
          </div>
          <div className="col-12 col-xl-6">
            <div className="card border bg-body-tertiary">
              <div className="card-body">
                <h4 className="h6 mb-3">Top departments by token usage</h4>
                <BudgetTable rows={tokenGovernance.teams} kind="team" />
              </div>
            </div>
          </div>
        </div>
      ) : null}
    </div>
  )
}
