import { useRef, useState, useEffect, DragEvent, ChangeEvent } from 'react'
import Uppy from '@uppy/core'
import Tus from '@uppy/tus'
import { getMimeType, getExtensionFromMime } from '../utils/mime'

interface TusUploaderProps {
    fileId?: string
    onComplete?: () => void
    // When uploading a new version, this should be the content-type of the existing file
    expectedContentType?: string
}

interface FileInfoState {
    name: string
    type: string
    size: number
}

type UploadPhase = 'idle' | 'ready' | 'uploading' | 'paused' | 'finalizing' | 'completed' | 'error'

export default function TusUploader({ fileId, onComplete, expectedContentType }: TusUploaderProps): JSX.Element {
    const inputRef = useRef<HTMLInputElement>(null)
    const [status, setStatus] = useState('')
    const [progress, setProgress] = useState(0)
    const [bytesUploaded, setBytesUploaded] = useState(0)
    const [bytesTotal, setBytesTotal] = useState(0)
    const [fileInfo, setFileInfo] = useState<FileInfoState | null>(null)
    const [phase, setPhase] = useState<UploadPhase>('idle')
    const uppyRef = useRef<Uppy | null>(null)

    useEffect(() => {
        // Helper to read CSRF token
        const readCsrf = (): string | null => {
            const m = document.cookie.match(/XSRF-TOKEN=([^;]+)/)
            return m ? decodeURIComponent(m[1]) : null
        }

        // Read CSRF token at initialization
        const csrf = readCsrf()

        // Initialize Uppy instance
        const uppy = new Uppy({
            autoProceed: false,
            restrictions: {
                maxNumberOfFiles: 1
            },
            // Ensure proper MIME type is set in file metadata for TUS upload
            onBeforeFileAdded: (currentFile) => {
                const mimeType = getMimeType(currentFile.data as File)

                // If uploading a new version, validate that content type matches
                if (expectedContentType && mimeType !== expectedContentType) {
                    const expectedExt = getExtensionFromMime(expectedContentType)
                    const actualExt = getExtensionFromMime(mimeType)
                    setTimeout(() => {
                        setStatus(`File type mismatch: expected .${expectedExt} file, but got .${actualExt}. Please select a file with the same type.`)
                        setPhase('error')
                    }, 0)
                    return false // reject file
                }

                return {
                    ...currentFile,
                    type: mimeType,
                    meta: {
                        ...currentFile.meta,
                        type: mimeType,
                        contentType: mimeType
                    }
                }
            }
        })

        // Configure Tus plugin - use static headers object
        uppy.use(Tus, {
            endpoint: fileId
                ? `/api/files/${fileId}/versions`
                : '/api/files/uploads',
            chunkSize: 5 * 1024 * 1024,
            withCredentials: true,
            headers: csrf ? { 'X-XSRF-TOKEN': csrf } : {},
            retryDelays: [0, 1000, 3000, 5000],
            removeFingerprintOnSuccess: true,
            uploadDataDuringCreation: false,
            overridePatchMethod: false
        })

        // Event listeners
        uppy.on('file-added', (file) => {
            setFileInfo({
                name: file.name ?? 'unknown',
                type: file.type || 'application/octet-stream',
                size: file.size ?? 0
            })
            setPhase('ready')
        })

        uppy.on('upload', () => {
            setPhase('uploading')
            setStatus('Starting upload…')
        })

        uppy.on('upload-progress', (file, progressData) => {
            const uploaded = progressData.bytesUploaded || 0
            const total = progressData.bytesTotal || 1
            const pct = Math.floor((uploaded / total) * 100)

            setBytesUploaded(uploaded)
            setBytesTotal(total)
            setProgress(pct)
            if (pct < 100) {
                setStatus(`Uploading… ${pct}%`)
                setPhase('uploading')
            } else {
                setStatus('Finalizing…')
                setPhase('finalizing')
            }
        })

        uppy.on('upload-success', () => {
            setStatus('Upload completed successfully')
            setPhase('completed')
            try {
                if (onComplete) onComplete()
            } catch (e) { /* ignore */ }
        })

        uppy.on('upload-error', (file, error) => {
            setStatus(`Error: ${error.message || String(error)}`)
            setPhase('error')
        })

        uppyRef.current = uppy

        return () => {
            uppy.cancelAll()
            uppyRef.current = null
        }
    }, [fileId, onComplete])

    const formatBytesLocal = (bytes: number | undefined): string => {
        if (bytes === undefined || bytes === null) return '--'
        const kb = 1024
        const mb = kb * 1024
        if (bytes >= mb) return `${(bytes / mb).toFixed(2)} MB`
        if (bytes >= kb) return `${(bytes / kb).toFixed(1)} KB`
        return `${bytes} B`
    }

    const onDrop = (e: DragEvent<HTMLDivElement>): void => {
        e.preventDefault()
        const f = e.dataTransfer.files?.[0]
        if (f && uppyRef.current) {
            try {
                // ensure only one file: remove any existing files before adding
                try {
                    const existing = uppyRef.current.getFiles() || []
                    existing.forEach(ex => { try { uppyRef.current?.removeFile(ex.id) } catch { /* ignore */ } })
                } catch { /* ignore */ }

                uppyRef.current.addFile({
                    name: f.name,
                    type: getMimeType(f),
                    data: f
                })
            } catch (err) {
                setStatus(`Error adding file: ${(err as Error).message}`)
                setPhase('error')
            }
        }
    }

    const onDragOver = (e: DragEvent<HTMLDivElement>): void => {
        e.preventDefault()
    }

    const pickFile = (e: ChangeEvent<HTMLInputElement>): void => {
        const f = e.target.files?.[0]
        if (f && uppyRef.current) {
            try {
                // ensure only one file: remove any existing files before adding
                try {
                    const existing = uppyRef.current.getFiles() || []
                    existing.forEach(ex => { try { uppyRef.current?.removeFile(ex.id) } catch { /* ignore */ } })
                } catch { /* ignore */ }

                uppyRef.current.addFile({
                    name: f.name,
                    type: getMimeType(f),
                    data: f
                })
            } catch (err) {
                setStatus(`Error adding file: ${(err as Error).message}`)
                setPhase('error')
            }
        }
    }

    const startUpload = (): void => {
        if (!uppyRef.current) return
        uppyRef.current.upload()
    }

    const pauseUpload = (): void => {
        if (!uppyRef.current) return
        uppyRef.current.pauseAll()
        setPhase('paused')
        setStatus(`Paused at ${progress}%`)
    }

    const resumeUpload = (): void => {
        if (!uppyRef.current) return
        uppyRef.current.resumeAll()
        setPhase('uploading')
        setStatus(`Resuming… ${progress}%`)
    }

    const deleteUploadHandler = (): void => {
        if (!uppyRef.current) return
        uppyRef.current.cancelAll()
        setPhase('idle')
        setProgress(0)
        setFileInfo(null)
        setStatus('Upload cancelled')
        try { if (inputRef.current) inputRef.current.value = '' } catch { /* ignore */ }
    }

    const handleInputClick = (): void => {
        // If previous upload completed, reset state to allow adding a new file
        if (phase === 'completed') {
            try { if (uppyRef.current) uppyRef.current.cancelAll() } catch (e) { /* ignore */ }
            try { if (inputRef.current) inputRef.current.value = '' } catch { /* ignore */ }
            setFileInfo(null)
            setProgress(0)
            setBytesUploaded(0)
            setBytesTotal(0)
            setPhase('idle')
            setStatus('')
        }
    }

    return (
        <div>
            <div
                className="border rounded-3 p-5 text-center bg-light"
                style={{ borderStyle: 'dashed' }}
                onDrop={onDrop}
                onDragOver={onDragOver}
            >
                <div className="vstack gap-2 align-items-center">
                    <i className="bi bi-cloud-arrow-up display-6 text-primary upload-icon"></i>
                    <div className="fw-semibold">Drop file here</div>
                    <div className="text-muted">or</div>
                    <div>
                        <input
                            type="file"
                            ref={inputRef}
                            onClick={handleInputClick}
                            onChange={pickFile}
                            className="form-control"
                            style={{ maxWidth: 320 }}
                            accept={expectedContentType || undefined}
                        />
                    </div>
                    {expectedContentType && (
                        <div className="text-muted small mt-2">
                            <i className="bi bi-info-circle me-1"></i>
                            Only .{getExtensionFromMime(expectedContentType)} files are allowed for this version update
                        </div>
                    )}
                    <div className="d-flex gap-2 justify-content-center mt-2">
                        {(phase === 'idle' || phase === 'ready') && (
                            <button className="btn btn-primary" onClick={startUpload} disabled={!fileInfo}>Start Upload</button>
                        )}
                        {phase === 'uploading' && <button className="btn btn-outline-secondary" type="button" onClick={pauseUpload}>Pause</button>}
                        {phase === 'paused' && (
                            <>
                                <button className="btn btn-success" type="button" onClick={resumeUpload}>Resume</button>
                                <button className="btn btn-danger" type="button" onClick={deleteUploadHandler}>Delete</button>
                            </>
                        )}
                    </div>
                </div>
            </div>

            {fileInfo && (
                <div className="mt-4">
                    <h6>Selected file</h6>
                    <ul className="list-group">
                        <li className="list-group-item d-flex justify-content-between"><span>Name</span><span className="fw-semibold">{fileInfo.name}</span></li>
                        <li className="list-group-item d-flex justify-content-between"><span>Type</span><span className="fw-semibold">{getExtensionFromMime(fileInfo.type, fileInfo.name)}</span></li>
                        <li className="list-group-item d-flex justify-content-between"><span>Size</span><span className="fw-semibold">{formatBytesLocal(fileInfo.size)}</span></li>
                    </ul>
                </div>
            )}

            <div className="mt-4">
                {(() => {
                    const barClass =
                        'progress-bar' +
                        (phase === 'uploading' || phase === 'finalizing' ? ' progress-bar-striped progress-bar-animated' : '') +
                        (phase === 'completed' ? ' bg-success' : '')

                    const barStyle: React.CSSProperties = {
                        width: `${progress}%`,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        backgroundColor: phase === 'completed' ? undefined : 'var(--accent-dark)'
                    }

                    return (
                        <>
                            <div className="progress" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={progress} style={{ height: 28 }}>
                                <div className={barClass} style={barStyle}>
                                    <div style={{ fontWeight: 600 }}>
                                        {formatBytesLocal(bytesUploaded)} / {formatBytesLocal(bytesTotal)} ({progress}%)
                                    </div>
                                </div>
                            </div>

                            {(phase === 'uploading' || phase === 'finalizing' || phase === 'ready') && status && (
                                <div className="text-muted text-center small mt-2">{status}</div>
                            )}

                            {phase === 'completed' && (
                                <div className="text-success text-center small mt-2">{status}</div>
                            )}

                            {phase === 'error' && status && <div className="alert alert-danger mt-3 mb-0" role="alert">{status}</div>}
                        </>
                    )
                })()}
            </div>
        </div>
    )
}