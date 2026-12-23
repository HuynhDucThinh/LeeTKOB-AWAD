import type { AppealDecisionItem } from '@/types/appeal'
import { formatScoreTenths, formatUtcDate } from '@/lib/utils'
import { StatusBadge } from '@/components/common/StatusBadge'

export function AppealHistory({ history }: { history: AppealDecisionItem[] }) {
  if (history.length === 0) return null

  return (
    <div className="mt-3">
      <p className="text-[10px] uppercase tracking-wide text-slate-400">Decision history</p>
      <ol className="mt-2 space-y-2">
        {history.map((entry, index) => (
          <li key={`${entry.decidedAt}-${index}`} className="rounded-lg border border-slate-200 bg-white p-2.5 text-xs">
            <div className="flex items-center justify-between gap-2">
              <StatusBadge value={entry.status} />
              {entry.scoreBeforeTenths !== null && entry.scoreAfterTenths !== null && (
                <span className="text-[11px] font-semibold text-slate-600">
                  Mark {formatScoreTenths(entry.scoreBeforeTenths)} → {formatScoreTenths(entry.scoreAfterTenths)}
                </span>
              )}
            </div>
            <p className="mt-1.5 text-slate-700">{entry.reason}</p>
            <p className="mt-1 text-[10px] text-slate-400">
              By {entry.decidedBy} · {formatUtcDate(entry.decidedAt)}
            </p>
          </li>
        ))}
      </ol>
    </div>
  )
}
