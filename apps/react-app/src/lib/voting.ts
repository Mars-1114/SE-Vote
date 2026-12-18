import type { WeeklyContext } from '../types/presenter.ts';
export interface BallotDraft { bestPresenterId: string | null; worstPresenterId: string | null; comment: string; step: number; baseSubmission: string | null }
export const DRAFT_PREFIX = 'vote-draft:v1:';
export function draftKey(c: WeeklyContext) { return DRAFT_PREFIX + JSON.stringify([c.reviewer.reviewerId, c.week, c.mode]); }
export function contextKey(c: WeeklyContext) { return draftKey(c) + JSON.stringify(c.presenters.map(p => p.presenterId).sort()); }
export function initialDraft(c: WeeklyContext): BallotDraft {
  const saved = c.submission;
  return { bestPresenterId: saved?.bestPresenterId ?? null, worstPresenterId: saved?.worstPresenterId ?? null,
    comment: saved?.comment ?? '', step: 0,
    baseSubmission: saved ? JSON.stringify([saved.submissionDateTime, saved.bestPresenterId, saved.worstPresenterId, saved.comment]) : null };
}
export function restoreDraft(c: WeeklyContext, raw: string | null): BallotDraft | null {
  if (!raw || !c.canSubmit) return null;
  try {
    const d = JSON.parse(raw);
    const { baseSubmission } = initialDraft(c);
    // Old drafts are verifiable only if they began before the first server save.
    const draftBase = d.baseSubmission === undefined && d.baseTimestamp === null ? null : d.baseSubmission;
    const ids = new Set(c.presenters.map(p => p.presenterId));
    if (draftBase !== baseSubmission || typeof d.comment !== 'string' || d.comment.length > 200 ||
      !Number.isInteger(d.step) || d.step < 0 || d.step > (c.mode === 'VOTING' ? 2 : 1)) return null;
    if (c.mode === 'VOTING') {
      if ((d.bestPresenterId !== null && !ids.has(d.bestPresenterId)) ||
        (d.worstPresenterId !== null && !ids.has(d.worstPresenterId)) ||
        (d.bestPresenterId !== null && d.bestPresenterId === d.worstPresenterId)) return null;
    } else if (d.bestPresenterId !== null || d.worstPresenterId !== null) return null;
    return { bestPresenterId: d.bestPresenterId, worstPresenterId: d.worstPresenterId, comment: d.comment, step: d.step, baseSubmission };
  } catch { return null; }
}
export function ballotError(c: WeeklyContext, d: BallotDraft): string | null {
  if (!c.canSubmit) return '本週無法送出，請重新載入本週資料。';
  if (d.comment.length > 200) return '留言最多 200 個字元。';
  if (c.mode === 'VOTING') {
    const ids = new Set(c.presenters.map(p => p.presenterId));
    if (!d.bestPresenterId || !d.worstPresenterId || !ids.has(d.bestPresenterId) || !ids.has(d.worstPresenterId) ||
      d.bestPresenterId === d.worstPresenterId) return '請選擇一位最佳及另一位最差報告者。';
  } else if (c.mode !== 'ROLL_CALL') return '本週未上課，無須投票或點名。';
  return null;
}
export function submissionPayload(c: WeeklyContext, d: BallotDraft) {
  return { bestPresenterId: c.mode === 'VOTING' ? d.bestPresenterId : null, worstPresenterId: c.mode === 'VOTING' ? d.worstPresenterId : null, comment: d.comment };
}
export function clearVotingDrafts() {
  try {
    for (const key of Object.keys(sessionStorage)) {
      if (key.startsWith(DRAFT_PREFIX) || key === 'presenter_scores' || key === 'presenter_step') sessionStorage.removeItem(key);
    }
  } catch { /* Storage is optional. */ }
}
// Keep a draft only while its reviewer/week/mode remains authoritative.
export function reconcileDrafts(c: WeeklyContext) {
  try {
    for (const key of Object.keys(sessionStorage)) {
      if (!key.startsWith(DRAFT_PREFIX)) continue;
      const [reviewer, week] = JSON.parse(key.slice(DRAFT_PREFIX.length));
      if (reviewer === c.reviewer.reviewerId && week === c.week &&
        (key !== draftKey(c) || !c.canSubmit)) sessionStorage.removeItem(key);
    }
  } catch { /* Storage is optional. */ }
}
