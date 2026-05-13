import { useEffect, useState } from 'react'
import { useParams, useNavigate } from 'react-router'
import { getFile, patchFile, listSharesForFile, deleteFile, getFileProcessingEvents } from '../API/api'
import type { FileInfo, FileShare, ProcessingEvent } from '../API/types'
import { ApiError } from '../API/types'
import { useAuth } from '../auth/AuthContext'
import NotFoundPage from './NotFoundPage'
import { handleFileDownload } from '../utils/fileDownload'
import AiMetadataPanel from '../components/AiMetadataPanel'
import AiQaContent from '../components/AiQaContent'
import FileMetaPanel from '../components/FileMetaPanel'
import FilePreviewPanel from '../components/FilePreviewPanel'
import ProcessingEventsTable from '../components/ProcessingEventsTable'
import SharesContent from '../components/SharesContent'
import TusUploader from '../components/TusUploader'
import PageHeader from '../components/PageHeader'
import Timeline from '../components/Timeline'
import ConfirmModal from '../components/ConfirmModal'

export default function FileDetailPage(): JSX.Element {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const { user, isAdmin, isManager } = useAuth()
  const baseId = id ? String(id).split(':')[0] : ''
  const canViewProcessingEvents = isAdmin()

  const [file, setFile] = useState<FileInfo | null>(null)
  const [notFound, setNotFound] = useState(false)
  const [shares, setShares] = useState<FileShare[]>([])
  const [aiRefreshKey, setAiRefreshKey] = useState(0)
  const [previewRefreshKey, setPreviewRefreshKey] = useState(0)
  const [actionStatus, setActionStatus] = useState('')
  const [actionStatusType, setActionStatusType] = useState('')
  const [meta, setMeta] = useState({ filename: '' })
  const [mySharePermission, setMySharePermission] = useState<string | null>(null)
  const [processingEvents, setProcessingEvents] = useState<ProcessingEvent[]>([])
  const [processingEventsLoading, setProcessingEventsLoading] = useState(false)
  const [processingEventsError, setProcessingEventsError] = useState('')
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false)


  const canEdit = !!user && (
    isAdmin() ||
    (file && file.ownerId === user.id) ||
    (isManager() && file && user.department && user.organization && file.department === user.department && file.organization === user.organization) ||
    mySharePermission === 'WRITE'
  )

  const canManageShares = !!user && (
    isAdmin() ||
    (file && file.ownerId === user.id) ||
    (isManager() && file && user.department && user.organization && file.department === user.department && file.organization === user.organization)
  )

  const load = async (): Promise<void> => {
    try {
      const f = await getFile(baseId)
      setFile(f)
      setMeta({ filename: f.latestFileName || '' })

      if (user && f.ownerId !== user.id) {
        try {
          const allShares = await listSharesForFile(baseId)
          const myShare = allShares.find(s => s.sharedWith.id === user.id)
          setMySharePermission(myShare?.permission || null)
        } catch {
          setMySharePermission(null)
        }
      } else {
        setMySharePermission(null)
      }

      const canManageNow = !!user && (
        isAdmin() ||
        f.ownerId === user.id ||
        (isManager() && user.department && user.organization && f.department === user.department && f.organization === user.organization)
      )
      if (canManageNow) {
        const s = await listSharesForFile(baseId)
        setShares(s)
      }

      setAiRefreshKey(k => k + 1)
      setPreviewRefreshKey(k => k + 1)
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) {
        setNotFound(true)
        return
      }
      setActionStatus((e as Error)?.message || String(e))
      setActionStatusType('danger')
    }
  }

  useEffect(() => { load() }, [baseId])

  useEffect(() => {
    if (!canViewProcessingEvents || !baseId) {
      setProcessingEvents([])
      setProcessingEventsError('')
      setProcessingEventsLoading(false)
      return
    }

    let cancelled = false

    const loadProcessingEvents = async (): Promise<void> => {
      setProcessingEventsLoading(true)
      setProcessingEventsError('')

      try {
        const events = await getFileProcessingEvents(baseId)
        if (!cancelled) setProcessingEvents(events)
      } catch (e) {
        if (!cancelled) setProcessingEventsError((e as Error)?.message || 'Failed to load processing events.')
      } finally {
        if (!cancelled) setProcessingEventsLoading(false)
      }
    }

    void loadProcessingEvents()

    return () => {
      cancelled = true
    }
  }, [baseId, canViewProcessingEvents])

  const saveMeta = async (): Promise<void> => {
    if (!canEdit) return
    try {
      await patchFile(baseId, { filename: meta.filename })
      await load()
      setActionStatus('Metadata updated')
      setActionStatusType('success')
    } catch (e) {
      if (e instanceof ApiError) {
        const body = e.body as Record<string, unknown> | null
        const detail = body && (body.message || body.error) ? String(body.message || body.error) : (body ? JSON.stringify(body) : e.message)
        setActionStatus(detail || e.message)
      } else {
        setActionStatus((e as Error)?.message || String(e))
      }
      setActionStatusType('danger')
    }
  }

  const onDownload = async (): Promise<void> => {
    try {
      await handleFileDownload(baseId)
    } catch (e) {
      setActionStatus((e as Error)?.message || String(e))
      setActionStatusType('danger')
    }
  }

  const onDelete = async (): Promise<void> => {
    if (!canManageShares) return
    setShowDeleteConfirm(true)
  }

  const confirmDelete = async (): Promise<void> => {
    try {
      await deleteFile(baseId)
      navigate('/ui/')
    } catch (e) {
      setActionStatus(`Delete failed: ${(e as Error)?.message || String(e)}`)
      setActionStatusType('danger')
    } finally {
      setShowDeleteConfirm(false)
    }
  }

  const handleUploadComplete = async (): Promise<void> => {
    await load()
  }



  if (notFound) return <NotFoundPage />
  if (!file) {
    return (
      <div className="d-flex justify-content-center py-5">
        <div className="spinner-border spinner-border-sm text-secondary" role="status" aria-hidden="true">
          <span className="visually-hidden">Loading...</span>
        </div>
      </div>
    )
  }

  return (
    <div className="vstack gap-3">
      <div className="card shadow-sm">
        <div className="card-body">

          {/* Header */}
          <PageHeader
            title="File Details"
            description="Inspect metadata, preview the latest version, review AI output, and manage related actions."
            icon="file-earmark-text"
            actions={
              <div className="d-flex gap-2">
                <button className="btn btn-outline-secondary" onClick={onDownload}>
                  <i className="bi bi-download me-1"></i>Download
                </button>
                {canManageShares ? (
                  <button className="btn btn-outline-danger" onClick={onDelete}>
                    <i className="bi bi-trash me-1"></i>Delete
                  </button>
                ) : null}
              </div>
            }
          />
          <hr className="my-4" />

          {/* Meta + Preview */}
          <div className="row g-4 mb-5">
            <div className="col-12 col-lg-6">
              <FileMetaPanel
                file={file}
                filename={meta.filename}
                canEdit={canEdit}
                onChange={v => setMeta({ filename: v })}
                onSave={saveMeta}
              />
            </div>
            <div className="col-12 col-lg-6">
              <FilePreviewPanel
                fileId={baseId}
                contentType={file.latestContentType}
                filename={file.latestFileName}
                refreshKey={previewRefreshKey}
              />
            </div>
          </div>

          {actionStatus && (
            <div className={`mt-2 alert ${actionStatusType === 'danger' ? 'alert-danger' : actionStatusType === 'success' ? 'alert-success' : 'alert-info'}`} role="alert">
              {actionStatus}
            </div>
          )}

          {/* Upload new version */}
          {canEdit && (
            <div className="accordion mt-3" id="versionUploadAccordion">
              <div className="accordion-item">
                <h2 className="accordion-header">
                  <button className="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#collapseVersionUpload" aria-expanded="false" aria-controls="collapseVersionUpload">
                    <i className="bi bi-cloud-arrow-up me-2"></i>Upload a new version
                  </button>
                </h2>
                <div id="collapseVersionUpload" className="accordion-collapse collapse">
                  <div className="accordion-body">
                    <TusUploader
                      fileId={baseId}
                      onComplete={handleUploadComplete}
                      expectedContentType={file.latestContentType}
                    />
                  </div>
                </div>
              </div>
            </div>
          )}

          {/* AI Analysis */}
          <div className="accordion mt-3" id="aiAnalysisAccordion">
            <div className="accordion-item">
              <h2 className="accordion-header">
                <button className="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#collapseAiAnalysis" aria-expanded="false" aria-controls="collapseAiAnalysis">
                  <i className="bi bi-robot me-2"></i>AI Analysis
                </button>
              </h2>
              <div id="collapseAiAnalysis" className="accordion-collapse collapse">
                <div className="accordion-body">
                  <div className="d-flex justify-content-end mb-2">
                    <button className="btn btn-sm btn-outline-secondary" type="button" onClick={() => setAiRefreshKey(k => k + 1)}>
                      <i className="bi bi-arrow-clockwise me-1"></i>Refresh AI
                    </button>
                  </div>
                  <AiMetadataPanel fileId={baseId} ownerId={file.ownerId} refreshKey={aiRefreshKey} canManageAi={canEdit} />
                </div>
              </div>
            </div>
          </div>

          {/* AI Q&A */}
          <div className="accordion mt-3" id="aiQaAccordion">
            <div className="accordion-item">
              <h2 className="accordion-header">
                <button className="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#collapseAiQa" aria-expanded="false" aria-controls="collapseAiQa">
                  <i className="bi bi-chat-left-text me-2"></i>Ask AI about this document
                </button>
              </h2>
              <div id="collapseAiQa" className="accordion-collapse collapse">
                <div className="accordion-body">
                  <AiQaContent fileId={baseId} />
                </div>
              </div>
            </div>
          </div>

          {/* Shares */}
          {canManageShares && (
            <div className="accordion mt-3" id="sharesAccordion">
              <div className="accordion-item">
                <h2 className="accordion-header">
                  <button className="accordion-button collapsed" type="button" data-bs-toggle="collapse" data-bs-target="#collapseShares" aria-expanded="false" aria-controls="collapseShares">
                    <i className="bi bi-people me-2"></i>Shares
                  </button>
                </h2>
                <div id="collapseShares" className="accordion-collapse collapse">
                  <div className="accordion-body">
                    <SharesContent
                      fileId={baseId}
                      ownerId={file.ownerId}
                      currentUserId={user!.id}
                      shares={shares}
                      onSharesChanged={load}
                    />
                  </div>
                </div>
              </div>
            </div>
          )}

            {/*DOCUMENT TIMELINE*/}
            <div className="accordion mt-3" id="timelineAccordion">
                <div className="accordion-item">
                    <h2 className="accordion-header">
                        <button
                            className="accordion-button collapsed"
                            type="button"
                            data-bs-toggle="collapse"
                            data-bs-target="#collapseTimeline"
                            aria-expanded="false"
                            aria-controls="collapseTimeline"
                        >
                            <i className="bi bi-clock-history me-2"></i>Document Timeline
                        </button>
                    </h2>
                    <div id="collapseTimeline" className="accordion-collapse collapse">
                        <div className="accordion-body">
                            <Timeline
                                fileId={baseId}
                                isAdmin={isAdmin()}
                            />
                        </div>
                    </div>
                </div>
            </div>
          {canViewProcessingEvents && (
            <div className="accordion mt-3" id="processingEventsAccordion">
              <div className="accordion-item">
                <h2 className="accordion-header">
                  <button
                    className="accordion-button collapsed"
                    type="button"
                    data-bs-toggle="collapse"
                    data-bs-target="#collapseProcessingEvents"
                    aria-expanded="false"
                    aria-controls="collapseProcessingEvents"
                  >
                    <i className="bi bi-activity me-2"></i>Pipeline events
                  </button>
                </h2>
                <div id="collapseProcessingEvents" className="accordion-collapse collapse">
                  <div className="accordion-body d-flex flex-column gap-3">
                    {processingEventsLoading ? (
                      <div className="d-flex justify-content-center py-2">
                        <div className="spinner-border spinner-border-sm text-secondary" role="status" aria-hidden="true">
                          <span className="visually-hidden">Loading...</span>
                        </div>
                      </div>
                    ) : processingEventsError ? (
                      <div className="alert alert-danger mb-0" role="alert">{processingEventsError}</div>
                    ) : (
                      <ProcessingEventsTable
                        events={processingEvents}
                        emptyMessage="No processing events match the selected filter."
                      />
                    )}
                  </div>
                </div>
              </div>
            </div>
          )}

        </div>
      </div>

      <ConfirmModal
        show={showDeleteConfirm}
        title="Delete file"
        message="Are you sure you want to delete this file? This is a soft delete operation."
        confirmLabel="Delete"
        confirmVariant="danger"
        onCancel={() => setShowDeleteConfirm(false)}
        onConfirm={confirmDelete}
      />
    </div>
  )
}
