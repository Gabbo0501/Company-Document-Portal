import {useMemo, useState} from 'react'
import type {SystemHealthComponent, SystemHealthResponse} from '../API/types'

interface SystemStatusViewProps {
    data: SystemHealthResponse | null
    loading: boolean
    error: string
    onRefresh: () => void
}

interface MetricCardProps {
    label: string
    value: string
    hint: string
    tone?: 'light' | 'success' | 'warning' | 'danger'
    valueTone?: 'light' | 'success' | 'warning' | 'danger'
    icon: string
    emphasize?: boolean
}

function formatDate(value: string): string {
    const date = new Date(value)
    if (Number.isNaN(date.getTime())) return value
    return date.toLocaleString()
}

const getJaegerUrl = (component: SystemHealthComponent): string | null => {
    const baseUrl = "http://localhost:16686/search";
    const name = component.name.toLowerCase();

    if (name.includes('gateway')) return `${baseUrl}?service=ApiGateway&lookback=1h`;
    if (name.includes('ai-processing')) return `${baseUrl}?service=ai-processing-service&lookback=1h`;
    if (name.includes('file-service')) return `${baseUrl}?service=FileService&lookback=1h`;
    if (name.includes('user-detail')) return `${baseUrl}?service=UserDetailService&lookback=1h`;
    if (name.includes('jaeger')) return `${baseUrl}?service=jaeger-all-in-one&lookback=1h`;

    return null;
};

function MetricCard({
                        label,
                        value,
                        hint,
                        tone = 'light',
                        valueTone = tone,
                        icon,
                        emphasize = false
                    }: MetricCardProps): JSX.Element {
    const textTone = tone === 'light' ? 'secondary' : `${tone}-emphasis`
    const valueClass = valueTone === 'light'
        ? ''
        : tone === 'light'
            ? valueTone === 'warning'
                ? 'text-warning-emphasis'
                : `text-${valueTone}`
            : `text-${valueTone}-emphasis`
    const borderClass = emphasize && tone !== 'light' ? `border-${tone}` : ''

    return (
        <div className={`rounded-4 border h-100 p-3 bg-${tone}-subtle ${borderClass}`}>
            <div className="d-flex justify-content-between align-items-start gap-3">
                <div>
                    <div className={`small text-${textTone}`}>{label}</div>
                    <div className={`display-6 fw-semibold ${valueClass}`}>{value}</div>
                    <div className={`small text-${textTone}`}>{hint}</div>
                </div>
                <div
                    className={`rounded-3 bg-white text-${tone === 'light' ? 'secondary' : tone} d-inline-flex align-items-center justify-content-center flex-shrink-0`}
                    style={{width: 40, height: 40}}>
                    <i className={`bi bi-${icon}`} aria-hidden="true"></i>
                </div>
            </div>
        </div>
    )
}

export default function SystemStatusView({
                                             data,
                                             loading,
                                             error,
                                             onRefresh
                                         }: SystemStatusViewProps): JSX.Element {
    const [typeFilter, setTypeFilter] = useState<'all' | 'service' | 'dependency'>('all')
    const [statusFilter, setStatusFilter] = useState<'all' | 'UP' | 'DEGRADED' | 'DOWN'>('all')

    const filteredComponents = useMemo<SystemHealthComponent[]>(() => {
        if (!data) return []
        return data.components.filter((component) => {
            const byType = typeFilter === 'all' || component.type.toLowerCase() === typeFilter
            const byStatus = statusFilter === 'all' || component.status === statusFilter
            return byType && byStatus
        })
    }, [data, typeFilter, statusFilter])

    if (loading) {
        return (
            <div className="d-flex justify-content-center align-items-center py-5" style={{minHeight: 220}}>
                <span className="spinner-border text-secondary" role="status" aria-hidden="true"></span>
            </div>
        )
    }

    if (error) {
        return (
            <div className="alert alert-danger d-flex justify-content-between align-items-center mb-0" role="alert">
                <div>
                    <strong>Unable to load system health.</strong> {error}
                </div>
            </div>
        )
    }

    if (!data || data.components.length === 0) {
        return (
            <div className="border rounded-4 bg-body-tertiary p-4 p-lg-5 text-center">
                <h5 className="mb-2">No system health data available</h5>
                <p className="text-secondary mb-3">No components were returned by the health aggregator.</p>
                <button type="button" className="btn btn-outline-primary" onClick={onRefresh}>Refresh</button>
            </div>
        )
    }

    const statusClass = data.status === 'UP'
        ? 'success'
        : data.status === 'DEGRADED'
            ? 'warning'
            : 'danger'

    const lastUpdated = formatDate(data.timestamp)

    return (
        <div className="d-flex flex-column gap-4">
            <div className="d-flex flex-column flex-lg-row justify-content-between align-items-lg-end gap-3 ps-1">
                <div>
                    <h3 className="h5 mb-1">System Status</h3>
                    <p className="text-secondary mb-0">Monitor core services and dependencies with a live status
                        snapshot of the platform.</p>
                </div>
                <div className="d-flex gap-2 align-items-end flex-wrap">
                    <button type="button" className="btn btn-outline-primary" onClick={onRefresh}>
                        <i className="bi bi-arrow-clockwise me-2" aria-hidden="true"></i>
                        Refresh
                    </button>
                </div>
            </div>

            <div className="row g-3">
                <div className="col-12 col-md-6 col-xl-3">
                    <MetricCard
                        label="Global status"
                        value={data.status}
                        hint={`Snapshot ${lastUpdated}`}
                        tone="light"
                        valueTone={statusClass}
                        icon="activity"
                    />
                </div>
                <div className="col-12 col-md-6 col-xl-3">
                    <MetricCard
                        label="Components up"
                        value={String(data.summary.up)}
                        hint="Healthy components"
                        tone="success"
                        valueTone="light"
                        icon="check2-circle"
                    />
                </div>
                <div className="col-12 col-md-6 col-xl-3">
                    <MetricCard
                        label="Degraded"
                        value={String(data.summary.degraded)}
                        hint="Warning state"
                        tone="warning"
                        valueTone="light"
                        icon="exclamation-triangle"
                    />
                </div>
                <div className="col-12 col-md-6 col-xl-3">
                    <MetricCard
                        label="Down"
                        value={String(data.summary.down)}
                        hint="Unavailable components"
                        tone="danger"
                        valueTone="light"
                        icon="x-octagon"
                    />
                </div>
            </div>

            <div className="card border bg-body-tertiary">
                <div className="card-body">
                    {data.stale && (
                        <div className="alert alert-warning py-2 mb-4" role="alert">
                            The health snapshot is stale. Try refreshing.
                        </div>
                    )}
                    <div
                        className="d-flex flex-column flex-md-row justify-content-between align-items-md-end gap-3 mb-3">
                        <div>
                            <h4 className="h6 mb-1">System components</h4>
                            <div
                                className="small text-secondary">Showing {filteredComponents.length} of {data.components.length} components
                            </div>
                        </div>
                        <div className="d-flex gap-2 align-items-end flex-wrap">
                            <div>
                                <label className="form-label small text-secondary mb-1"
                                       htmlFor="healthTypeFilter">Type</label>
                                <select
                                    id="healthTypeFilter"
                                    className="form-select"
                                    value={typeFilter}
                                    onChange={(e) => setTypeFilter(e.target.value as 'all' | 'service' | 'dependency')}
                                >
                                    <option value="all">All Types</option>
                                    <option value="service">Service</option>
                                    <option value="dependency">Dependency</option>
                                </select>
                            </div>
                            <div>
                                <label className="form-label small text-secondary mb-1"
                                       htmlFor="healthStatusFilter">Status</label>
                                <select
                                    id="healthStatusFilter"
                                    className="form-select"
                                    value={statusFilter}
                                    onChange={(e) => setStatusFilter(e.target.value as 'all' | 'UP' | 'DEGRADED' | 'DOWN')}
                                >
                                    <option value="all">All Statuses</option>
                                    <option value="UP">UP</option>
                                    <option value="DEGRADED">DEGRADED</option>
                                    <option value="DOWN">DOWN</option>
                                </select>
                            </div>
                        </div>
                    </div>
                    <div className="table-responsive">
                        <table className="table table-hover align-middle mb-0">
                            <thead>
                            <tr>
                                <th>Component</th>
                                <th>Type</th>
                                <th>Status</th>
                                <th>Critical</th>
                                <th>Latency</th>
                                <th>Last response</th>
                                <th>Checked At</th>
                                <th>Observability</th>
                            </tr>
                            </thead>
                            <tbody>
                            {filteredComponents.map((component) => (
                                <tr key={component.name}>
                                    <td className="fw-semibold">{component.name}</td>
                                    <td className="text-capitalize text-muted">{component.type}</td>
                                    <td>
                                        <span
                                            className={`badge fw-bold ${component.status === 'UP' ? 'bg-success-subtle text-success-emphasis' : component.status === 'DEGRADED' ? 'bg-warning-subtle text-warning-emphasis' : 'bg-danger-subtle text-danger-emphasis'}`}>
                                            {component.status}
                                        </span>
                                    </td>
                                    <td>
                                        <span className="text-muted">{component.critical ? 'Yes' : 'No'}</span>
                                    </td>
                                    <td className="text-muted">{Math.round(component.latencyMs)} ms</td>
                                    <td className="text-muted">{component.cause || '-'}</td>
                                    <td className="text-muted">{formatDate(component.checkedAt)}</td>
                                    <td className="text-center py-3">
                                        {getJaegerUrl(component) ? (
                                            <a
                                                href={getJaegerUrl(component) || '#'}
                                                target="_blank"
                                                rel="noreferrer"
                                                className="btn btn-primary btn-sm px-3 shadow-sm"
                                                style={{
                                                    fontSize: '0.85rem',
                                                    fontWeight: '600',
                                                    borderRadius: '8px',
                                                    minWidth: '100px'
                                                }}
                                            >
                                                <i className="bi bi-search me-2" style={{ fontSize: '0.75rem' }}></i> Trace
                                            </a>
                                        ) : (
                                            <span className="text-muted opacity-50">—</span>
                                        )}
                                    </td>
                                </tr>
                            ))}
                            {filteredComponents.length === 0 && (
                                <tr>
                                    <td colSpan={7} className="text-center text-muted py-4">No components match current
                                        filters.
                                    </td>
                                </tr>
                            )}
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        </div>
    )
}