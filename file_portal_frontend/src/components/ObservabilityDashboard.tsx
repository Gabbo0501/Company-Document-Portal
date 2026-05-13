import React from 'react';
import { AlertCircle, Clock, List, Share2 } from 'lucide-react';

const ObservabilityDashboard: React.FC = () => {
    const BASE_EMBED = "http://localhost:3001/d-solo/observability-dashboard?orgId=1&refresh=5s&from=now-1h&to=now&theme=light";

    const CardWrapper = ({ title, icon: Icon, children, color, borderColor }: any) => (
        <div className="card shadow-sm mb-4" style={{
            borderRadius: '20px',
            overflow: 'hidden',
            border: `4px solid ${borderColor}`, // Spessore aumentato a 4px
            backgroundColor: '#fff',
            transition: 'transform 0.2s ease'
        }}>
            <div className="card-header border-0 pt-4 px-4 d-flex align-items-center justify-content-between" style={{ backgroundColor: 'transparent' }}>
                <div className="d-flex align-items-center">
                    <div className={`p-2 rounded-3 me-3 bg-${color}-subtle text-${color}`}>
                        <Icon size={22} />
                    </div>
                    <h5 className="fw-bold mb-0 text-dark" style={{ letterSpacing: '-0.5px' }}>{title}</h5>
                </div>
                <span className="badge rounded-pill bg-white text-muted fw-bold border px-3 py-2 shadow-sm" style={{ fontSize: '0.7rem' }}>
                    <span className="text-success me-1">●</span> LIVE
                </span>
            </div>
            <div className="card-body p-0">
                {children}
            </div>
        </div>
    );

    return (
        <div className="container-fluid py-4 px-4" style={{ backgroundColor: '#f0f2f5', minHeight: '100vh' }}>
            <div className="mb-4 ps-2">
                <h3 className="fw-bold text-dark mb-1">System Observability</h3>
                <p className="text-muted">Monitor performance, track errors and inspect distributed logs in real-time.</p>
            </div>

            <div className="row g-4">
                <div className="col-md-6">
                    <CardWrapper title="HTTP 5xx Errors" icon={AlertCircle} color="danger" borderColor="#f5c2c7">
                        <div style={{ height: '260px' }}>
                            <iframe
                                src={`${BASE_EMBED}&panelId=3`}
                                width="100%"
                                height="100%"
                                frameBorder="0"
                                title="Errors"
                            ></iframe>
                        </div>
                    </CardWrapper>
                </div>

                <div className="col-md-6">
                    <CardWrapper title="P95 Latency" icon={Clock} color="success" borderColor="#badbcc">
                        <div style={{ height: '260px' }}>
                            <iframe
                                src={`${BASE_EMBED}&panelId=4`}
                                width="100%"
                                height="100%"
                                frameBorder="0"
                                title="Latency"
                            ></iframe>
                        </div>
                    </CardWrapper>
                </div>

                <div className="col-12">
                    <CardWrapper title="Application Logs" icon={List} color="primary" borderColor="#b6d4fe">
                        <div style={{ height: '480px' }}>
                            <iframe
                                src={`${BASE_EMBED}&panelId=1`}
                                width="100%"
                                height="100%"
                                frameBorder="0"
                                title="Logs"
                            ></iframe>
                        </div>
                    </CardWrapper>
                </div>

                <div className="col-12">
                    <CardWrapper title="Distributed Tracing" icon={Share2} color="warning" borderColor="#ffecb5">
                        <div style={{ height: '480px' }}>
                            <iframe
                                src={`${BASE_EMBED}&panelId=2`}
                                width="100%"
                                height="100%"
                                frameBorder="0"
                                title="Traces"
                            ></iframe>
                        </div>
                    </CardWrapper>
                </div>
            </div>
        </div>
    );
};

export default ObservabilityDashboard;