#!/usr/bin/env node
/**
 * LeeTKOB PA#5 — 80-Submission Concurrent Load Test Runner
 *
 * Requirements (PA#5 Rubric Criterion 4):
 * - Uses 80 distinct student accounts, each submitting once to the same lab.
 * - Sends all 80 submissions within 10 seconds (with polite 429 retry + Idempotency-Key).
 * - Waits up to 15 minutes for all submissions to reach a final judge result.
 * - Reports: accepted, final, failed (+ HTTP status), duplicates, p50/p95 latency,
 *   queue drain time, submissions reaching the model, and model call cost.
 *
 * Zero external dependencies — runs on Node.js 22+ built-in fetch().
 */

import { randomUUID } from 'node:crypto';

const BASE_URL = (process.env.BASE_URL || '').replace(/\/+$/, '');
const LAB_ID = Number(process.env.LAB_ID || '99');
const STUDENT_COUNT = Number(process.env.STUDENT_COUNT || '80');
const STUDENT_EMAIL_PREFIX = process.env.STUDENT_EMAIL_PREFIX || 'load-stu-';
const STUDENT_EMAIL_DOMAIN = process.env.STUDENT_EMAIL_DOMAIN || 'leetkob.edu';
const STUDENT_PASSWORD = process.env.STUDENT_PASSWORD || 'LoadTest@123';
const TA_EMAIL = process.env.TA_EMAIL || 'load-ta@leetkob.edu';
const TA_PASSWORD = process.env.TA_PASSWORD || 'LoadTa@123';
const LOGIN_CONCURRENCY = Number(process.env.LOGIN_CONCURRENCY || '10');
const BURST_CONCURRENCY = Number(process.env.BURST_CONCURRENCY || '80');
const POLL_INTERVAL_MS = Number(process.env.POLL_INTERVAL_MS || '2000');
const TIMEOUT_MS = Number(process.env.TIMEOUT_MS || String(15 * 60 * 1000));
const MAX_SUBMIT_RETRIES = Number(process.env.MAX_SUBMIT_RETRIES || '5');
const REQUEST_TIMEOUT_MS = Number(process.env.REQUEST_TIMEOUT_MS || '30000');

const NON_TERMINAL_STATUSES = new Set(['queued', 'running', 'pending', '']);

function usageAndExit(msg) {
  console.error(`Error: ${msg}`);
  console.error(
    'Usage: BASE_URL=https://your-host.example [LAB_ID=99] [STUDENT_PASSWORD=...] [TA_EMAIL=...] [TA_PASSWORD=...] node load-test.mjs'
  );
  process.exit(2);
}

if (!BASE_URL) {
  usageAndExit('BASE_URL environment variable is required.');
}
if (!Number.isInteger(LAB_ID) || LAB_ID <= 0) {
  usageAndExit(`Invalid LAB_ID: ${process.env.LAB_ID}`);
}
if (!Number.isInteger(STUDENT_COUNT) || STUDENT_COUNT <= 0) {
  usageAndExit(`Invalid STUDENT_COUNT: ${process.env.STUDENT_COUNT}`);
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function buildCppSource(studentIndex, runId) {
  return [
    '#include <iostream>',
    '',
    'long long computeSum(long long a, long long b) {',
    '  return a + b;',
    '}',
    '',
    'int main() {',
    '  long long a = 0, b = 0;',
    '  if (std::cin >> a >> b) {',
    `    // load-run=${runId} student=${studentIndex}`,
    '    std::cout << computeSum(a, b) << "\\n";',
    '  }',
    '  return 0;',
    '}',
    '',
  ].join('\n');
}

async function fetchJson(url, options = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  try {
    const res = await fetch(url, { ...options, signal: controller.signal });
    const text = await res.text();
    let json = null;
    try {
      json = text ? JSON.parse(text) : null;
    } catch {
      json = null;
    }
    return { status: res.status, headers: res.headers, json, text };
  } finally {
    clearTimeout(timer);
  }
}

async function runPool(items, concurrency, worker) {
  const results = new Array(items.length);
  let nextIdx = 0;
  const workers = Array.from({ length: Math.min(concurrency, items.length) }, async () => {
    while (true) {
      const idx = nextIdx++;
      if (idx >= items.length) return;
      results[idx] = await worker(items[idx], idx);
    }
  });
  await Promise.all(workers);
  return results;
}

async function loginAccount(email, password) {
  for (let attempt = 1; attempt <= 4; attempt++) {
    try {
      const res = await fetchJson(`${BASE_URL}/api/auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password }),
      });
      if (res.status === 200 && res.json?.data?.accessToken) {
        return {
          ok: true,
          email,
          token: res.json.data.accessToken,
          userId: res.json.data.user?.id || null,
        };
      }
      if (res.status === 429 || res.status >= 500) {
        const retryAfter = Number(res.headers.get('retry-after') || '0');
        await sleep(retryAfter > 0 ? retryAfter * 1000 : attempt * 500);
        continue;
      }
      return {
        ok: false,
        email,
        status: res.status,
        error: res.json?.message || res.text?.slice(0, 200) || `HTTP ${res.status}`,
      };
    } catch (err) {
      if (attempt === 4) {
        return { ok: false, email, status: 'NETWORK_ERROR', error: String(err.message || err) };
      }
      await sleep(attempt * 500);
    }
  }
  return { ok: false, email, status: 'LOGIN_FAILED', error: 'Exceeded login retries' };
}

async function fetchLabDetail(taToken) {
  if (!taToken) return null;
  const res = await fetchJson(`${BASE_URL}/v1/labs/${LAB_ID}`, {
    headers: { Authorization: `Bearer ${taToken}` },
  });
  return res.status === 200 ? res.json : null;
}

async function fetchLabSubmissionsAsTa(taToken) {
  if (!taToken) return null;
  const res = await fetchJson(`${BASE_URL}/v1/labs/${LAB_ID}/submissions`, {
    headers: { Authorization: `Bearer ${taToken}` },
  });
  return res.status === 200 && Array.isArray(res.json) ? res.json : null;
}

async function fetchAllReviewQueueItems(taToken) {
  if (!taToken) return [];
  const items = [];
  let page = 0;
  const size = 200;
  while (true) {
    const res = await fetchJson(
      `${BASE_URL}/v1/labs/${LAB_ID}/review-queue?page=${page}&size=${size}`,
      { headers: { Authorization: `Bearer ${taToken}` } }
    );
    if (res.status !== 200 || !res.json || !Array.isArray(res.json.items)) {
      break;
    }
    items.push(...res.json.items);
    if (items.length >= (res.json.total ?? 0) || res.json.items.length < size) {
      break;
    }
    page++;
  }
  return items;
}

function isTerminalStatus(status) {
  const normalized = String(status || '').trim().toLowerCase();
  return !NON_TERMINAL_STATUSES.has(normalized);
}

function percentile(sortedAsc, p) {
  if (sortedAsc.length === 0) return null;
  const idx = Math.ceil((p / 100) * sortedAsc.length) - 1;
  return sortedAsc[Math.max(0, Math.min(sortedAsc.length - 1, idx))];
}

function formatSeconds(ms) {
  if (ms === null || ms === undefined || Number.isNaN(ms)) return 'N/A';
  return `${(ms / 1000).toFixed(2)}s (${Math.round(ms)}ms)`;
}

async function main() {
  const runId = randomUUID().slice(0, 8);
  const runStartedIso = new Date().toISOString();

  console.log('============================================================');
  console.log('LeeTKOB PA#5 — 80-Submission Concurrent Load Test');
  console.log('============================================================');
  console.log(`Run ID       : ${runId}`);
  console.log(`Started At   : ${runStartedIso}`);
  console.log(`Base URL     : ${BASE_URL}`);
  console.log(`Lab ID       : ${LAB_ID}`);
  console.log(`Students     : ${STUDENT_COUNT} (${STUDENT_EMAIL_PREFIX}01..${String(STUDENT_COUNT).padStart(2, '0')}@${STUDENT_EMAIL_DOMAIN})`);
  console.log(`Timeout      : ${(TIMEOUT_MS / 1000).toFixed(0)}s`);
  console.log('');

  // 0. Optional version check
  let versionInfo = null;
  let clockOffsetMs = null;
  try {
    const probeStartMs = Date.now();
    const vRes = await fetchJson(`${BASE_URL}/v1/version`);
    const serverDateMs = Date.parse(vRes.headers.get('date') || '');
    if (!Number.isNaN(serverDateMs)) {
      // The Date header has 1 s resolution, so this offset is accurate to about a second.
      clockOffsetMs = serverDateMs - (probeStartMs + Date.now()) / 2;
      console.log(`Server clock : ${new Date(serverDateMs).toISOString()} (this machine is off by ${(-clockOffsetMs / 1000).toFixed(0)}s)`);
    }
    if (vRes.status === 200) {
      versionInfo = vRes.json;
      console.log(`Target Version: ${JSON.stringify(versionInfo)}`);
    }
  } catch {
    // Non-fatal
  }

  // 1. Login TA (for lab cost/queue snapshots) & 80 distinct student accounts BEFORE burst clock starts
  console.log(`[1/4] Authenticating TA (${TA_EMAIL}) and ${STUDENT_COUNT} student accounts...`);
  const taLogin = await loginAccount(TA_EMAIL, TA_PASSWORD);
  const taToken = taLogin.ok ? taLogin.token : null;
  if (!taToken) {
    console.warn(`Warning: TA login failed (${taLogin.status}: ${taLogin.error}). Cost/queue snapshots will be unavailable.`);
  }

  const labBefore = await fetchLabDetail(taToken);
  const subsBefore = await fetchLabSubmissionsAsTa(taToken);
  // labs.submissionCount only counts one submission per student, so it cannot reveal duplicates.
  const idsBefore = subsBefore ? new Set(subsBefore.map((sub) => sub.id)) : null;
  const costBeforeUsd = labBefore?.costSpentUsd ?? null;
  const costCapUsd = labBefore?.costCapUsd ?? null;

  const studentEmails = Array.from({ length: STUDENT_COUNT }, (_, i) => {
    const num = String(i + 1).padStart(2, '0');
    return `${STUDENT_EMAIL_PREFIX}${num}@${STUDENT_EMAIL_DOMAIN}`;
  });

  const loginResults = await runPool(studentEmails, LOGIN_CONCURRENCY, (email) =>
    loginAccount(email, STUDENT_PASSWORD)
  );
  const loggedInStudents = loginResults.filter((r) => r.ok);
  const failedLogins = loginResults.filter((r) => !r.ok);

  if (failedLogins.length > 0) {
    console.error(`Failed to log in ${failedLogins.length}/${STUDENT_COUNT} student accounts.`);
    console.error('Sample login failure:', failedLogins[0]);
    process.exit(1);
  }
  console.log(`Authenticated ${loggedInStudents.length}/${STUDENT_COUNT} distinct student accounts.`);

  // 2. Fire all 80 submissions concurrently within <= 10 seconds
  console.log(`[2/4] Firing ${STUDENT_COUNT} concurrent submissions (target <= 10s)...`);
  const burstStartMs = Date.now();
  const failureStatusCounts = {};
  let total429Retries = 0;
  let total5xxResponses = 0;

  const submitResults = await runPool(loggedInStudents, BURST_CONCURRENCY, async (student, idx) => {
    const idempotencyKey = `pa5-load-${runId}-stu-${String(idx + 1).padStart(2, '0')}`;
    const sourceCode = buildCppSource(idx + 1, runId);
    const submitStartMs = Date.now();

    for (let attempt = 1; attempt <= MAX_SUBMIT_RETRIES; attempt++) {
      try {
        const res = await fetchJson(`${BASE_URL}/v1/labs/${LAB_ID}/submissions`, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${student.token}`,
            'Idempotency-Key': idempotencyKey,
          },
          body: JSON.stringify({ sourceCode }),
        });

        if (res.status === 201 || res.status === 200) {
          return {
            ok: true,
            email: student.email,
            studentId: student.userId,
            token: student.token,
            submissionId: res.json?.id ?? null,
            submitStartMs,
            acceptedAtMs: Date.now(),
            initialStatus: res.json?.judgeStatus || 'queued',
            attempts: attempt,
          };
        }

        if (res.status >= 500) {
          total5xxResponses++;
        }

        if (res.status === 429 && attempt < MAX_SUBMIT_RETRIES) {
          total429Retries++;
          const retryAfterSec = Number(res.headers.get('retry-after') || '0');
          const backoffMs = retryAfterSec > 0 ? retryAfterSec * 1000 : Math.min(2000, attempt * 400);
          await sleep(backoffMs);
          continue;
        }

        const key = String(res.status);
        failureStatusCounts[key] = (failureStatusCounts[key] || 0) + 1;
        return {
          ok: false,
          email: student.email,
          status: res.status,
          error: res.json?.detail || res.json?.title || res.text?.slice(0, 200) || `HTTP ${res.status}`,
          attempts: attempt,
        };
      } catch (err) {
        if (attempt === MAX_SUBMIT_RETRIES) {
          failureStatusCounts.NETWORK_ERROR = (failureStatusCounts.NETWORK_ERROR || 0) + 1;
          return {
            ok: false,
            email: student.email,
            status: 'NETWORK_ERROR',
            error: String(err.message || err),
            attempts: attempt,
          };
        }
        await sleep(attempt * 300);
      }
    }
    return { ok: false, email: student.email, status: 'RETRY_EXHAUSTED', error: 'Max retries exceeded' };
  });

  const burstEndMs = Date.now();
  const burstSendDurationMs = burstEndMs - burstStartMs;
  const accepted = submitResults.filter((r) => r.ok && r.submissionId !== null);
  const failed = submitResults.filter((r) => !r.ok || r.submissionId === null);

  console.log(
    `Burst complete in ${formatSeconds(burstSendDurationMs)} — accepted=${accepted.length}/${STUDENT_COUNT}, failed=${failed.length}, 429_retries=${total429Retries}, 5xx=${total5xxResponses}.`
  );

  // 3. Poll until all accepted submissions reach terminal judgeStatus or 15-minute timeout
  console.log(`[3/4] Waiting for ${accepted.length} submissions to reach final judge result...`);
  const trackedById = new Map();
  for (const item of accepted) {
    trackedById.set(item.submissionId, {
      ...item,
      finalStatus: isTerminalStatus(item.initialStatus) ? item.initialStatus : null,
      finalSeenAtMs: isTerminalStatus(item.initialStatus) ? item.acceptedAtMs : null,
      serverSubmittedAt: null,
      serverJudgedAt: null,
    });
  }

  const deadlineMs = burstStartMs + TIMEOUT_MS;
  let lastProgressLogMs = 0;

  while (Date.now() < deadlineMs) {
    const remaining = [...trackedById.values()].filter((t) => !t.finalStatus);
    if (remaining.length === 0) {
      break;
    }

    const pollTimeMs = Date.now();
    if (taToken) {
      const labSubs = await fetchLabSubmissionsAsTa(taToken);
      if (labSubs) {
        for (const sub of labSubs) {
          const entry = trackedById.get(sub.id);
          if (entry && !entry.finalStatus && isTerminalStatus(sub.judgeStatus)) {
            entry.finalStatus = sub.judgeStatus;
            entry.finalSeenAtMs = pollTimeMs;
            entry.serverSubmittedAt = sub.submittedAt || null;
            entry.serverJudgedAt = sub.judgedAt || null;
          }
        }
      }
    } else {
      await runPool(remaining, 10, async (entry) => {
        try {
          const res = await fetchJson(`${BASE_URL}/v1/submissions/${entry.submissionId}`, {
            headers: { Authorization: `Bearer ${entry.token}` },
          });
          if (res.status === 200 && isTerminalStatus(res.json?.judgeStatus)) {
            entry.finalStatus = res.json.judgeStatus;
            entry.finalSeenAtMs = Date.now();
            entry.serverSubmittedAt = res.json.submittedAt || null;
            entry.serverJudgedAt = res.json.judgedAt || null;
          }
        } catch {
          // Will retry on next poll tick
        }
      });
    }

    const doneCount = [...trackedById.values()].filter((t) => Boolean(t.finalStatus)).length;
    if (doneCount === trackedById.size) {
      break;
    }
    if (Date.now() - lastProgressLogMs >= 10_000) {
      const elapsedSec = ((Date.now() - burstStartMs) / 1000).toFixed(1);
      console.log(`  [${elapsedSec}s] Finalized: ${doneCount}/${trackedById.size}`);
      lastProgressLogMs = Date.now();
    }
    await sleep(POLL_INTERVAL_MS);
  }

  // 4. Collect post-run snapshots: duplicates, queue drain, model calls & cost
  console.log('[4/4] Collecting post-run metrics (duplicates, LLM calls, cost)...');
  const labAfter = await fetchLabDetail(taToken);
  const subsAfter = await fetchLabSubmissionsAsTa(taToken);
  const costAfterUsd = labAfter?.costSpentUsd ?? null;
  const runCostUsd =
    costBeforeUsd !== null && costAfterUsd !== null
      ? Number(Math.max(0, costAfterUsd - costBeforeUsd).toFixed(6))
      : null;

  // Duplicate check:
  // (a) distinct submission IDs returned vs accepted count
  const uniqueReturnedIds = new Set(accepted.map((a) => a.submissionId));
  // (b) every submission row created in this lab since the run started vs accepted count
  const newDbRows =
    idsBefore && subsAfter ? subsAfter.filter((sub) => !idsBefore.has(sub.id)).length : null;
  if (newDbRows === null) {
    console.warn('Warning: submission list unavailable, duplicates checked from returned ids only.');
  }
  const duplicatesFromDb =
    newDbRows !== null ? Math.max(0, newDbRows - accepted.length) : 0;
  const duplicateIdsReturned = Math.max(0, accepted.length - uniqueReturnedIds.size);
  const duplicatesCount = Math.max(duplicatesFromDb, duplicateIdsReturned);

  // Latency & final status breakdown
  const statusBreakdown = {};
  const clientLatenciesMs = [];
  const serverLatenciesMs = [];
  let maxFinalSeenAtMs = null;
  let acCount = 0;

  for (const entry of trackedById.values()) {
    const st = entry.finalStatus || 'PENDING_TIMEOUT';
    statusBreakdown[st] = (statusBreakdown[st] || 0) + 1;
    if (entry.finalStatus) {
      if (String(entry.finalStatus).toUpperCase() === 'AC') {
        acCount++;
      }
      clientLatenciesMs.push(Math.max(0, entry.finalSeenAtMs - entry.submitStartMs));
      if (maxFinalSeenAtMs === null || entry.finalSeenAtMs > maxFinalSeenAtMs) {
        maxFinalSeenAtMs = entry.finalSeenAtMs;
      }
      if (entry.serverSubmittedAt && entry.serverJudgedAt) {
        const sMs = Date.parse(entry.serverJudgedAt) - Date.parse(entry.serverSubmittedAt);
        if (!Number.isNaN(sMs) && sMs >= 0) {
          serverLatenciesMs.push(sMs);
        }
      }
    }
  }

  clientLatenciesMs.sort((a, b) => a - b);
  serverLatenciesMs.sort((a, b) => a - b);

  const finalCount = clientLatenciesMs.length;
  const p50ClientMs = percentile(clientLatenciesMs, 50);
  const p95ClientMs = percentile(clientLatenciesMs, 95);
  const p50ServerMs = percentile(serverLatenciesMs, 50);
  const p95ServerMs = percentile(serverLatenciesMs, 95);
  const queueDrainMs = maxFinalSeenAtMs !== null ? maxFinalSeenAtMs - burstStartMs : null;

  // Model call attribution from review queue for this run's submission IDs
  const reviewItems = await fetchAllReviewQueueItems(taToken);
  const runReviewItems = reviewItems.filter((item) => trackedById.has(item.submissionId));
  const skippedModelSubmissionIds = new Set();
  const costCapSubmissionIds = new Set();
  const modelOffSubmissionIds = new Set();
  let unsureCount = 0;

  for (const item of runReviewItems) {
    if (String(item.verdict || '').toLowerCase() === 'unsure') {
      unsureCount++;
    }
    const reason = String(item.guardrailReason || '').toUpperCase();
    if (reason.includes('COST_CAP') || reason.includes('G4')) {
      skippedModelSubmissionIds.add(item.submissionId);
      costCapSubmissionIds.add(item.submissionId);
    } else if (reason.includes('MODEL_OFF')) {
      skippedModelSubmissionIds.add(item.submissionId);
      modelOffSubmissionIds.add(item.submissionId);
    }
  }

  const hasSemanticConstraint =
    labAfter?.constraints?.some((c) => String(c.type || '').toLowerCase() === 'semantic') ?? true;
  const submissionsReachedModel = hasSemanticConstraint
    ? Math.max(0, acCount - skippedModelSubmissionIds.size)
    : 0;

  const summary = {
    runId,
    startedAt: runStartedIso,
    startedAtServerClock:
      clockOffsetMs !== null
        ? new Date(Date.parse(runStartedIso) + clockOffsetMs).toISOString()
        : null,
    newSubmissionRows: newDbRows,
    finishedAt: new Date().toISOString(),
    baseUrl: BASE_URL,
    labId: LAB_ID,
    targetVersion: versionInfo,
    studentsAttempted: STUDENT_COUNT,
    burstSendDurationMs,
    submissionsAccepted: accepted.length,
    submissionsReachedFinal: finalCount,
    submissionsFailed: failed.length,
    failureStatusBreakdown: failureStatusCounts,
    http429Retries: total429Retries,
    http5xxResponses: total5xxResponses,
    submissionsDuplicated: duplicatesCount,
    judgeStatusBreakdown: statusBreakdown,
    latencyClientMs: { p50: p50ClientMs, p95: p95ClientMs },
    latencyServerMs: { p50: p50ServerMs, p95: p95ServerMs },
    queueDrainTimeMs: queueDrainMs,
    judgingPendingAfterRun: labAfter?.judgingPendingCount ?? null,
    submissionsReachedModel,
    costCapTriggeredSubmissions: costCapSubmissionIds.size,
    modelOffSubmissions: modelOffSubmissionIds.size,
    reviewQueueUnsureCount: unsureCount,
    modelCostUsd: {
      before: costBeforeUsd,
      after: costAfterUsd,
      runDelta: runCostUsd,
      cap: costCapUsd,
    },
  };

  console.log('');
  console.log('==================== LOAD TEST SUMMARY ====================');
  console.log(`Submissions sent          : ${STUDENT_COUNT} in ${formatSeconds(burstSendDurationMs)}`);
  console.log(`Submissions accepted      : ${accepted.length}/${STUDENT_COUNT}`);
  console.log(`Reached final result      : ${finalCount}/${accepted.length} ${JSON.stringify(statusBreakdown)}`);
  console.log(`Failed submissions        : ${failed.length} ${JSON.stringify(failureStatusCounts)}`);
  console.log(`429 retries / 5xx count   : ${total429Retries} retries / ${total5xxResponses} 5xx`);
  console.log(`Created twice (duplicates): ${duplicatesCount} (new rows in lab: ${newDbRows ?? 'N/A'})`);
  console.log(`Started (server clock)    : ${summary.startedAtServerClock ?? 'N/A'}`);
  console.log(`Latency (client) p50/p95  : p50=${formatSeconds(p50ClientMs)} | p95=${formatSeconds(p95ClientMs)}`);
  console.log(`Latency (server) p50/p95  : p50=${formatSeconds(p50ServerMs)} | p95=${formatSeconds(p95ServerMs)}`);
  console.log(`Queue drain time          : ${formatSeconds(queueDrainMs)}`);
  console.log(`Reached model             : ${submissionsReachedModel} (cost-cap skipped: ${costCapSubmissionIds.size}, model-off skipped: ${modelOffSubmissionIds.size})`);
  console.log(
    `Model calls cost (USD)    : delta=$${runCostUsd !== null ? runCostUsd.toFixed(6) : 'N/A'} (before=$${costBeforeUsd ?? 'N/A'}, after=$${costAfterUsd ?? 'N/A'}, cap=$${costCapUsd ?? 'N/A'})`
  );
  console.log('===========================================================');
  console.log('JSON_REPORT_START');
  console.log(JSON.stringify(summary, null, 2));
  console.log('JSON_REPORT_END');

  const passed =
    accepted.length === STUDENT_COUNT &&
    finalCount === STUDENT_COUNT &&
    failed.length === 0 &&
    duplicatesCount === 0 &&
    total5xxResponses === 0 &&
    burstSendDurationMs <= 10_000;

  if (!passed) {
    console.error('\nLOAD TEST RESULT: FAILED (criteria not met).');
    process.exit(1);
  }

  console.log('\nLOAD TEST RESULT: PASSED (80/80 finalized within limits, 0 duplicates, 0 5xx).');
}

main().catch((err) => {
  console.error('Unhandled load-test error:', err);
  process.exit(1);
});
