import { useState } from 'react'
import { queryAi } from '../API/api'
import type { AiQueryResponse, AiQuerySource } from '../API/types'
import PageHeader from '../components/PageHeader'
import {useAuth} from "../auth/AuthContext.tsx";

const SCOPE_OPTIONS = [
  { value: '', label: 'All accessible' },
  { value: 'my', label: 'My files' },
  { value: 'department', label: 'Department files' },
  { value: 'shared', label: 'Shared with me' },
]

export default function AiQueryPage(): JSX.Element {
  const [question, setQuestion] = useState('')
  const [scope, setScope] = useState('')
  const [loading, setLoading] = useState(false)
  const [result, setResult] = useState<AiQueryResponse | null>(null)
  const [error, setError] = useState('')

  const { isAdmin, isManager, isStaff } = useAuth()

  const filteredOptions = SCOPE_OPTIONS.filter(option => {
    if (isAdmin()) {
      return option.value === ''
    }

    if (isManager()) {
      return option.value !== 'shared'
    }

    if (isStaff()) {
      return true
    }

    return option.value === 'my' || option.value === ''
  })

  const handleAsk = async (): Promise<void> => {
    if (!question.trim()) return
    setLoading(true)
    setError('')
    setResult(null)
    try {
      const body: { question: string; scope?: string } = { question: question.trim() }
      if (scope) body.scope = scope
      const res = await queryAi(body)
      setResult(res)
    } catch (e) {
      setError((e as Error)?.message || String(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="vstack gap-3">
      <div className="card shadow-sm">
        <div className="card-body">
          <PageHeader
            title="Ask AI"
            description="Query your documents in natural language and review the sources behind each answer."
            icon="robot"
          />
          <hr className="my-4" />
          <div className="row g-4">
            <div className="col-12 col-lg-8">
              <div className="rounded-4 border bg-body-tertiary p-3 h-100">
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
                  placeholder="What are the safety procedures for laboratory work?"
                  value={question}
                  onChange={e => setQuestion(e.target.value)}
                  onKeyDown={e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); handleAsk() } }}
                />
              </div>
            </div>

            <div className="col-12 col-lg-4">
              <div className="rounded-4 border bg-body-tertiary p-3 h-100 d-flex flex-column">
                <div className="d-flex align-items-center gap-2 mb-3">
                  <div className="rounded-3 bg-primary-subtle text-primary d-inline-flex align-items-center justify-content-center" style={{ width: 36, height: 36 }}>
                    <i className="bi bi-funnel" aria-hidden="true"></i>
                  </div>
                  <div>
                    <div className="fw-semibold">Filters</div>
                    <div className="small text-secondary">Limit the document scope for a more targeted answer.</div>
                  </div>
                </div>

                <div className="mb-3">
                  <label className="form-label small text-secondary">Scope</label>
                  <select className="form-select" value={scope} onChange={e => setScope(e.target.value)}>
                    {filteredOptions.map(o => (
                      <option key={o.value} value={o.value}>{o.label}</option>
                    ))}
                  </select>
                </div>

                <div className="small text-secondary mt-auto">
                  Tip: narrower scopes usually produce faster and more relevant answers.
                </div>
              </div>
            </div>
          </div>

          <button
            className="btn btn-primary w-100 mt-4"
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

          {error && (
            <div className="alert alert-danger mt-3 mb-0">{error}</div>
          )}

          {result && (
            <>
              <div className="rounded-4 border bg-body-tertiary mt-4 p-3">
                <div className="d-flex align-items-center gap-2 mb-3">
                  <div className="rounded-3 bg-primary-subtle text-primary d-inline-flex align-items-center justify-content-center" style={{ width: 36, height: 36 }}>
                    <i className="bi bi-chat-left-text" aria-hidden="true"></i>
                  </div>
                  <div>
                    <h6 className="fw-semibold mb-0">Answer</h6>
                    <div className="small text-secondary">Generated from the currently accessible document set.</div>
                  </div>
                </div>
                <div className="rounded-4 border bg-white p-3" style={{ whiteSpace: 'pre-wrap' }}>{result.answer}</div>

                {result.sources && result.sources.length > 0 && (() => {
                  const grouped = result.sources.reduce<Record<string, AiQuerySource[]>>((acc, s) => {
                    const key = s.fileName || s.fileVersionId
                    ;(acc[key] ||= []).push(s)
                    return acc
                  }, {})
                  return (
                    <div className="mt-4 pt-3 border-top">
                      <div className="d-flex justify-content-between align-items-center gap-3 mb-3">
                        <small className="fw-semibold text-secondary">Sources</small>
                        <small className="text-secondary">{Object.keys(grouped).length} {Object.keys(grouped).length === 1 ? 'document' : 'documents'} • {result.totalChunksFound} chunks</small>
                      </div>
                      <div className="row g-2">
                        {Object.entries(grouped).map(([name, chunks]) => (
                          <div key={name} className="col-12 col-lg-6">
                            <div className="rounded-4 border bg-white p-3 h-100">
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
            </>
          )}
        </div>
      </div>
    </div>
  )
}
