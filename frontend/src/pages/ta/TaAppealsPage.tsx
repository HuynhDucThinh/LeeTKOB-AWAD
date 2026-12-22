import { useEffect, useState } from 'react'
import { Check, RotateCcw, X } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { appealService } from '@/services/appealService'
import { getProblemError } from '@/lib/apiError'
import type { AppealItem } from '@/types/appeal'
import type { ProblemDetail } from '@/types/problem'
import { ProblemBanner } from '@/components/common/ProblemBanner'
import { AppealHistory } from '@/components/common/AppealHistory'
import { StatusBadge } from '@/components/common/StatusBadge'
import { formatDeduction, formatUtcDate } from '@/lib/utils'

export function TaAppealsPage() {
  const { labId } = useParams()
  const [appeals, setAppeals] = useState<AppealItem[]>([])
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [reason, setReason] = useState('')
  const [validation, setValidation] = useState('')
  const [problem, setProblem] = useState<ProblemDetail | null>(null)
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    appealService
      .list(Number(labId))
      .then((items) => {
        setAppeals(items)
        setSelectedId(items[0]?.id ?? null)
      })
      .catch(() => setAppeals([]))
  }, [labId])

  const selected = appeals.find((item) => item.id === selectedId)

  const decide = async (status: 'accepted' | 'rejected') => {
    if (!selected || submitting) return
    if (!reason.trim()) {
      setValidation('Enter a decision reason before accepting or rejecting this appeal.')
      return
    }
    setValidation('')
    setProblem(null)
    setSubmitting(true)
    try {
      const updated = await appealService.decide(selected.id, status, reason.trim())
      setAppeals((items) => items.map((item) => (item.id === updated.id ? updated : item)))
      setReason('')
    } catch (error) {
      setProblem(getProblemError(error))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div>
      <div className="page-header">
        <div>
          <p className="eyebrow">Post-publication workflow</p>
          <h1>Appeals</h1>
          <p>Review student concerns and leave a complete decision audit.</p>
        </div>
      </div>
      {problem && (
        <div className="mb-4">
          <ProblemBanner problem={problem} />
        </div>
      )}
      <div className="grid gap-5 lg:grid-cols-[340px_1fr]">
        <div className="surface-card p-3">
          {appeals.map((item) => (
            <button
              key={item.id}
              onClick={() => {
                setSelectedId(item.id)
                setValidation('')
                setReason('')
                setProblem(null)
              }}
              className={`mb-2 w-full rounded-2xl p-4 text-left ${
                selectedId === item.id ? 'bg-lime-50 ring-1 ring-lime-200' : 'bg-slate-50'
              }`}
            >
              <div className="flex justify-between">
                <span className="font-mono text-xs">Appeal #{item.id}</span>
                <StatusBadge value={item.status} />
              </div>
              <p className="mt-2 text-xs font-medium">
                {item.studentId} · {item.constraintId}
              </p>
              <p className="mt-1 line-clamp-2 text-[11px] text-slate-400">{item.reason}</p>
            </button>
          ))}
        </div>
        {selected && (
          <div className="surface-card">
            <div className="flex items-start justify-between">
              <div>
                <p className="eyebrow">Submission #{selected.submissionId}</p>
                <h2 className="mt-2 text-lg font-semibold">{selected.constraintDescription}</h2>
              </div>
              <strong className="text-rose-600">
                {formatDeduction(selected.deductionTenths)}
              </strong>
            </div>

            <div className="my-5 rounded-2xl bg-slate-50 p-4">
              <p className="text-[10px] uppercase tracking-wide text-slate-400">Student reason</p>
              <p className="mt-2 text-sm leading-6 text-slate-700">{selected.reason}</p>
              <p className="mt-3 text-[10px] text-slate-400">
                Submitted {formatUtcDate(selected.createdAt)}
              </p>
            </div>

            {selected.status === 'pending' ? (
              <>
                <label className="field-label">
                  Decision reason (required)
                  <textarea
                    value={reason}
                    onChange={(event) => {
                      setReason(event.target.value)
                      setValidation('')
                    }}
                    className={`input mt-2 min-h-28 ${validation ? 'border-rose-400' : ''}`}
                    placeholder="Explain why this appeal is accepted or rejected..."
                  />
                </label>
                {validation && (
                  <p className="mt-2 text-xs font-medium text-rose-600">{validation}</p>
                )}
                <div className="mt-4 flex gap-2">
                  <button
                    disabled={submitting}
                    onClick={() => void decide('accepted')}
                    className="primary-button bg-emerald-600"
                  >
                    <Check className="size-4" /> Accept Appeal
                  </button>
                  <button
                    disabled={submitting}
                    onClick={() => void decide('rejected')}
                    className="danger-button"
                  >
                    <X className="size-4" /> Reject Appeal
                  </button>
                </div>
              </>
            ) : (
              <div className="space-y-4">
                <div
                  className={`rounded-2xl border p-4 ${
                    selected.status === 'rejected'
                      ? 'border-rose-200 bg-rose-50'
                      : 'border-emerald-200 bg-emerald-50'
                  }`}
                >
                  <StatusBadge value={selected.status} />
                  <p className="mt-3 text-sm text-slate-800">{selected.decisionReason}</p>
                  <p className="mt-2 text-[10px] text-slate-500">
                    Decided by {selected.decidedBy}
                    {selected.decidedAt ? ` · ${formatUtcDate(selected.decidedAt)}` : ''}
                  </p>
                </div>

                <AppealHistory history={selected.history} />

                {selected.status === 'rejected' && (
                  <div className="rounded-2xl border border-slate-200 bg-slate-50 p-4">
                    <p className="text-xs font-semibold text-slate-700">
                      Reopen &amp; Accept Appeal
                    </p>
                    <p className="mt-1 text-[11px] text-slate-500">
                      Reopening and accepting will restore the deducted points to the student&apos;s
                      published mark.
                    </p>
                    <label className="field-label mt-3">
                      Reopen decision reason (required)
                      <textarea
                        value={reason}
                        onChange={(event) => {
                          setReason(event.target.value)
                          setValidation('')
                        }}
                        className={`input mt-2 min-h-24 ${validation ? 'border-rose-400' : ''}`}
                        placeholder="Explain why this rejected appeal is being reopened and accepted..."
                      />
                    </label>
                    {validation && (
                      <p className="mt-2 text-xs font-medium text-rose-600">{validation}</p>
                    )}
                    <button
                      disabled={submitting}
                      onClick={() => void decide('accepted')}
                      className="primary-button mt-3 bg-emerald-600"
                    >
                      <RotateCcw className="size-4" /> Reopen &amp; Accept
                    </button>
                  </div>
                )}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  )
}
