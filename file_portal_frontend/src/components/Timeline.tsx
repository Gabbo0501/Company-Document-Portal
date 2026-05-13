import { DocumentTimelineEvent } from '../utils/types';
import React, { useEffect, useState } from 'react';

interface DocumentTimelineProps {
    fileId: string;
    isAdmin: boolean;
}

export default function Timeline({ fileId, isAdmin }: DocumentTimelineProps): JSX.Element {
    const [events, setEvents] = useState<DocumentTimelineEvent[]>([]);
    const [loading, setLoading] = useState<boolean>(true);
    const [error, setError] = useState<string | null>(null);

    useEffect(() => {
        const fetchTimeline = async () => {
            try {
                // NOTA: Usa credentials 'include' per passare il cookie di Keycloak all'API Gateway
                const response = await fetch(`/api/files/${fileId}/timeline`, {
                    method: 'GET',
                    credentials: 'include',
                });

                if (!response.ok) {
                    throw new Error('Failed to load document timeline.');
                }

                const data: DocumentTimelineEvent[] = await response.json();
                setEvents(data);
            } catch (err: any) {
                setError(err.message || 'Unknown error occurred');
            } finally {
                setLoading(false);
            }
        };

        fetchTimeline();
    }, [fileId]);

    const getBadgeClass = (type: string) => {
        if (type === 'ERROR') return 'bg-danger';
        if (type.includes('COMPLETED')) return 'bg-success';
        if (type === 'RETRY_ATTEMPTED') return 'bg-warning text-dark';
        return 'bg-primary';
    };

    if (loading) {
        return (
            <div className="d-flex justify-content-center py-2">
                <div className="spinner-border spinner-border-sm text-secondary" role="status" aria-hidden="true">
                    <span className="visually-hidden">Loading...</span>
                </div>
            </div>
        );
    }

    if (error) {
        return <div className="alert alert-danger mb-0" role="alert">{error}</div>;
    }

    if (events.length === 0) {
        return <div className="text-muted">Nessun evento registrato per questo documento.</div>;
    }

    return (
        <div className="px-2">
            {events.map((event, index) => {
                const isLast = index === events.length - 1;
                return (
                    <div key={event.id} className={`position-relative ps-4 ${!isLast ? 'border-start border-2 border-secondary border-opacity-25 pb-4' : ''}`}>
                        {/* Pallino della timeline */}
                        <span
                            className={`position-absolute translate-middle p-2 rounded-circle border border-2 border-white ${getBadgeClass(event.eventType)}`}
                            style={{ left: 0, top: '8px' }}
                        ></span>

                        <div className="d-flex flex-column">
                            <div className="d-flex align-items-baseline gap-2">
                                <span className="fw-normal text-dark">
                                    {event.eventType.replace(/_/g, ' ')}
                                </span>
                                <small className="text-muted">
                                    {new Date(event.createdAt).toLocaleString()}
                                </small>
                            </div>

                            {event.message && (
                                <span className={`small mt-1 ${event.eventType === 'ERROR' ? 'text-danger fw-normal' : 'text-secondary'}`}>
                                    {event.message}
                                </span>
                            )}

                            {/* Tasto per Jaeger (Visibile solo agli Admin in caso di Errore) */}
                            {event.traceId && event.eventType === 'ERROR' && isAdmin && (
                                <div className="mt-2">
                                    <a
                                        href={`http://localhost:16686/trace/${event.traceId}`}
                                        target="_blank"
                                        rel="noopener noreferrer"
                                        className="btn btn-sm btn-outline-danger"
                                    >
                                        <i className="bi bi-bug me-1"></i> Analizza su Jaeger
                                    </a>
                                </div>
                            )}
                        </div>
                    </div>
                );
            })}
        </div>
    );
}