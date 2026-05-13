import {useEffect, useMemo, useState} from 'react'
import {
    getAiInsightsSummary,
    getPipelineStats,
    getProcessingEvents,
    getSystemHealth,
} from '../API/api'
import type {AiInsightsSummary, PipelineStats, ProcessingEvent, ProcessingEventsPage, SystemHealthResponse} from '../API/types'
import { AiQualityInsightsView, RagMonitoringView } from '../components/AiDetailsInsightsView'
import AiUsageCostView from '../components/AiUsageCostView'
import PipelineMonitoringView from '../components/PipelineMonitoringView'
import PageHeader from '../components/PageHeader'
import SystemStatusView from "../components/SystemStatusView.tsx";
import ObservabilityDashboard from "../components/ObservabilityDashboard.tsx";

export default function AiInsightsPage(): JSX.Element {
    const [data, setData] = useState<AiInsightsSummary | null>(null)
    const [pipelineStats, setPipelineStats] = useState<PipelineStats | null>(null)
    const [eventsPage, setEventsPage] = useState<ProcessingEventsPage | null>(null)
    const [aiLoading, setAiLoading] = useState(false)
    const [aiError, setAiError] = useState('')
    const [pipelineLoading, setPipelineLoading] = useState(false)
    const [pipelineStatsError, setPipelineStatsError] = useState('')
    const [pipelineEventsError, setPipelineEventsError] = useState('')
    const [pipelineWindow, setPipelineWindow] = useState<number>(24)
    const [aiDetailsWindow, setAiDetailsWindow] = useState<number>(24)
    const [activeView, setActiveView] = useState<'pipeline' | 'ai-usage' | 'ai-quality' | 'rag-monitoring' | 'system-status' | 'observability'>('pipeline')
    const activeEvents = useMemo<ProcessingEvent[]>(() => eventsPage?.content ?? [], [eventsPage])
    const [systemHealth, setSystemHealth] = useState<SystemHealthResponse | null>(null)
    const [systemLoading, setSystemLoading] = useState(false)
    const [systemError, setSystemError] = useState('')
    const needsAiInsights = activeView === 'ai-usage' || activeView === 'ai-quality' || activeView === 'rag-monitoring'

    useEffect(() => {
        if (activeView === 'system-status') {
            async function loadHealth() {
                setSystemLoading(true)
                setSystemError('')
                try {
                    const health = await getSystemHealth()
                    setSystemHealth(health)
                } catch (e) {
                    setSystemError((e as Error)?.message || 'Failed to load system health')
                } finally {
                    setSystemLoading(false)
                }
            }

            void loadHealth()
            const interval = setInterval(loadHealth, 30000)
            return () => clearInterval(interval)
        }
    }, [activeView])

    useEffect(() => {
        if (!needsAiInsights) return

        let active = true

        async function loadAiInsights(): Promise<void> {
            setAiLoading(true)
            setAiError('')
            try {
                const summary = await getAiInsightsSummary(aiDetailsWindow)
                if (active) setData(summary)
            } catch (e) {
                if (active) setAiError((e as Error)?.message || 'Failed to load AI insights')
            } finally {
                if (active) setAiLoading(false)
            }
        }

        void loadAiInsights()
        return () => { active = false }
    }, [aiDetailsWindow, needsAiInsights])

    useEffect(() => {
        if (activeView !== 'pipeline') return

        let active = true

        async function loadPipelineMonitoring(): Promise<void> {
            setPipelineLoading(true)
            setPipelineStatsError('')
            setPipelineEventsError('')
            try {
                const [statsResult, eventsResult] = await Promise.allSettled([
                    getPipelineStats(pipelineWindow),
                    getProcessingEvents({ since: pipelineWindow, page: 0, size: 100 }),
                ])
                if (active) {
                    if (statsResult.status === 'fulfilled') {
                        setPipelineStats(statsResult.value)
                    } else {
                        setPipelineStats(null)
                        setPipelineStatsError((statsResult.reason as Error)?.message || 'Failed to load pipeline statistics')
                    }

                    if (eventsResult.status === 'fulfilled') {
                        setEventsPage(eventsResult.value)
                    } else {
                        setEventsPage(null)
                        setPipelineEventsError((eventsResult.reason as Error)?.message || 'Failed to load pipeline events')
                    }
                }
            } catch (e) {
                if (active) setPipelineStatsError((e as Error)?.message || 'Failed to load pipeline monitoring')
            } finally {
                if (active) setPipelineLoading(false)
            }
        }

        void loadPipelineMonitoring()
        return () => { active = false }
    }, [activeView, pipelineWindow])

    let content: JSX.Element = <></>

    if (activeView === 'system-status') {
        content = (
            <SystemStatusView
                data={systemHealth}
                loading={systemLoading}
                error={systemError}
                onRefresh={() => {
                    setSystemLoading(true)
                    setSystemError('')
                    getSystemHealth(true)
                        .then((value) => setSystemHealth(value))
                        .catch((e) => setSystemError((e as Error)?.message || 'Failed to load system health'))
                        .finally(() => setSystemLoading(false))
                }}
            />
        )
    } else if (activeView === 'observability') {
        content = <ObservabilityDashboard />
    } else if (activeView === 'pipeline') {
        if (pipelineLoading) {
            content = (
                <div className="d-flex justify-content-center align-items-center py-5" style={{minHeight: 320}}>
                    <span className="spinner-border text-secondary" role="status" aria-hidden="true"></span>
                </div>
            )
        } else {
            content = (
                <div className="d-flex flex-column gap-3">
                    {pipelineStatsError ? (
                        <div className="alert alert-danger mb-0" role="alert">
                            <strong>Unable to load pipeline statistics.</strong> {pipelineStatsError}
                        </div>
                    ) : null}
                    {pipelineEventsError ? (
                        <div className="alert alert-warning mb-0" role="alert">
                            <strong>Unable to load recent pipeline events.</strong> {pipelineEventsError}
                        </div>
                    ) : null}
                    <PipelineMonitoringView
                        pipelineStats={pipelineStats}
                        activeEvents={activeEvents}
                        selectedWindow={pipelineWindow}
                        onWindowChange={setPipelineWindow}
                    />
                </div>
            )
        }
    } else if (aiLoading) {
        content = (
            <div className="d-flex justify-content-center align-items-center py-5" style={{minHeight: 320}}>
                <span className="spinner-border text-secondary" role="status" aria-hidden="true"></span>
            </div>
        )
    } else if (aiError) {
        content = (
            <div className="alert alert-danger mb-0" role="alert">
                <strong>Unable to load AI insights.</strong> {aiError}
            </div>
        )
    } else if (!data) {
        content = (
            <div className="border rounded-4 bg-body-tertiary p-4 p-lg-5 text-center">
                <div className="mx-auto mb-3 rounded-3 bg-warning-subtle text-warning d-inline-flex align-items-center justify-content-center" style={{width: 52, height: 52}}>
                    <i className="bi bi-bar-chart-line" aria-hidden="true"></i>
                </div>
                <h5 className="mb-2">No insights available yet</h5>
                <p className="text-secondary mb-0">
                    There is not enough recent activity to generate analytics. Upload or process some files, then come back to this dashboard.
                </p>
            </div>
        )
    } else {
        if (activeView === 'ai-usage') {
            content = (
                <AiUsageCostView
                    data={data}
                    selectedWindow={aiDetailsWindow}
                    onWindowChange={setAiDetailsWindow}
                />
            )
        } else if (activeView === 'ai-quality') {
            content = (
                <AiQualityInsightsView
                    data={data}
                    selectedWindow={aiDetailsWindow}
                    onWindowChange={setAiDetailsWindow}
                />
            )
        } else if (activeView === 'rag-monitoring') {
            content = (
                <RagMonitoringView
                    data={data}
                    selectedWindow={aiDetailsWindow}
                    onWindowChange={setAiDetailsWindow}
                />
            )
        }
    }

    return (
        <div className="card shadow-sm border-0">
            <div className="card-body d-flex flex-column gap-4">
                <PageHeader
                    title="Insights"
                    description="Monitor pipeline execution and inspect AI behavior without leaving the admin area."
                    icon="activity"
                    actions={
                        <>
                            <div className="small text-secondary text-lg-end">Choose the dashboard you want to inspect</div>
                            <div className="d-flex flex-wrap gap-2 align-items-center">
                                <div className="btn-group shadow-sm" role="tablist" aria-label="Insights view switcher" style={{whiteSpace: 'nowrap'}}>
                                    <button
                                        type="button"
                                        className={`btn ${activeView === 'pipeline' ? 'btn-primary' : 'btn-outline-primary'} d-flex align-items-center`}
                                        onClick={() => setActiveView('pipeline')}
                                        style={{minWidth: 145}}
                                    >
                                        <i className="bi bi-diagram-3 me-2" aria-hidden="true"></i>
                                        <span className="text-nowrap">Pipeline</span>
                                    </button>
                                    <button
                                        type="button"
                                        className={`btn ${activeView === 'ai-usage' ? 'btn-primary' : 'btn-outline-primary'} d-flex align-items-center`}
                                        onClick={() => setActiveView('ai-usage')}
                                        style={{minWidth: 135}}
                                    >
                                        <i className="bi bi-cpu me-2" aria-hidden="true"></i>
                                        <span className="text-nowrap">AI Usage</span>
                                    </button>
                                    <button
                                        type="button"
                                        className={`btn ${activeView === 'ai-quality' ? 'btn-primary' : 'btn-outline-primary'} d-flex align-items-center`}
                                        onClick={() => setActiveView('ai-quality')}
                                        style={{minWidth: 135}}
                                    >
                                        <i className="bi bi-stars me-2" aria-hidden="true"></i>
                                        <span className="text-nowrap">AI Quality</span>
                                    </button>
                                    <button
                                        type="button"
                                        className={`btn ${activeView === 'rag-monitoring' ? 'btn-primary' : 'btn-outline-primary'} d-flex align-items-center`}
                                        onClick={() => setActiveView('rag-monitoring')}
                                        style={{minWidth: 135}}
                                    >
                                        <i className="bi bi-chat-square-text me-2" aria-hidden="true"></i>
                                        <span className="text-nowrap">RAG</span>
                                    </button>
                                    <button
                                        type="button"
                                        className={`btn ${activeView === 'system-status' ? 'btn-primary' : 'btn-outline-primary'} d-flex align-items-center`}
                                        onClick={() => setActiveView('system-status')}
                                        style={{minWidth: 130}}
                                    >
                                        <i className="bi bi-server me-2" aria-hidden="true"></i>
                                        <span className="text-nowrap">System Status</span>
                                    </button>
                                    <button
                                        type="button"
                                        className={`btn ${activeView === 'observability' ? 'btn-primary' : 'btn-outline-primary'} d-flex align-items-center`}
                                        onClick={() => setActiveView('observability')}
                                        style={{minWidth: 120}}
                                    >
                                        <i className="bi bi-eye me-2" aria-hidden="true"></i>
                                        <span className="text-nowrap">Observability</span>
                                    </button>
                                </div>
                            </div>
                        </>
                    }
                />

                <hr className="my-0"/>

                {content}
            </div>
        </div>
    )
}
