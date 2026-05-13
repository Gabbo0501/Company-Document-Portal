import type { FileInfo } from '../API/types'
import { getExtensionFromMime } from '../utils/mime'

interface Props {
  file: FileInfo
  filename: string
  canEdit: boolean
  onChange: (newFilename: string) => void
  onSave: () => void
}

function getNameAndExtension(f: string): { name: string; ext: string } {
  const lastDot = f.lastIndexOf('.')
  if (lastDot <= 0) return { name: f, ext: '' }
  return { name: f.substring(0, lastDot), ext: f.substring(lastDot) }
}

export default function FileMetaPanel({ file, filename, canEdit, onChange, onSave }: Props): JSX.Element {
  const originalFile = file.latestFileName || ''
  const { name: currentName, ext: currentExt } = getNameAndExtension(filename)

  return (
    <div>
      <div className="row g-3 mb-3">
        <div className="col-12">
          <label className="form-label fw-semibold">
            <i className="bi bi-file-earmark-text me-2"></i>Filename
          </label>
          <div className="input-group">
            <input
              className="form-control"
              value={currentName}
              onChange={e => onChange(e.target.value + currentExt)}
              disabled={!canEdit}
              placeholder="Enter filename"
            />
            {currentExt && <span className="input-group-text bg-light">{currentExt}</span>}
          </div>
        </div>
        <div className="col-12 d-flex">
          {canEdit && (
            <button className="btn btn-primary w-100" onClick={onSave} disabled={filename === originalFile}>
              <i className="bi bi-pencil-square me-1"></i>Update name
            </button>
          )}
        </div>
      </div>

      <div className="row g-3">
        <div className="col-12">
          <label className="form-label fw-semibold text-secondary small">
            <i className="bi bi-file-earmark me-1"></i>Type
          </label>
          <div className="p-2 bg-light rounded border">
            {getExtensionFromMime(file.latestContentType, file.latestFileName)}
          </div>
        </div>
        <div className="col-12">
          <label className="form-label fw-semibold text-secondary small">
            <i className="bi bi-hdd me-1"></i>Size
          </label>
          <div className="p-2 bg-light rounded border">
            {file.latestSize ? `${(file.latestSize / 1024 / 1024).toFixed(2)} MB` : '-'}
          </div>
        </div>
        <div className="col-12">
          <label className="form-label fw-semibold text-secondary small">
            <i className="bi bi-building me-1"></i>Department
          </label>
          <div className="p-2 bg-light rounded border">{file.department || '-'}</div>
        </div>
        <div className="col-12">
          <label className="form-label fw-semibold text-secondary small">
            <i className="bi bi-calendar-plus me-1"></i>Created At
          </label>
          <div className="p-2 bg-light rounded border">
            {file.createdAt ? new Date(file.createdAt).toLocaleString() : '-'}
          </div>
        </div>
        <div className="col-12">
          <label className="form-label fw-semibold text-secondary small">
            <i className="bi bi-calendar-check me-1"></i>Updated At
          </label>
          <div className="p-2 bg-light rounded border">
            {file.updatedAt ? new Date(file.updatedAt).toLocaleString() : '-'}
          </div>
        </div>
      </div>
    </div>
  )
}
