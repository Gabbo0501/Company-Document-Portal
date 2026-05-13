import { useEffect, useState } from 'react'
import { getAiMetadata, reprocessAiAnalysis, validateAiAnalysis } from '../API/api'
import type { AiMetadata } from '../API/types'
import { getAiStatusInfo, getSensitivityInfo } from '../utils/ai'
import { useAuth } from '../auth/AuthContext'

interface AiMetadataPanelProps {
  fileId: string
  ownerId: string
  refreshKey?: number
  canManageAi?: boolean
}

export default function AiMetadataPanel({ fileId, ownerId, refreshKey, canManageAi: canManageAiOverride }: AiMetadataPanelProps): JSX.Element {
  const [metadata, setMetadata] = useState<AiMetadata | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [validationFeedback, setValidationFeedback] = useState('')
  const [reprocessFeedback, setReprocessFeedback] = useState('')
  const [validating, setValidating] = useState(false)
  const [reprocessing, setReprocessing] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [actionSuccess, setActionSuccess] = useState<string | null>(null)
  const [actionWarning, setActionWarning] = useState<string | null>(null)
  
  const { user } = useAuth()
  const isOwner = user?.id === ownerId
  const isAdmin = user?.role?.toLowerCase() === 'admin'
  const canManageAi = canManageAiOverride ?? (isOwner || isAdmin)

  useEffect(() => {
    let mounted = true
    async function fetchMetadata() {
      try {
        setLoading(true)
        const data = await getAiMetadata(fileId)
        if (mounted) {
          setMetadata(data)
          setError(null)
        }
      } catch (e) {
        if (mounted) {
          setError((e as Error).message || 'Failed to load AI metadata')
          setMetadata(null)
        }
      } finally {
        if (mounted) setLoading(false)
      }
    }
    fetchMetadata()
    setActionSuccess(null)
    setActionWarning(null)
    return () => { mounted = false }
  }, [fileId, refreshKey])

  const handleValidate = async (accepted: boolean) => {
    setValidating(true)
    setActionError(null)
    setActionSuccess(null)
    setActionWarning(null)
    try {
      const trimmedFeedback = validationFeedback.trim()
      const updated = await validateAiAnalysis(fileId, {
        accepted,
        feedback: trimmedFeedback || undefined,
      })
      setMetadata(updated)
      setValidationFeedback('')
      if (accepted) {
        setActionSuccess('Review completed. This AI result is approved and no further action is required.')
      } else {
        setActionWarning('This AI result was rejected. Start a reprocess to generate a new result for a new review cycle.')
      }
    } catch (e) {
      setActionError((e as Error).message || 'Failed to validate AI metadata')
    } finally {
      setValidating(false)
    }
  }

  const handleReprocess = async () => {
    setReprocessing(true)
    setActionError(null)
    setActionWarning(null)
    try {
      const trimmedFeedback = reprocessFeedback.trim()
      const updated = await reprocessAiAnalysis(fileId, {
        feedback: trimmedFeedback || undefined,
      })
      setMetadata(updated)
      setReprocessFeedback('')
    } catch (e) {
      setActionError((e as Error).message || 'Failed to reprocess AI metadata')
    } finally {
      setReprocessing(false)
    }
  }

  // The server performs visibility filtering. Here we simply
  // render detailed content if the server returned it.
  const showContent = Boolean(metadata?.summary || (metadata?.tags && metadata.tags.length > 0))

  if (loading) {
    return (
      <div className="p-3">
        <div className="d-flex justify-content-center">
          <div className="spinner-border spinner-border-sm text-secondary" role="status">
            <span className="visually-hidden">Loading...</span>
          </div>
        </div>
      </div>
    )
  }

  if (error) {
    return (
      <div className="p-3">
        <div className="alert alert-warning mb-0">
          <i className="bi bi-exclamation-triangle me-2"></i>
          AI metadata unavailable
        </div>
      </div>
    )
  }

  if (!metadata) {
    return (
      <div className="p-3 text-muted">
        <i className="bi bi-robot me-2"></i>
        No AI analysis available
      </div>
    )
  }

  const statusInfo = getAiStatusInfo(metadata.status)
  const sensitivityInfo = getSensitivityInfo(metadata.sensitivity)
  const isBusy = validating || reprocessing
  const hasValidationDecision = metadata.validationAccepted !== null && metadata.validationAccepted !== undefined
  const reviewAccepted = metadata.validationAccepted === true
  const reviewRejected = metadata.validationAccepted === false
  const canValidate = canManageAi && metadata.status === 'COMPLETED' && !hasValidationDecision
  const canReprocessFailed = canManageAi && metadata.status === 'FAILED'
  const canReprocessRejected = canManageAi && metadata.status === 'COMPLETED' && reviewRejected

  return (
    <div className="p-3">
      {/* Status Badge */}
      <div className="mb-3 justify-content-center d-flex">
        <span className={`badge bg-${statusInfo.color} text-white px-3 py-2`}>
          <i className={`bi text-white bi-${statusInfo.icon} me-1`}></i>
          {statusInfo.label}
        </span>
      </div>

      {/* Status-specific content */}
      {metadata.status === 'PENDING' && (
        <div className="alert alert-warning mb-0">
          <i className="bi bi-hourglass-split me-2"></i>
          AI analysis is queued and will be processed soon.
        </div>
      )}

      {metadata.status === 'PROCESSING' && (
        <div className="alert alert-info mb-0">
          <div className="d-flex justify-content-center">
            <div className="spinner-border spinner-border-sm text-secondary" role="status">
              <span className="visually-hidden">Loading...</span>
            </div>
          </div>
        </div>
      )}

      {metadata.status === 'FAILED' && (
        <div className="alert alert-danger mb-0">
          <div className="d-flex justify-content-between align-items-start">
            <div>
              <i className="bi bi-x-circle me-2"></i>
              <strong>Analysis failed:</strong> {metadata.errorMessage || 'Unknown error'}
            </div>
            {canReprocessFailed && (
              <button
                className="btn btn-outline-danger btn-sm ms-2"
                onClick={handleReprocess}
                disabled={isBusy}
                title="Reprocess AI metadata"
              >
                {reprocessing ? (
                  <>
                    <span className="spinner-border spinner-border-sm text-secondary" role="status" aria-hidden="true"></span>
                    <span className="visually-hidden">Reprocessing...</span>
                  </>
                ) : (
                  <>
                    <i className="bi bi-arrow-clockwise me-1"></i>
                    Reprocess
                  </>
                )}
              </button>
            )}
          </div>
        </div>
      )}

      {metadata.status === 'UNSUPPORTED' && (
        <div className="alert alert-secondary mb-0">
          <i className="bi bi-slash-circle me-2"></i>
          {metadata.errorMessage || 'This file type is not supported for AI analysis.'}
        </div>
      )}

      {metadata.status === 'COMPLETED' && (
        <>
          {/* Sensitivity Badge */}
          <div className="mb-4">
            <label className="form-label fw-bold text-secondary mb-2">
              <i className="bi bi-shield-check me-2"></i>
              Sensitivity Classification
            </label>
            <div>
              <span className={`badge bg-${sensitivityInfo.color} px-3 py-2 fs-6`}>
                <i className={`bi bi-${sensitivityInfo.icon} me-1`}></i>
                {sensitivityInfo.label}
              </span>
            </div>
          </div>

          {/* Summary */}
          {showContent ? (
            <>
              {metadata.summary && (
                <div className="mb-4">
                  <label className="form-label fw-bold text-secondary mb-2">
                    <i className="bi bi-file-text me-2"></i>
                    Summary
                  </label>
                  <div className="p-3 bg-light rounded border border-secondary-subtle">
                    <p className="mb-0 text-dark">{metadata.summary}</p>
                  </div>
                </div>
              )}

              {/* Tags */}
              {metadata.tags && metadata.tags.length > 0 && (
                <div className="mb-4">
                  <label className="form-label fw-bold text-secondary mb-2">
                    <i className="bi bi-tags-fill me-2"></i>
                    Keywords
                  </label>
                  <div className="d-flex flex-wrap gap-2">
                    {metadata.tags.map((tag: string, idx: number) => (
                      <span key={idx} className="badge badge-primary px-3 py-2">
                        #{tag.toLowerCase()}
                      </span>
                    ))}
                  </div>
                </div>
              )}
            </>
          ) : (
            <div className="alert alert-warning mb-3">
              <i className="bi bi-eye-slash me-2"></i>
              <strong>Restricted content:</strong> You don't have permission to view the detailed analysis for this sensitivity level.
            </div>
          )}

          {/* Processed timestamp */}
          {metadata.processedAt && (
            <div className="text-muted small border-top pt-3">
              <i className="bi bi-clock-history me-2"></i>
              Analyzed: {new Date(metadata.processedAt).toLocaleString()}
            </div>
          )}
        </>
      )}

      {metadata.validationAccepted !== null && metadata.validationAccepted !== undefined && (
        <div className="mt-3 alert alert-light border mb-0">
          <div className="fw-semibold mb-1">
            <i className="bi bi-clipboard-check me-2"></i>
            Latest review decision:{' '}
            {metadata.validationAccepted ? (
              <span className="text-success">Approved</span>
            ) : (
              <span className="text-danger">Rejected</span>
            )}
          </div>
          {metadata.validationFeedback && (
            <div className="small mb-1">Feedback: {metadata.validationFeedback}</div>
          )}
          {(metadata.validatedAt || metadata.validatedBy) && (
            <div className="small text-muted">
              {metadata.validatedAt ? `On ${new Date(metadata.validatedAt).toLocaleString()}` : ''}
              {metadata.validatedBy ? ` by ${metadata.validatedBy}` : ''}
            </div>
          )}
        </div>
      )}

      {canValidate && (
        <div className="mt-3 border rounded p-3 bg-light">
          <div className="fw-semibold mb-2">Manual AI Metadata Review</div>
          <label htmlFor={`validation-feedback-${fileId}`} className="form-label small text-muted mb-1">
            Optional feedback
          </label>
          <textarea
            id={`validation-feedback-${fileId}`}
            className="form-control form-control-sm"
            rows={3}
            placeholder="If you reject, explain what is wrong to help the next run..."
            value={validationFeedback}
            onChange={(e) => setValidationFeedback(e.target.value)}
            disabled={isBusy}
          />
          <div className="d-flex gap-2 mt-2">
            <button className="btn btn-success btn-sm" onClick={() => handleValidate(true)} disabled={isBusy}>
              {validating ? 'Submitting...' : 'Accept and close review'}
            </button>
            <button className="btn btn-outline-danger btn-sm" onClick={() => handleValidate(false)} disabled={isBusy}>
              {validating ? 'Submitting...' : 'Reject metadata'}
            </button>
          </div>
        </div>
      )}

      {canReprocessRejected && (
        <div className="mt-3 border rounded p-3">
          <div className="fw-semibold mb-2">Reprocess AI</div>
          <label htmlFor={`reprocess-feedback-${fileId}`} className="form-label small text-muted mb-1">
            Optional guidance for the next run
          </label>
          <textarea
            id={`reprocess-feedback-${fileId}`}
            className="form-control form-control-sm"
            rows={3}
            placeholder="Example: improve the summary and add more specific tags"
            value={reprocessFeedback}
            onChange={(e) => setReprocessFeedback(e.target.value)}
            disabled={isBusy}
          />
          <div className="mt-2">
            <button className="btn btn-outline-primary btn-sm" onClick={handleReprocess} disabled={isBusy}>
              {reprocessing ? 'Starting...' : 'Start reprocess'}
            </button>
          </div>
        </div>
      )}

      {actionError && (
        <div className="alert alert-danger mt-3 mb-0 py-2">
          <i className="bi bi-exclamation-triangle me-2"></i>
          {actionError}
        </div>
      )}

      {actionSuccess && (
        <div className="alert alert-success mt-3 mb-0 py-2">
          <i className="bi bi-check-circle me-2"></i>
          {actionSuccess}
        </div>
      )}

      {actionWarning && (
        <div className="alert alert-warning mt-3 mb-0 py-2">
          <i className="bi bi-exclamation-circle me-2"></i>
          {actionWarning}
        </div>
      )}
    </div>
  )
}
