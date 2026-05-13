import {useEffect, useMemo, useState} from 'react'
import type {EventType, ProcessingEvent} from '../API/types'

const EVENT_TYPE_OPTIONS: Array<{ value: '' | EventType; label: string }> = [
    {value: '', label: 'All events'},
    {value: 'PROCESSING_STARTED', label: 'Processing started'},
    {value: 'PROCESSING_COMPLETED', label: 'Processing completed'},
    {value: 'RETRY_ATTEMPTED', label: 'Retry attempted'},
    {value: 'RETRY_EXHAUSTED', label: 'Retry exhausted'},
    {value: 'DOWNLOAD_FAILED', label: 'Download failed'},
    {value: 'UNSUPPORTED_TYPE', label: 'Unsupported type'},
]

function formatDate(value: string): string {
    const date = new Date(value)
    if (Number.isNaN(date.getTime())) return value
    return date.toLocaleString()
}

function formatMs(value?: number | null): string {
    if (value === undefined || value === null || Number.isNaN(value)) return '-'
    return `${value.toFixed(0)} ms`
}

function shortId(value: string): string {
    if (!value) return '-'
    return value.slice(0, 8)
}

function formatEventType(eventType: EventType): string {
    return eventType.toLowerCase().split('_').map(token => token.charAt(0).toUpperCase() + token.slice(1)).join(' ')
}

function eventTypeBadgeClass(eventType: EventType): string {
    switch (eventType) {
        case 'PROCESSING_COMPLETED':
            return 'bg-success-subtle text-success-emphasis'
        case 'PROCESSING_STARTED':
            return 'bg-primary-subtle text-primary-emphasis'
        case 'RETRY_ATTEMPTED':
            return 'bg-warning-subtle text-warning-emphasis'
        case 'RETRY_EXHAUSTED':
        case 'DOWNLOAD_FAILED':
            return 'bg-danger-subtle text-danger-emphasis'
        case 'UNSUPPORTED_TYPE':
            return 'bg-secondary-subtle text-secondary-emphasis'
        default:
            return 'bg-secondary-subtle text-secondary-emphasis'
    }
}

function getJaegerTraceUrl(traceId?: string | null): string | null {
    if (!traceId) return null;
    return `http://localhost:16686/trace/${traceId}`;
}

function getLangfuseTraceUrl(traceId?: string | null, eventType?: EventType): string | null {
    if (!traceId) return null
    const isAiEvent = eventType?.includes('PROCESSING') || eventType?.includes('RETRY')
    if (!isAiEvent) return null

    return `http://localhost:3000/trace/${traceId}`
}

interface ProcessingEventsTableProps {
    events: ProcessingEvent[]
    emptyMessage: string
    showFileColumn?: boolean
    initialPageSize?: number
    title?: string
}

export default function ProcessingEventsTable({
                                                  events,
                                                  emptyMessage,
                                                  showFileColumn = false,
                                                  initialPageSize = 5,
                                                  title,
                                              }: ProcessingEventsTableProps): JSX.Element {
    const [selectedEventType, setSelectedEventType] = useState<'' | EventType>('')
    const [page, setPage] = useState(0)
    const [pageSize, setPageSize] = useState(initialPageSize)

    useEffect(() => {
        setPageSize(initialPageSize)
    }, [initialPageSize])

    useEffect(() => {
        setPage(0)
    }, [selectedEventType, pageSize, events])

    const filteredEvents = useMemo(() => {
        return selectedEventType
            ? events.filter(event => event.eventType === selectedEventType)
            : events
    }, [events, selectedEventType])

    const totalPages = Math.max(1, Math.ceil(filteredEvents.length / pageSize))
    const safePage = Math.min(page, totalPages - 1)

    useEffect(() => {
        if (safePage !== page) setPage(safePage)
    }, [page, safePage])

    const paginatedEvents = useMemo(() => {
        const start = safePage * pageSize
        return filteredEvents.slice(start, start + pageSize)
    }, [filteredEvents, safePage, pageSize])

    return (
        <div className="d-flex flex-column gap-2">
            <div className="d-flex flex-column flex-md-row justify-content-between align-items-md-end gap-3">
                <div>
                    {title ? <h4 className="h6 mb-4">{title}</h4> : null}
                    <div className="small text-secondary">
                        Showing {paginatedEvents.length} of {filteredEvents.length} events
                    </div>
                </div>
                <div>
                    <label className="form-label small text-secondary mb-1" htmlFor="processingEventType">Event
                        type</label>
                    <select
                        id="processingEventType"
                        className="form-select"
                        value={selectedEventType}
                        onChange={event => setSelectedEventType(event.target.value as '' | EventType)}
                    >
                        {EVENT_TYPE_OPTIONS.map(option => (
                            <option key={option.label} value={option.value}>{option.label}</option>
                        ))}
                    </select>
                </div>
            </div>

            {filteredEvents.length === 0 ? (
                <p className="text-secondary mb-0">{emptyMessage}</p>
            ) : (
                <>
                    <div className="mt-1 table-responsive">
                        <table className="table align-middle mb-0" style={{tableLayout: 'auto'}}>
                            <thead>
                            <tr>
                                <th>Event</th>
                                {showFileColumn ? <th>File</th> : null}
                                <th>Version</th>
                                <th>Owner</th>
                                <th>Attempt</th>
                                <th>Duration</th>
                                <th>Error</th>
                                <th>Created</th>
                                <th className='text-center'>Jaeger</th>
                                <th className="text-center">Langfuse</th>
                            </tr>
                            </thead>
                            <tbody>
                            {paginatedEvents.map(event => (
                                <tr key={event.id}>
                                    <td className="py-3"><span
                                        className={`badge ${eventTypeBadgeClass(event.eventType)}`}>{formatEventType(event.eventType)}</span>
                                    </td>
                                    {showFileColumn ? (
                                        <td className="small py-3">
                                            <div>#{shortId(event.fileId)}</div>
                                        </td>
                                    ) : null}
                                    <td className="small text-secondary py-3">{shortId(event.fileVersionId)}</td>
                                    <td className="small text-secondary py-3">{shortId(event.ownerUserId)}</td>
                                    <td className="py-3">{event.attemptNumber}</td>
                                    <td className="py-3">{formatMs(event.durationMs)}</td>
                                    <td className="small py-3"
                                        style={{wordWrap: 'break-word', whiteSpace: 'normal', maxWidth: '250px'}}>
                                        {event.errorMessage ? (
                                            <div className="text-danger-emphasis" title={event.errorMessage}>
                                                {event.errorMessage}
                                            </div>
                                        ) : (
                                            <span className="text-secondary">-</span>
                                        )}
                                    </td>
                                    <td className="small text-secondary py-3"
                                        style={{whiteSpace: 'nowrap'}}>{formatDate(event.createdAt)}</td>
                                    <td className="text-center py-3">
                                        {event.traceId ? (
                                            <a
                                                href={getJaegerTraceUrl(event.traceId)!}
                                                target="_blank"
                                                rel="noreferrer"
                                                className="btn btn-primary btn-sm px-3 shadow-sm"
                                                title="Open Jaeger Trace"
                                                style={{
                                                    fontSize: '0.85rem',
                                                    fontWeight: '600',
                                                    borderRadius: '8px',
                                                    minWidth: '100px'
                                                }}
                                            >
                                                <i className="bi bi-search me-2" style={{fontSize: '0.75rem'}}></i>
                                                Jaeger
                                            </a>
                                        ) : (
                                            <span className="text-secondary opacity-50">-</span>
                                        )}
                                    </td>
                                    <td className="text-center py-3">
                                        {getLangfuseTraceUrl(event.traceId, event.eventType) ? (
                                            <a href={getLangfuseTraceUrl(event.traceId, event.eventType)!} target="_blank" rel="noreferrer"
                                               className="btn btn-dark btn-sm shadow-sm"
                                               style={{fontSize: '0.75rem', fontWeight: '600', width: '95px', borderRadius: '8px', backgroundColor: '#000'}}>
                                                <i className="bi bi-cpu me-1"></i> AI OPS
                                            </a>
                                        ) : <span className="text-muted opacity-50">—</span>}
                                    </td>
                                </tr>
                            ))}
                            </tbody>
                        </table>
                    </div>
                    <div className="d-flex justify-content-between align-items-center mt-3 gap-3">
                        <div className="input-group" style={{maxWidth: 220}}>
                            <span className="input-group-text">Per page</span>
                            <input
                                id="processingEventPageSize"
                                className="form-control"
                                value={pageSize}
                                type="number"
                                min={1}
                                max={200}
                                onChange={event => setPageSize(Math.max(1, Number(event.target.value) || 1))}
                            />
                        </div>

                        <div className="btn-group">
                            <button
                                type="button"
                                className="btn btn-outline-secondary"
                                onClick={() => setPage(current => Math.max(0, current - 1))}
                                disabled={safePage === 0}
                            >
                                <i className="bi bi-chevron-left"></i>
                            </button>
                            <span className="btn btn-outline-secondary disabled">{safePage + 1} / {totalPages}</span>
                            <button
                                type="button"
                                className="btn btn-outline-secondary"
                                onClick={() => setPage(current => Math.min(totalPages - 1, current + 1))}
                                disabled={safePage >= totalPages - 1}
                            >
                                <i className="bi bi-chevron-right"></i>
                            </button>
                        </div>
                    </div>
                </>
            )}
        </div>
    )
}
