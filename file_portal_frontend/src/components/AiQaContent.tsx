import { useState } from 'react'
import { queryAi } from '../API/api'
import type { AiQueryResponse, AiQuerySource } from '../API/types'

interface Props {
  fileId: string
}

export default function AiQaContent({ fileId }: Props): JSX.Element {
  const [question, setQuestion] = useState('')
  const [answer, setAnswer] = useState<AiQueryResponse | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  const handleAsk = async (): Promise<void> => {
    if (!question.trim()) return
    setLoading(true)
    setError('')
    setAnswer(null)
    try {
      const res = await queryAi({ question: question.trim(), fileId })
      setAnswer(res)
    } catch (e) {
      setError((e as Error)?.message || String(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="vstack gap-3">
      <div className="mt-2">
        <div className="d-flex align-items-center gap-2 mb-2">
          <div className="rounded-3 bg-primary-subtle text-primary d-inline-flex align-items-center justify-content-center" style={{ width: 36, height: 36 }}>
            <i className="bi bi-chat-square-text" aria-hidden="true"></i>
          </div>
          <div>
            <div className="fw-semibold">Question</div>
            <div className="small text-secondary">Ask in natural language. Press `Enter` to submit or `Shift+Enter` for a new line.</div>
          </div>
        </div>

        <textarea
          className="form-control"
          rows={5}
          placeholder="What is the conclusion of this report?"
          value={question}
          onChange={e => setQuestion(e.target.value)}
          onKeyDown={e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); handleAsk() } }}
        />

        <button
          className="btn btn-primary w-100 mt-3"
          onClick={handleAsk}
          disabled={loading || !question.trim()}
        >
          {loading ? (
            <span className="d-flex justify-content-center align-items-center">
              <span className="spinner-border spinner-border-sm text-secondary" role="status" aria-hidden="true"></span>
              <span className="visually-hidden">Loading...</span>
            </span>
          ) : (
            <>
              <i className="bi bi-send me-2"></i>
              Ask
            </>
          )}
        </button>
      </div>

      {error && <div className="alert alert-danger">{error}</div>}

      {answer && (
        <div className='mb-4'>
          <div className="d-flex align-items-center gap-2 mt-4 mb-3">
            <div className="rounded-3 bg-primary-subtle text-primary d-inline-flex align-items-center justify-content-center" style={{ width: 36, height: 36 }}>
              <i className="bi bi-chat-left-text" aria-hidden="true"></i>
            </div>
            <div>
              <h6 className="fw-semibold mb-0">Answer</h6>
              <div className="small text-secondary">Generated from the current file.</div>
            </div>
          </div>

          <div className="border-start ps-3" style={{ whiteSpace: 'pre-wrap' }}>
            {answer.answer}
          </div>

          {answer.sources.length > 0 && (() => {
            const grouped = answer.sources.reduce<Record<string, AiQuerySource[]>>((acc, s) => {
              const key = s.fileName || s.fileVersionId
              ;(acc[key] ||= []).push(s)
              return acc
            }, {})

            return (
              <div className="mt-4 pt-3 border-top">
                <div className="d-flex justify-content-between align-items-center gap-3 mb-3">
                  <small className="fw-semibold text-secondary">Sources</small>
                  <small className="text-secondary">{Object.keys(grouped).length} {Object.keys(grouped).length === 1 ? 'document' : 'documents'} • {answer.totalChunksFound} chunks</small>
                </div>
                <div className="row g-2">
                  {Object.entries(grouped).map(([name, chunks]) => (
                    <div key={name} className="col-12 col-lg-6">
                      <div className="border rounded-3 p-3 h-100">
                        <div className="d-flex align-items-center justify-content-between gap-2">
                          <div className="d-flex align-items-center gap-2">
                            <i className="bi bi-file-earmark text-primary"></i>
                            <span className="small fw-semibold text-truncate">{name}</span>
                          </div>
                          <span className="badge bg-secondary">{chunks.length} {chunks.length === 1 ? 'chunk' : 'chunks'}</span>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )
          })()}
        </div>
      )}
    </div>
  )
}
