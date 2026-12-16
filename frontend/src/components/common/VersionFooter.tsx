import { useEffect, useState } from 'react'
import { versionService } from '@/services/versionService'
import type { VersionInfo } from '@/types/version'

interface VersionFooterProps {
  className?: string
}

const formatShortCommit = (commit: string): string => {
  const trimmed = commit.trim()
  if (!trimmed) return 'dev'
  return trimmed.length > 7 && /^[0-9a-f]+$/i.test(trimmed) ? trimmed.slice(0, 7) : trimmed
}

export function VersionFooter({ className }: VersionFooterProps) {
  const [version, setVersion] = useState<VersionInfo | null>(null)
  const buildCommit = import.meta.env.VITE_GIT_COMMIT as string | undefined

  useEffect(() => {
    let active = true
    void versionService
      .get()
      .then((data) => {
        if (active) setVersion(data)
      })
      .catch(() => undefined)
    return () => {
      active = false
    }
  }, [])

  const rawCommit =
    version?.commit && version.commit !== 'dev'
      ? version.commit
      : buildCommit || version?.commit || 'dev'
  const shortCommit = formatShortCommit(rawCommit)
  const tagLabel = version?.tag ? ` (${version.tag})` : ''

  return (
    <footer className={className}>
      Build: {shortCommit}
      {tagLabel}
    </footer>
  )
}
