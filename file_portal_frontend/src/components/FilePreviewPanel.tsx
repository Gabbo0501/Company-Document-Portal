import { useEffect, useState } from 'react'

const PREVIEWABLE_MIME_TYPES = [
  'text/plain', 'text/html', 'text/css', 'text/javascript', 'text/xml', 'text/csv',
  'text/markdown', 'text/yaml', 'text/x-yaml', 'application/json', 'application/xml',
  'application/javascript', 'application/x-javascript', 'application/typescript',
  'application/x-typescript', 'text/x-java', 'text/x-java-source', 'text/x-kotlin',
  'text/x-python', 'text/x-c', 'text/x-c++', 'text/x-csharp', 'text/x-go', 'text/x-rust',
  'text/x-ruby', 'text/x-php', 'text/x-shellscript', 'text/x-sh', 'text/x-sql',
  'text/x-scala', 'text/x-swift', 'text/x-perl', 'text/x-lua', 'text/x-r',
  'text/jsx', 'text/tsx', 'application/x-httpd-php', 'text/x-sass', 'text/x-scss',
  'text/x-less', 'application/x-yaml', 'application/toml', 'application/x-toml',
  'text/x-properties', 'text/x-ini', 'text/x-rst', 'text/x-tex', 'text/x-latex',
  'application/x-tex',
]

const IMAGE_EXTENSIONS = new Set(['jpg', 'jpeg', 'png', 'gif', 'bmp', 'webp', 'svg', 'ico'])
const VIDEO_EXTENSIONS = new Set(['mp4', 'avi', 'mkv', 'webm', 'mov', 'flv', 'wmv', 'm4v', 'ogv'])
const AUDIO_EXTENSIONS = new Set(['mp3', 'wav', 'ogg', 'flac', 'aac', 'm4a', 'wma', 'opus'])
const PDF_EXTENSIONS = new Set(['pdf'])
const DOCX_EXTENSIONS = new Set(['docx', 'doc'])

const TEXT_EXTENSIONS = new Set([
  'java', 'kt', 'kts', 'py', 'js', 'ts', 'jsx', 'tsx', 'c', 'cpp', 'cc', 'h', 'hpp',
  'cs', 'go', 'rs', 'rb', 'php', 'sh', 'bash', 'zsh', 'sql', 'scala', 'swift',
  'pl', 'pm', 'lua', 'r', 'groovy', 'gradle', 'html', 'htm', 'css', 'scss', 'sass',
  'less', 'vue', 'svelte', 'json', 'xml', 'yaml', 'yml', 'toml', 'ini', 'cfg', 'conf',
  'properties', 'env', 'txt', 'md', 'markdown', 'rst', 'tex', 'adoc', 'asciidoc',
  'csv', 'log', 'gitignore', 'dockerignore', 'editorconfig', 'makefile', 'cmake', 'dockerfile',
])

interface Props {
  fileId: string
  contentType?: string
  filename?: string
  refreshKey?: number
}

type PreviewType = 'text' | 'image' | 'video' | 'audio' | 'pdf' | 'docx' | 'none'

export default function FilePreviewPanel({ fileId, contentType = '', filename = '', refreshKey = 0 }: Props): JSX.Element {
  const [preview, setPreview] = useState<string | null>(null)
  const [previewType, setPreviewType] = useState<PreviewType>('none')
  const [loading, setLoading] = useState(false)
  const [pdfBlobUrl, setPdfBlobUrl] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    const cacheBuster = `v=${refreshKey}`

    const load = async (): Promise<void> => {
      setLoading(true)
      setPreview(null)
      setPreviewType('none')
      if (pdfBlobUrl) {
        URL.revokeObjectURL(pdfBlobUrl)
        setPdfBlobUrl(null)
      }

      try {
        const ext = filename.includes('.') ? filename.split('.').pop()?.toLowerCase() || '' : ''

        // Check image types
        if (contentType.startsWith('image/') || IMAGE_EXTENSIONS.has(ext)) {
          if (!cancelled) {
            setPreviewType('image')
            setPreview(null)
          }
          return
        }

        // Check PDF - fetch as blob to bypass Content-Disposition header
        if (contentType === 'application/pdf' || PDF_EXTENSIONS.has(ext)) {
          const response = await fetch(`/api/files/${fileId}/download?${cacheBuster}`)
          const blob = await response.blob()
          const url = URL.createObjectURL(blob)
          if (!cancelled) {
            setPdfBlobUrl(url)
            setPreviewType('pdf')
          }
          return
        }

        // Check video types
        if (contentType.startsWith('video/') || VIDEO_EXTENSIONS.has(ext)) {
          if (!cancelled) {
            setPreviewType('video')
            setPreview(null)
          }
          return
        }

        // Check audio types
        if (contentType.startsWith('audio/') || AUDIO_EXTENSIONS.has(ext)) {
          if (!cancelled) {
            setPreviewType('audio')
            setPreview(null)
          }
          return
        }

        if(contentType === 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' || contentType === 'application/msword' || DOCX_EXTENSIONS.has(ext)) {
          const response = await fetch(`/api/files/${fileId}/download?${cacheBuster}`)
          const arrayBuffer = await response.arrayBuffer()
          const mammoth = await import('mammoth')
          const result = await mammoth.convertToHtml({ arrayBuffer })

          if(!cancelled) {
            setPreviewType('docx' as PreviewType)
            setPreview(result.value)
          }

          return
        }

        // Check text types
        const isPreviewableByType = PREVIEWABLE_MIME_TYPES.some(t => contentType.includes(t))
        const isPreviewableByExt = TEXT_EXTENSIONS.has(ext)

        if (isPreviewableByType || isPreviewableByExt) {
          const response = await fetch(`/api/files/${fileId}/download?${cacheBuster}`)
          const text = await response.text()
          if (!cancelled) {
            setPreviewType('text')
            setPreview(text.length > 1000 ? text.substring(0, 1000) + '\n\n... (truncated)' : text)
          }
        } else {
          if (!cancelled) {
            setPreviewType('none')
            setPreview(`Preview not available for ${contentType || 'this file type'}`)
          }
        }
      } catch (e) {
        if (!cancelled) {
          setPreviewType('none')
          setPreview(`Error loading preview: ${(e as Error)?.message || String(e)}`)
        }
      } finally {
        if (!cancelled) setLoading(false)
      }
    }

    if (fileId) load()
    return () => {
      cancelled = true
      if (pdfBlobUrl) URL.revokeObjectURL(pdfBlobUrl)
    }
  }, [fileId, contentType, filename, refreshKey])

  const renderPreview = () => {
    if (loading) {
      return (
        <div className="text-center py-5">
          <div className="spinner-border spinner-border-sm text-secondary" role="status">
            <span className="visually-hidden">Loading...</span>
          </div>
        </div>
      )
    }

    if (previewType === 'image') {
      return (
        <div className="text-center d-flex align-items-center justify-content-center" style={{ minHeight: '300px' }}>
          <img
            src={`/api/files/${fileId}/download?v=${refreshKey}`}
            alt={filename}
            style={{ maxWidth: '100%', maxHeight: '500px', objectFit: 'contain' }}
          />
        </div>
      )
    }

    if (previewType === 'pdf' && pdfBlobUrl) {
      return (
        <div style={{ 
          height: '500px', 
          width: '100%',
          position: 'relative'
        }}>
          <iframe
            src={pdfBlobUrl}
            title={filename}
            style={{ 
              border: 'none',
              position: 'absolute',
              top: 0,
              left: 0,
              right: 0,
              bottom: 0,
              width: '100%',
              height: '100%'
            }}
          />
        </div>
      )
    }

    if (previewType === 'video') {
      return (
        <div className="text-center d-flex align-items-center justify-content-center" style={{ minHeight: '300px' }}>
          <video
            controls
            style={{ maxWidth: '100%', maxHeight: '500px' }}
          >
            <source src={`/api/files/${fileId}/download?v=${refreshKey}`} type={contentType} />
            Your browser does not support the video tag.
          </video>
        </div>
      )
    }

    if (previewType === 'audio') {
      return (
        <div className="text-center d-flex align-items-center justify-content-center" style={{ minHeight: '150px' }}>
          <audio controls style={{ maxWidth: '100%' }}>
            <source src={`/api/files/${fileId}/download?v=${refreshKey}`} type={contentType} />
            Your browser does not support the audio element.
          </audio>
        </div>
      )
    }

    if (previewType === 'docx') {
      return (
          <div
              className="docx-preview"
              style={{ fontSize: '0.9rem', lineHeight: '1.6' }}
              dangerouslySetInnerHTML={{ __html: preview || '' }}
          />
      )
    }

    if (preview) {
      return (
        <pre className="mb-0" style={{ fontSize: '0.85rem', whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
          {preview}
        </pre>
      )
    }

    return (
      <p className="text-muted mb-0 py-5 text-center">No preview available</p>
    )
  }

  return (
    <div>
      <h6 className="text-muted mb-3">
        <i className="bi bi-eye me-2"></i>File Preview
      </h6>
      <div 
        className="bg-light rounded border" 
        style={{ 
          maxHeight: previewType === 'pdf' ? 'none' : '540px', 
          overflowY: previewType === 'pdf' ? 'hidden' : 'auto',
          overflowX: 'hidden',
          padding: previewType === 'pdf' ? 0 : '1rem'
        }}
      >
        {renderPreview()}
      </div>
    </div>
  )
}
