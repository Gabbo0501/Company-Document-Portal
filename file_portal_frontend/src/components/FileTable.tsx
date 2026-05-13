import {useEffect, useMemo, useState} from 'react'
import {useLocation, Link} from 'react-router'
import {listFiles, deleteFile, getAiMetadata} from '../API/api'
import {FileInfo, FileListResponse, FileFilters, AiProcessingStatus} from '../API/types'
import {getExtensionFromMime, normalizeContentType} from '../utils/mime'
import {formatBytes} from '../utils/formatBytes'
import {handleFileDownload} from '../utils/fileDownload'
import AiStatusBadge from './AiStatusBadge'
import PageHeader from './PageHeader'
import ConfirmModal from './ConfirmModal'

interface FileTableProps {
    title?: string
    description?: string
    headerIcon?: string
    fetcher?: (filters: FileFilters) => Promise<FileListResponse>
    initialFilters?: FileFilters
    showShareActions?: boolean
    onRemoveShare?: (fileId: string) => Promise<void>
    showDepartmentFilter?: boolean
}

interface FiltersState extends FileFilters {
    filename: string
    contentType: string
    department: string
    organization: string
    sort: string
    page: number
    pageSize: number
}

export default function FileTable({
                                      title = 'My Files',
                                      description = 'Browse documents, refine your search, and open the files you need.',
                                      headerIcon = 'folder2-open',
                                      fetcher = listFiles,
                                      initialFilters = {},
                                      showShareActions = false,
                                      onRemoveShare,
                                      showDepartmentFilter = false
                                  }: FileTableProps): JSX.Element {
    const [data, setData] = useState<FileListResponse>({
        items: [],
        totalElements: 0,
        totalPages: 0,
        page: 0,
        pageSize: 10
    })
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState<string | null>(null)
    const [pendingDeleteFileId, setPendingDeleteFileId] = useState<string | null>(null)
    const [aiStatuses, setAiStatuses] = useState<Record<string, AiProcessingStatus>>({})
    const [filters, setFilters] = useState<FiltersState>({
        filename: '',
        contentType: '',
        department: '',
        organization: '',
        sort: 'created_at-desc',
        page: 0,
        pageSize: 10,
        ...initialFilters
    })

    const fetchData = async (): Promise<void> => {
        setLoading(true)
        setError(null)
        try {
            const res = await fetcher({
                filename: filters.filename || undefined,
                contentType: normalizeContentType(filters.contentType) || undefined,
                department: filters.department || undefined,
                organization: filters.organization || undefined,
                sort: filters.sort,
                page: filters.page,
                pageSize: filters.pageSize
            })
            setData(res)

            // Fetch AI statuses for all files in parallel
            if (res.items && res.items.length > 0) {
                const statusPromises = res.items.map(async (file) => {
                    try {
                        const metadata = await getAiMetadata(file.id)
                        return {id: file.id, status: metadata.status}
                    } catch {
                        return {id: file.id, status: 'PENDING' as AiProcessingStatus}
                    }
                })
                const results = await Promise.all(statusPromises)
                const statusMap: Record<string, AiProcessingStatus> = {}
                results.forEach(r => {
                    statusMap[r.id] = r.status
                })
                setAiStatuses(statusMap)
            }
        } catch (e) {
            setError((e as Error).message)
        } finally {
            setLoading(false)
        }
    }

  const applyFilters = async (): Promise<void> => {
    setLoading(true)
    setError(null)
    try {
      const res = await fetcher({
        filename: filters.filename || undefined,
        contentType: normalizeContentType(filters.contentType) || filters.contentType,
        department: filters.department || undefined,
        organization: filters.organization || undefined,
        sort: filters.sort,
        page: 0,
        pageSize: filters.pageSize
      })
      setData(res)
      setFilters(f => ({ ...f, page: 0 }))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setLoading(false)
    }
  }

    useEffect(() => {
        fetchData()
    }, [filters.page, filters.pageSize, filters.sort])

    const location = useLocation()
    useEffect(() => {
        fetchData()
    }, [location.pathname])

    const pages = useMemo(() => {
        const total = data?.totalElements ?? 0
        const ps = data?.pageSize ?? filters.pageSize
        const calc = ps ? Math.ceil(total / ps) : 1
        return Math.max(1, calc)
    }, [data, filters.pageSize])

    const onDownload = async (id: string): Promise<void> => {
        try {
            await handleFileDownload(id)
        } catch (e) {
            setError((e as Error).message || String(e))
        }
    }

    const onDelete = async (id: string): Promise<void> => {
        setPendingDeleteFileId(id)
    }

    const confirmDeleteFile = async (): Promise<void> => {
        if (!pendingDeleteFileId) return
        try {
            const baseId = String(pendingDeleteFileId).split(':')[0]
            await deleteFile(baseId)
            await fetchData()
            setPendingDeleteFileId(null)
        } catch (e) {
            setError((e as Error).message || String(e))
        }
    }

    return (
        <div className="vstack gap-3">
            <div className="card shadow-sm">
                <div className="card-body">
                    <PageHeader
                        title={title}
                        description={description}
                        icon={headerIcon}
                        actions={
                            <button className="btn btn-outline-primary" onClick={fetchData}>
                                <i className="bi bi-arrow-clockwise me-1"></i>Refresh
                            </button>
                        }
                    />
                    <hr className="my-4"/>
                    <div className="row g-3 align-items-end">
                        <div className={showDepartmentFilter ? "col-12 col-md-3" : "col-12 col-md-4"}>
                            <label className="form-label">Filename</label>
                            <input className="form-control" value={filters.filename}
                                   onChange={e => setFilters(f => ({...f, filename: e.target.value}))}/>
                        </div>
                        <div className={showDepartmentFilter ? "col-12 col-md-3" : "col-12 col-md-4"}>
                            <label className="form-label">Content-Type</label>
                            <input className="form-control" value={filters.contentType}
                                   onChange={e => setFilters(f => ({...f, contentType: e.target.value}))}/>
                        </div>
                        {showDepartmentFilter && (
                            <div className="col-12 col-md-2">
                                <label className="form-label">Department</label>
                                <input className="form-control" value={filters.department}
                                       onChange={e => setFilters(f => ({...f, department: e.target.value}))}/>
                            </div>
                        )}
                        <div className="col-6 col-md-2">
                            <label className="form-label">Sort</label>
                            <select className="form-select" value={filters.sort}
                                    onChange={e => setFilters(f => ({...f, sort: e.target.value}))}>
                                <option value="created_at-desc">Created desc</option>
                                <option value="created_at-asc">Created asc</option>
                                <option value="size-desc">Size desc</option>
                                <option value="size-asc">Size asc</option>
                            </select>
                        </div>
                        <div className="col-6 col-md-2">
                            <button className="btn btn-primary w-100" onClick={applyFilters}><i
                                className="bi bi-funnel me-1"></i>Filter
                            </button>
                        </div>

                        {error && <div className="alert alert-danger mt-3">{error}</div>}

                        <div className="table-responsive mt-3">
                            <table className="table table-hover align-middle">
                                <thead>
                                <tr>
                                    <th>Filename</th>
                                    <th>Content-Type</th>
                                    <th>Size</th>
                                    {showDepartmentFilter && <th>Department</th>}
                                    <th>AI</th>
                                    <th></th>
                                </tr>
                                </thead>
                                <tbody>
                                {loading ? (
                                    <tr>
                                        <td colSpan={showDepartmentFilter ? 6 : 5} className="text-center py-4">
                                            <div className="d-flex justify-content-center">
                                                <div className="spinner-border spinner-border-sm text-secondary"
                                                     role="status" aria-hidden="true">
                                                    <span className="visually-hidden">Loading...</span>
                                                </div>
                                            </div>
                                        </td>
                                    </tr>
                                ) : (data.items && data.items.length > 0) ? (
                                    data.items.map((f: FileInfo) => (
                                        <tr key={f.id}>
                                            <td className="text-dark">{f.latestFileName || '—'}</td>
                                            <td className="text-muted small">{getExtensionFromMime(f.latestContentType, f.latestFileName)}</td>
                                            <td><span
                                                className="badge bg-secondary">{formatBytes(f.latestSize as number)}</span>
                                            </td>
                                            {showDepartmentFilter &&
                                                <td className="text-muted small">{f.department || '—'}</td>}
                                            <td>
                                                {aiStatuses[f.id] ? (
                                                    <AiStatusBadge status={aiStatuses[f.id]}/>
                                                ) : (
                                                    <span className="badge bg-light text-muted">
                              <i className="bi bi-three-dots"></i>
                            </span>
                                                )}
                                            </td>
                                            <td className="text-end">
                                                <div className="d-flex gap-2 justify-content-end">
                                                    <Link to={`/ui/files/${String(f.id).split(':')[0]}`}
                                                          className="btn btn-sm btn-outline-secondary"><i
                                                        className="bi bi-eye me-1"></i>View Details</Link>
                                                    <button className="btn btn-sm btn-outline-secondary"
                                                            onClick={() => onDownload(f.id)}><i
                                                        className="bi bi-download me-1"></i>Download
                                                    </button>
                                                    {showShareActions ? (
                                                        onRemoveShare && (
                                                            <button className="btn btn-sm btn-outline-danger"
                                                                    onClick={async () => {
                                                                        await onRemoveShare(f.id)
                                                                        await fetchData()
                                                                    }}><i className="bi bi-x-circle me-1"></i>Remove
                                                            </button>
                                                        )
                                                    ) : (
                                                        title !== "Shared With Me" && (
                                                            <button className="btn btn-sm btn-outline-danger"
                                                                    onClick={() => onDelete(f.id)}>
                                                                <i className="bi bi-trash me-1"></i>Delete
                                                            </button>
                                                        )
                                                    )}
                                                </div>
                                            </td>
                                        </tr>
                                    ))
                                ) : (
                                    <tr>
                                        <td colSpan={showDepartmentFilter ? 6 : 5}
                                            className="text-center text-muted py-4">
                                            <div
                                                className="d-flex flex-column align-items-center justify-content-center">
                                                <i className="bi bi-folder-x" style={{fontSize: 36, opacity: 0.7}}></i>
                                                <div className="mt-2">No files found</div>
                                                <div className="small mt-1 text-muted">Try adjusting your filters or
                                                    upload a new file.
                                                </div>
                                            </div>
                                        </td>
                                    </tr>
                                )}
                                </tbody>
                            </table>
                        </div>

                        <div className="d-flex justify-content-between align-items-center mt-3">
                            <div className="input-group" style={{maxWidth: 260}}>
                                <span className="input-group-text">Per page</span>
                                <input type="number" className="form-control" value={filters.pageSize} min={1} max={200}
                                       onChange={e => setFilters(f => ({
                                           ...f,
                                           pageSize: Number(e.target.value),
                                           page: 0
                                       }))}/>
                            </div>
                            <div className="btn-group">
                                <button className="btn btn-outline-secondary" disabled={filters.page <= 0}
                                        onClick={() => setFilters(f => ({...f, page: f.page - 1}))}><i
                                    className="bi bi-chevron-left"></i></button>
                                <span
                                    className="btn btn-outline-secondary disabled">{(data.page ?? filters.page) + 1} / {pages}</span>
                                <button className="btn btn-outline-secondary"
                                        disabled={(data.page ?? filters.page) + 1 >= pages}
                                        onClick={() => setFilters(f => ({...f, page: f.page + 1}))}><i
                                    className="bi bi-chevron-right"></i></button>
                            </div>
                        </div>
                    </div>
                </div>
            </div>

            <ConfirmModal
                show={Boolean(pendingDeleteFileId)}
                title="Delete file"
                message="Are you sure you want to delete this file? This is a soft delete operation."
                confirmLabel="Delete"
                confirmVariant="danger"
                onCancel={() => setPendingDeleteFileId(null)}
                onConfirm={confirmDeleteFile}
            />
        </div>
    )
}

